package com.example.livingbible

fun softSearchMatches(text: String, query: String): Boolean {
    val normalizedText = normalizeSearchText(text)
    val normalizedQuery = normalizeSearchText(query)
    if (normalizedQuery.isBlank()) return false
    if (normalizedText.contains(normalizedQuery)) return true

    val terms = normalizedQuery.split(" ").filter { it.isNotBlank() }
    if (terms.isEmpty()) return false

    var fromIndex = 0
    return terms.all { term ->
        val index = normalizedText.indexOf(term, startIndex = fromIndex)
        if (index < 0) {
            false
        } else {
            fromIndex = index + term.length
            true
        }
    }
}

private fun normalizeSearchText(value: String): String =
    value
        .lowercase()
        .replace('ё', 'е')
        .map { char -> if (char.isLetterOrDigit()) char else ' ' }
        .joinToString("")
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .joinToString(" ")
