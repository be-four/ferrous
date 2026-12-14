package com.ferrous.music

internal data class LyricLine(val timeMs: Long?, val words: String)
internal data class TrackLyrics(val lines: List<LyricLine>, val source: String) {
    val timed get() = lines.any { it.timeMs != null }

    companion object {
        private val timestamp = Regex("""\[(\d{1,4}):(\d{2})(?:[.:](\d{1,3}))?]""")
        private val metadata = Regex("""^\[[A-Za-z]+:.*]$""")
        private val offset = Regex("""(?im)^\[offset:([+-]?\d+)]\s*$""")

        fun parse(text: String, source: String): TrackLyrics {
            val offsetMs = offset.find(text)?.groupValues?.get(1)?.toLongOrNull()
                ?.coerceIn(-60_000, 60_000) ?: 0
            val lines = text.lineSequence().flatMap { raw ->
                val stamps = timestamp.findAll(raw).toList()
                val words = timestamp.replace(raw, "").trim()
                when {
                    words.isEmpty() || metadata.matches(words) -> emptySequence()
                    stamps.isEmpty() -> sequenceOf(LyricLine(null, words))
                    else -> stamps.asSequence().map { stamp ->
                        val (_, minutes, seconds, fraction) = stamp.groupValues
                        val ms = (minutes.toLong() * 60 + seconds.toLong()) * 1000 +
                            fraction.padEnd(3, '0').toLong()
                        LyricLine((ms + offsetMs).coerceAtLeast(0), words)
                    }
                }
            }.take(1200).toList()
            return TrackLyrics(if (lines.any { it.timeMs != null }) lines.sortedBy { it.timeMs ?: Long.MAX_VALUE } else lines, source)
        }
    }
}
