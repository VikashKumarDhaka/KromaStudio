package com.example.engine

import com.example.model.SubtitleCue
import java.util.UUID

/**
 * Lossless SubRip (.srt) subtitle parser and generator.
 * Handles UTF-8 BOM, CRLF/LF line endings, multi-line cues, comma/dot millisecond separators,
 * and skips malformed cue blocks gracefully instead of crashing.
 */
object SrtCodec {

    private val timingRegex = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )

    fun parse(rawContent: String, language: String = "en"): List<SubtitleCue> {
        val cleaned = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        val blocks = cleaned.split(Regex("""\n{2,}"""))
        val cues = mutableListOf<SubtitleCue>()
        var nextIndex = 1

        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            val timingLineIdx = lines.indexOfFirst { timingRegex.containsMatchIn(it) }
            if (timingLineIdx < 0) continue

            val match = timingRegex.find(lines[timingLineIdx]) ?: continue
            val startMs = groupsToMs(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4]
            )
            val endMs = groupsToMs(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8]
            )
            if (endMs <= startMs) continue

            val text = lines.drop(timingLineIdx + 1).joinToString("\n").trim()
            if (text.isEmpty()) continue

            cues.add(
                SubtitleCue(
                    id = UUID.randomUUID().toString(),
                    index = nextIndex++,
                    startMs = startMs,
                    endMs = endMs,
                    text = text,
                    language = language
                )
            )
        }
        return cues.sortedBy { it.startMs }.mapIndexed { idx, cue -> cue.copy(index = idx + 1) }
    }

    fun encode(cues: List<SubtitleCue>): String {
        if (cues.isEmpty()) return ""
        return cues
            .sortedBy { it.startMs }
            .mapIndexed { idx, cue ->
                val start = formatSrtTimestamp(cue.startMs)
                val end = formatSrtTimestamp(cue.endMs.coerceAtLeast(cue.startMs + 100L))
                "${idx + 1}\n$start --> $end\n${cue.text.trim()}"
            }
            .joinToString("\n\n", postfix = "\n")
    }

    fun formatSrtTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return "%02d:%02d:%02d,%03d".format(hours, minutes, seconds, millis)
    }

    private fun groupsToMs(h: String, m: String, s: String, ms: String): Long {
        val hours = h.toLongOrNull() ?: 0L
        val minutes = m.toLongOrNull() ?: 0L
        val seconds = s.toLongOrNull() ?: 0L
        val normalizedMs = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + normalizedMs
    }
}
