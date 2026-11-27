package ru.practice.fitness

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.lifecycle.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import ru.practice.fitness.databinding.ActivityMainBinding

data class Screen(val busy: Boolean=false,val prepared: Boolean=false,val output: String="")
class LabModel(app: Application) : AndroidViewModel(app) {
    private val state = MutableStateFlow(Screen())
    val screen = state.asStateFlow()
    private val console = Console(FitnessDb.get(app)) { line ->
        state.update { it.copy(output=it.output + line + "\n") }
    }
    private fun execute(block: suspend () -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(busy=true) }
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { block() } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { state.update { it.copy(output=it.output+"Ошибка: "+e.message+"\n") } }
            finally { state.update { it.copy(busy=false) } }
        }
    }
    fun prepare() = execute {
        state.update { it.copy(prepared=false,output="") }
        console.prepare()
        state.update { it.copy(prepared=true) }
    }
    fun runScript() = execute {
        val script = getApplication<Application>().assets.open("scenario.txt")
            .bufferedReader(Charsets.UTF_8).use { it.readLines() }
        state.update { it.copy(prepared=false) }
        console.run(script)
    }
    fun measure() = execute { console.benchmark() }
}

class MainActivity : ComponentActivity() {
    private val model: LabModel by viewModels()
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.prepare.setOnClickListener { model.prepare() }
        ui.runScript.setOnClickListener { model.runScript() }
        ui.benchmark.setOnClickListener { model.measure() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.screen.collect { s ->
                    ui.prepare.isEnabled = !s.busy
                    ui.runScript.isEnabled = !s.busy && s.prepared
                    ui.benchmark.isEnabled = !s.busy
                    ui.output.text = s.output
                }
            }
        }
    }
}
