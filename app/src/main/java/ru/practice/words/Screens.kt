package ru.practice.words

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.*
import kotlinx.coroutines.launch
import ru.practice.words.databinding.*

const val DECK = "deck"

abstract class CardScreen : AppCompatActivity() {
    protected val model: CardsModel by viewModels()
    protected val deckId get() = intent.getIntExtra(DECK,0)
    protected fun observeCards(render: (List<Card>) -> Unit) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.cards.collect { if (it != null) render(it) }
            }
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.events.collect { (id,n) ->
                    if (id == R.string.save) finish()
                    else Toast.makeText(this@CardScreen,getString(id,n),Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
class MainActivity : CardScreen() {
    private lateinit var ui: ActivityMainBinding
    private var importDeck = 0
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importFile(importDeck,uri)
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("importDeck",importDeck)
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        importDeck = state?.getInt("importDeck") ?: 0
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.deck.adapter = ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.daily),getString(R.string.travel)))
        ui.deck.onItemSelectedListener = object: AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?,v: View?,pos: Int,id: Long) {
                model.cards.value?.let(::showCounts)
            }
        }
        observeCards(::showCounts)
        ui.train.setOnClickListener { open(TrainingActivity::class.java) }
        ui.add.setOnClickListener { open(AddActivity::class.java) }
        ui.importFile.setOnClickListener {
            importDeck = ui.deck.selectedItemPosition
            try { picker.launch(arrayOf("text/*")) }
            catch (e: ActivityNotFoundException) { Toast.makeText(this,R.string.no_picker,Toast.LENGTH_LONG).show() }
        }
    }
    private fun open(screen: Class<*>) {
        startActivity(Intent(this,screen).putExtra(DECK,ui.deck.selectedItemPosition))
    }
    private fun showCounts(all: List<Card>) {
        val deck = all.filter { it.deck == ui.deck.selectedItemPosition }
        ui.stats.text = getString(R.string.counts,deck.size,deck.count { it.learned })
    }
}
class AddActivity : CardScreen() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val ui = ActivityAddBinding.inflate(layoutInflater)
        setContentView(ui.root)
        fun ready() { ui.save.isEnabled = !ui.word.text.isNullOrBlank() && !ui.translation.text.isNullOrBlank() }
        ready()
        ui.word.doAfterTextChanged {
            ui.wordBox.error = if (it.isNullOrBlank()) getString(R.string.required) else null
            ready()
        }
        ui.translation.doAfterTextChanged {
            ui.translationBox.error = if (it.isNullOrBlank()) getString(R.string.required) else null
            ready()
        }
        ui.save.setOnClickListener { model.save(deckId,ui.word.text.toString(),ui.translation.text.toString()) }
        ui.back.setOnClickListener { finish() }
    }
}
class TrainingActivity : CardScreen() {
    private lateinit var ui: ActivityTrainingBinding
    private var order = mutableListOf<String>()
    private var index = 0
    private var words = emptyMap<String,Card>()
    private val current get() = order.getOrNull(index)?.let { words[it] }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putStringArrayList("order",ArrayList(order))
        out.putInt("index",index)
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ui = ActivityTrainingBinding.inflate(layoutInflater)
        setContentView(ui.root)
        order = state?.getStringArrayList("order")?.toMutableList() ?: mutableListOf()
        index = state?.getInt("index") ?: 0
        observeCards { all ->
            words = all.filter { it.deck == deckId }.associateBy { it.id }
            order.retainAll(words.keys)
            order.addAll(words.keys - order.toSet())
            if (index !in order.indices) index = 0
            render()
        }
        ui.answer.doAfterTextChanged { checkAnswer() }
        ui.learned.setOnClickListener { current?.let { model.mark(it.id,ui.learned.isChecked) } }
        ui.next.setOnClickListener {
            if (order.isNotEmpty()) { index = (index + 1) % order.size; resetAnswer() }
        }
        ui.shuffle.setOnClickListener {
            val before = order.toList()
            order.shuffle()
            if (order.size > 1 && order == before) java.util.Collections.rotate(order,1)
            index = 0
            resetAnswer()
        }
        ui.back.setOnClickListener { finish() }
    }
    private fun resetAnswer() { ui.answer.text?.clear(); render() }
    private fun render() {
        val card = current
        ui.prompt.text = card?.word ?: getString(R.string.empty)
        ui.position.text = if (card != null) getString(R.string.position,index+1,order.size) else ""
        ui.learned.isChecked = card?.learned == true
        ui.learned.isEnabled = card != null
        ui.answer.isEnabled = card != null
        ui.next.isEnabled = order.size > 1
        ui.shuffle.isEnabled = order.size > 1
        checkAnswer()
    }
    private fun checkAnswer() {
        val input = ui.answer.text.toString().trim()
        val card = current
        if (input.isEmpty() || card == null) { ui.feedback.text = ""; return }
        val match = WordRules.matches(input,card.translation)
        ui.feedback.setText(if (match) R.string.correct else R.string.wrong)
        ui.feedback.setTextColor(ContextCompat.getColor(this,if (match) R.color.right else R.color.wrong))
    }
}
