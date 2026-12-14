package com.ferrous.music

internal data class PlayerTitle(val song: String, val film: String? = null) {
    companion object {
        private val filmSuffix = Regex("""\s*[\[(]\s*from\s+([^\])]+)[\])]""", RegexOption.IGNORE_CASE)

        fun parse(title: String): PlayerTitle {
            val match = filmSuffix.find(title) ?: return PlayerTitle(title)
            val song = title.removeRange(match.range).trim()
            val film = match.groupValues[1].trim().trim('"', '\'', '“', '”', '‘', '’').trim()
            return if (song.isBlank() || film.isBlank()) PlayerTitle(title) else PlayerTitle(song, film)
        }
    }
}
