package ru.practice.words

/** Строки импорта имеют формат: слово, табуляция, перевод. */
object WordRules {
    fun matches(input: String, translation: String): Boolean =
        input.isNotBlank() && translation.equals(input.trim(),ignoreCase=true)

    fun parseTsv(source: String): List<Pair<String,String>> =
        source.removePrefix("\uFEFF").lineSequence().filter { it.isNotBlank() }.map { line ->
            val parts = line.split('\t')
            require(parts.size == 2 && parts.none { it.isBlank() })
            parts[0].trim() to parts[1].trim()
        }.toList().also { require(it.isNotEmpty()) }
}
