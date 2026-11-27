package ru.practice.fitness

import androidx.room.withTransaction
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.*
import kotlin.system.measureTimeMillis

class Console(private val db: FitnessDb, private val display: (String) -> Unit) {
    private val trainers = db.trainers()
    private val workouts = db.workouts()
    private fun log(text: String) { Log.d("ROOM_LAB",text); display(text) }
    private fun date(raw: String): Date {
        require(Regex("""\d{4}-\d{2}-\d{2}""").matches(raw)) { "Дата должна иметь формат ГГГГ-ММ-ДД" }
        return requireNotNull(SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).apply {
            isLenient = false; timeZone = TimeZone.getTimeZone("UTC")
        }.parse(raw))
    }
    private fun label(value: String) = value.trim().also { require(it.isNotEmpty()) { "Пустое название" } }
    private fun id(value: String) = value.toLong().also { require(it > 0) { "id должен быть положительным" } }
    private fun minutes(value: String) = value.toInt().also { require(it > 0) { "Длительность должна быть положительной" } }
    private suspend fun trainer(value: String) = requireNotNull(trainers.byId(id(value))) { "Тренер не найден" }
    private suspend fun workout(value: String) = requireNotNull(workouts.byId(id(value))) { "Тренировка не найдена" }
    private fun parseWorkout(parts: List<String>): Workout {
        require(parts.size == 5) { "Ожидаются id|тренер|название|дата|минуты" }
        return Workout(id(parts[0]),id(parts[1]),label(parts[2]),date(parts[3]),minutes(parts[4]))
    }

    suspend fun prepare() {
        db.withTransaction {
            trainers.clear()
            trainers.insert(Trainer(1,"Анна","Старший тренер"))
            workouts.insert(Workout(1,1,"Разминка",date("2026-11-01"),15))
        }
        log("Исходное состояние: Анна, одна разминка на 15 минут.")
    }

    suspend fun run(lines: List<String>) = coroutineScope {
        val subscription = launch { workouts.count(1).collect { log("Flow · тренер 1: " + it) } }
        try {
            executeLines(lines)
        } finally {
            subscription.cancelAndJoin()
        }
    }

    private suspend fun executeLines(lines: List<String>) {
        for (line in lines) {
            log("> " + line)
            try { execute(line) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { log("Ошибка: " + e.message) }
        }
    }

    private suspend fun execute(line: String) {
        val op = line.substringBefore(' ')
        val raw = line.substringAfter(' ',"")
        val args = raw.split('|')
        when(op) {
            "trainer" -> {
                require(args.size == 3)
                trainers.insert(Trainer(id(args[0]),label(args[1]),label(args[2])))
                log("Тренер добавлен")
            }
            "add" -> { workouts.insert(parseWorkout(args)); log("Добавлено") }
            "addmany" -> {
                val rows = raw.split(';').map { parseWorkout(it.split('|')) }
                db.withTransaction { workouts.insertAll(rows) }
                log("Добавлено записей: " + rows.size)
            }
            "update" -> {
                val row = parseWorkout(args)
                workout(args[0])
                check(workouts.update(row) == 1)
                log("Обновлено")
            }
            "delete" -> { check(workouts.delete(workout(raw)) == 1); log("Удалено") }
            "deleteTrainer" -> { trainers.delete(trainer(raw)); log("Тренер и его тренировки удалены") }
            "list" -> {
                val selected = if (raw.isBlank()) null else trainer(raw).id
                val labels = workouts.all().filter { selected == null || it.trainerId == selected }
                    .sortedBy { it.id }.map { "#"+it.id+" "+it.title+" · "+it.durationMin+" мин" }
                log(labels.joinToString("\n").ifEmpty { "Нет записей" })
            }
            "find" -> {
                require(args.size == 2)
                val owner = trainer(args[0]).id
                val limit = args[1].toInt()
                require(limit >= 0)
                val sql = workouts.longer(owner,limit)
                check(sql == inMemory(owner,limit))
                log(sql.joinToString { it.title }.ifEmpty { "Нет совпадений" })
            }
            "stat" -> log("Всего минут: " + workouts.total(trainer(raw).id))
            "join" -> log(workouts.schedule(trainer(raw).id).joinToString("\n") {
                it.trainer+" — "+it.title+" ("+it.durationMin+" мин)"
            }.ifEmpty { "Нет записей" })
            "watch" -> log("Flow: тренировок " + workouts.count(trainer(raw).id).first())
            else -> error("Неизвестная команда")
        }
    }

    private suspend fun inMemory(owner: Long,limit: Int) = workouts.all()
        .filter { it.trainerId == owner && it.durationMin > limit }
        .sortedWith(compareBy<Workout> { it.durationMin }.thenBy { it.id })

    suspend fun benchmark() {
        val owner = trainers.insert(Trainer(name="Замер",level="Тест"))
        try {
            val day = date("2026-11-01")
            db.withTransaction { workouts.insertAll(List(1200) { i ->
                Workout(trainerId=owner,title="Тренировка "+(i+1),date=day,durationMin=10+i%81)
            }) }
            val reference = workouts.longer(owner,75)
            check(reference == inMemory(owner,75))
            val local = mutableListOf<Long>()
            val sql = mutableListOf<Long>()
            repeat(7) { round ->
                suspend fun localRun() { local += measureTimeMillis { check(inMemory(owner,75) == reference) } }
                suspend fun sqlRun() { sql += measureTimeMillis { check(workouts.longer(owner,75) == reference) } }
                if (round % 2 == 0) { localRun(); sqlRun() } else { sqlRun(); localRun() }
            }
            val a=local.sorted()[3]; val b=sql.sorted()[3]
            log("1200 тренировок; найдено: "+reference.size+". Медиана 7 запусков: Kotlin "+a+" мс, SQL "+b+" мс.")
            log(when { a>b -> "В этой серии быстрее SQL."; a<b -> "В этой серии быстрее Kotlin."; else -> "Медианы совпали с точностью до миллисекунды." })
        } finally { trainers.byId(owner)?.let { trainers.delete(it) } }
    }
}
