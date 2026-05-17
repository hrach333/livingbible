package com.example.livingbible

fun decodeVideoPlaylist(raw: String): List<String> =
    raw.lineSequence()
        .map(::unescapeVideoPath)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toList()

fun encodeVideoPlaylist(paths: List<String>): String =
    paths.distinct().joinToString("\n", transform = ::escapeVideoPath)

fun videoFileName(path: String): String =
    path.substringAfterLast('/').substringAfterLast('\\')

private fun escapeVideoPath(path: String): String =
    path.replace("\\", "\\\\").replace("\n", "\\n")

private fun unescapeVideoPath(path: String): String =
    buildString {
        var index = 0
        while (index < path.length) {
            if (path[index] == '\\' && index + 1 < path.length) {
                when (val next = path[index + 1]) {
                    '\\' -> append('\\')
                    'n' -> append('\n')
                    else -> append(next)
                }
                index += 2
            } else {
                append(path[index])
                index += 1
            }
        }
    }
