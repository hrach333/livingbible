package com.example.livingbible

data class SavedProjectorSlideShow(val title: String, val text: String)

fun parseProjectorSlides(text: String, autoSplit: Boolean = false): List<String> {
    val separator = if (autoSplit) {
        Regex("""(?m)^\s*---\s*$|\n\s*\n""")
    } else {
        Regex("""(?m)^\s*---\s*$""")
    }
    return text.replace("\r\n", "\n")
        .split(separator)
        .map { it.trim() }
        .filter { it.isNotBlank() }
}

fun countProjectorSlides(text: String, autoSplit: Boolean = false): Int = parseProjectorSlides(text, autoSplit).size

fun joinProjectorSlides(slides: List<String>): String =
    slides.map { it.trim() }
        .filter { it.isNotBlank() }
        .joinToString("\n\n---\n\n")

fun decodeProjectorSlideShows(raw: String): List<SavedProjectorSlideShow> =
    raw.lineSequence()
        .mapNotNull { line ->
            val separator = line.indexOf('|')
            if (separator <= 0) return@mapNotNull null
            val title = unescapeProjectorText(line.substring(0, separator)).trim()
            val text = unescapeProjectorText(line.substring(separator + 1))
            if (title.isBlank() || text.isBlank()) null else SavedProjectorSlideShow(title, text)
        }
        .toList()

fun encodeProjectorSlideShows(items: List<SavedProjectorSlideShow>): String =
    items.joinToString("\n") { "${escapeProjectorText(it.title)}|${escapeProjectorText(it.text)}" }

fun upsertProjectorSlideShow(
    items: List<SavedProjectorSlideShow>,
    title: String,
    text: String
): List<SavedProjectorSlideShow> {
    val saved = SavedProjectorSlideShow(title, text.trim())
    return if (items.any { it.title == title }) {
        items.map { if (it.title == title) saved else it }
    } else {
        items + saved
    }
}

private fun escapeProjectorText(value: String): String =
    buildString {
        value.forEach { char ->
            when (char) {
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '|' -> append("\\p")
                else -> append(char)
            }
        }
    }

private fun unescapeProjectorText(value: String): String =
    buildString {
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '\\' && index + 1 < value.length) {
                when (val next = value[index + 1]) {
                    '\\' -> append('\\')
                    'n' -> append('\n')
                    'p' -> append('|')
                    else -> append(next)
                }
                index += 2
            } else {
                append(char)
                index += 1
            }
        }
    }
