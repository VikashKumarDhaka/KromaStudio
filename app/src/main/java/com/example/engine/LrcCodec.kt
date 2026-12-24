package com.example.engine

import com.example.model.LyricLine

/**
 * Synchronized .LRC lyrics parser and timestamp formatter.
 */
object LrcCodec {

    private val lineRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.,](\d{1,3}))?\](.*)""")

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val results = mutableListOf<LyricLine>()
        raw.removePrefix("\uFEFF").lines().forEach { line ->
            val matches = lineRegex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = matches.last().groupValues[4].trim()
            if (text.isEmpty()) return@forEach
            matches.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                results.add(LyricLine(min * 60_000L + sec * 1_000L + ms, text))
            }
        }
        return results.sortedBy { it.timeMs }
    }

    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var idx = -1
        for (i in lines.indices) {
            if (positionMs >= lines[i].timeMs) idx = i else break
        }
        return idx
    }
}
