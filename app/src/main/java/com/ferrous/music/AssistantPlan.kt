package com.ferrous.music

internal data class AssistantAction(val kind: String, val value: String) {
    val key get() = value.substringBefore(' ')
    val choice get() = value.substringAfter(' ', "")
    val label get() = when(kind) {
        "taste" -> "Add favourite artist · $value"
        "open" -> "Open $value"
        "set" -> (labels[key] ?: key.replace('_',' ')) + " · " + when(key) {
            "timer" -> if(choice=="0") "Off" else "$choice min"
            "shift" -> when { choice=="0" -> "Reset"; choice.startsWith("-") -> "Later by ${choice.drop(1)} ms"; else -> "Earlier by $choice ms" }
            "exploration" -> when(choice) { "0.8" -> "More discovery"; "0.1" -> "More familiar"; else -> "Balanced" }
            "speed" -> "$choice×"
            else -> choice
        }
        else -> value.replaceFirstChar { it.uppercase() }
    }
    companion object {
        private val labels = mapOf("font_scale" to "Text size","eq" to "Equalizer","shift" to "Lyrics timing",
            "timer" to "Sleep timer","private_session" to "Private listening","personalized" to "Learn from listening",
            "exploration" to "Discovery balance","eq_preset" to "Equalizer preset","wave_prefetch" to "Prepare upcoming songs")
        val toggles = "shuffle repeat_one autoplay personalized private_session battery_saver lyrics_follow player_artists mini_art player_moment nav_labels art_colours mini_progress smooth reduced awake eq".split(" ")
        val choices = mapOf(
            "speed" to "0.75 1.0 1.1 1.25 1.5", "timer" to "0 15 30 45 60 90", "shift" to "500 100 0 -100 -500",
            "exploration" to "0.1 0.3 0.8", "theme" to "dark oled midnight forest plum light mist system",
            "accent" to "copper ice olive rose lavender mint gold", "font_scale" to "0.9 1.0 1.15",
            "lyrics_size" to "19 22 27", "eq_preset" to "Flat Warm Vocal Bass Treble",
            "wave_prefetch" to "auto next off", "player_cover_size" to "compact standard large",
            "shelf_size" to "compact standard large", "player_crop" to "fill fit", "transport_size" to "standard large",
            "cover_corners" to "round soft square", "type" to "instrument fraunces manrope geist system condensed",
            "interface_font" to "geist manrope system condensed serif mono", "player_type" to "geist manrope serif system interface mono")
        val pages = "Home|Discover|Library|Search|Player|Queue|Settings|Trending|Downloads|Liked|Recent|Playlists|On device|Lyrics|Audio studio|Listening profile|Your listening|Ferrous Cloud|Announcements|Now Playing|Appearance|AI recommendations|Personalisation|Hidden songs|Playback and audio|Display and screen|About Ferrous|Credits|Update packages|Backup and restore|Streaming diagnostics|Import audio files".split('|')
        private val controls = "pause|resume|next|previous|retry|like|unlike|hide|download|options|add to playlist|output|new playlist|artist|play liked|play downloads|play picks".split('|')
        fun parse(raw: String): List<AssistantAction> = raw.lineSequence().map { it.trim() }
            .filter { it.startsWith("@fe ") }.mapNotNull {
                val command = it.removePrefix("@fe ")
                val kind = command.substringBefore(' ')
                val arg = command.substringAfter(' ', "").trim()
                if(arg.isBlank() || arg.length>300 || arg.contains("://") ||
                    arg.any { c -> c.isISOControl() || c in '\u202a'..'\u202e' }) return@mapNotNull null
                val item = AssistantAction(kind,arg)
                val valid = when(kind) {
                    "set" -> if(item.key in toggles) item.choice in listOf("on","off")
                        else choices[item.key]?.split(' ')?.contains(item.choice)==true
                    "open" -> arg in pages
                    "do" -> arg in controls
                    "find","filter" -> arg.split('|').all { part -> part.trim().length in 1..100 } && arg.count { c -> c=='|' }<4
                    "list" -> arg in "liked recent local downloads top revisit picks queue current last".split(' ') || arg.startsWith("playlist:") && arg.length>9
                    "take" -> (arg.toIntOrNull() ?: 0) in 1..40
                    "save","taste" -> arg.length<=60
                    "sort" -> arg in listOf("artist","album","title","reverse")
                    else -> false
                }
                item.takeIf { valid }
            }.distinct().take(10).toList()
    }
}
