package com.offlinemusicpro.player.features.lyrics

data class LyricLine(val timeMs: Long, val text: String)

data class ParsedLyrics(val lines: List<LyricLine>, val synced: Boolean)

/** Parses .lrc text (and plain unsynchronised lyrics) fully offline. */
object LrcParser {
    private val TIMESTAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val TAG_LINE = Regex("""\s*\[[a-zA-Z#]+:.*]\s*""")

    fun parse(raw: String): ParsedLyrics {
        val text = raw.removePrefix("﻿")
        val offset = OFFSET.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<String>()

        for (line in text.lineSequence()) {
            val matches = TIMESTAMP.findAll(line).toList()
            if (matches.isEmpty()) {
                val t = line.trim()
                if (t.isNotEmpty() && !TAG_LINE.matches(line)) plain += t
                continue
            }
            val content = line.substring(matches.last().range.last + 1).trim()
            for (m in matches) {
                val minutes = m.groupValues[1].toLong()
                val seconds = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val fracMs = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                timed += LyricLine(minutes * 60_000 + seconds * 1_000 + fracMs - offset, content)
            }
        }
        return if (timed.isNotEmpty()) ParsedLyrics(timed.sortedBy { it.timeMs }, synced = true)
        else ParsedLyrics(plain.map { LyricLine(-1L, it) }, synced = false)
    }
}
