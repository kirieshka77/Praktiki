package ru.practice.words

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Card(val id: String, val deck: Int, val word: String, val translation: String, val learned: Boolean = false)
class InputError(val messageId: Int) : Exception()

class CardStore private constructor(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "cards.json"))
    private val mutex = Mutex()
    private val current = MutableStateFlow<List<Card>?>(null)
    val cards = current.asStateFlow()

    private fun readCards(): List<Card> {
        val data = try { file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() } }
            catch (e: java.io.FileNotFoundException) {
                return listOf(Card("a",0,"hello","привет"), Card("b",0,"water","вода"),
                    Card("c",1,"ticket","билет"), Card("d",1,"station","станция"))
            }
        val array = JSONArray(data)
        return List(array.length()) { i -> array.getJSONObject(i).run {
            Card(getString("id"), getInt("deck"), getString("word"), getString("translation"), getBoolean("learned"))
        } }
    }

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock { if (current.value == null) current.value = readCards() }
    }

    suspend fun change(transform: (List<Card>) -> List<Card>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = transform(current.value ?: readCards())
            val array = JSONArray()
            for (card in next) array.put(JSONObject().put("id",card.id).put("deck",card.deck)
                .put("word",card.word).put("translation",card.translation).put("learned",card.learned))
            val stream = file.startWrite()
            try {
                stream.write(array.toString().toByteArray(Charsets.UTF_8))
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
            current.value = next
        }
    }

    companion object {
        @Volatile private var instance: CardStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: CardStore(context.applicationContext).also { instance = it }
        }
    }
}

class CardsModel(app: Application) : AndroidViewModel(app) {
    private val store = CardStore.get(app)
    val cards = store.cards
    private val messages = Channel<Pair<Int, Int>>(Channel.UNLIMITED)
    val events = messages.receiveAsFlow()

    private fun runJob(block: suspend () -> Unit) = viewModelScope.launch {
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val id = when(e) {
                is InputError -> e.messageId
                is SecurityException -> R.string.access_denied
                else -> R.string.failed
            }
            messages.send(id to 0)
        }
    }
    init { runJob { store.load() } }

    private suspend fun append(deck: Int, pairs: List<Pair<String,String>>) {
        store.change { old ->
            val seen = old.filter { it.deck == deck }.map { it.word.lowercase() }.toMutableSet()
            old + pairs.map { (w,t) ->
                if (w.isBlank() || t.isBlank()) throw InputError(R.string.required)
                if (!seen.add(w.lowercase())) throw InputError(R.string.duplicate)
                Card(UUID.randomUUID().toString(),deck,w,t)
            }
        }
    }
    fun save(deck: Int, word: String, translation: String) = runJob {
        append(deck,listOf(word.trim() to translation.trim()))
        messages.send(R.string.save to 0)
    }
    fun mark(id: String, checked: Boolean) = runJob {
        store.change { cards -> cards.map { if (it.id == id) it.copy(learned = checked) else it } }
    }
    fun importFile(deck: Int, uri: Uri) = runJob {
        val pairs = withContext(Dispatchers.IO) {
            val stream = getApplication<Application>().contentResolver.openInputStream(uri) ?: throw InputError(R.string.failed)
            val buffer = java.io.ByteArrayOutputStream()
            stream.use {
                val chunk = ByteArray(8192)
                while (true) {
                    val n = it.read(chunk)
                    if (n < 0) break
                    if (n + buffer.size() > 1048576) throw InputError(R.string.bad_file)
                    buffer.write(chunk,0,n)
                }
            }
            val source = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(buffer.toByteArray())).toString()
            try { WordRules.parseTsv(source) }
            catch (e: IllegalArgumentException) { throw InputError(R.string.bad_file) }
        }
        append(deck,pairs)
        messages.send(R.string.imported to pairs.size)
    }
}
