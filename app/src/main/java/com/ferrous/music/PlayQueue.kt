package com.ferrous.music

internal enum class PlayMode(val id: String, val label: String) {
    PERSONAL("personal", "Personal mix"),
    SEARCH("search", "Related to your search"),
    ORDERED("ordered", "In queue order");

    companion object {
        fun fromId(value: String?) = entries.firstOrNull { it.id == value } ?: PERSONAL
    }
}

internal class PlayQueue<T>(private val id: (T) -> String) {
    private val tracks = mutableListOf<T>()
    private var pick: Int? = null
    private var priority = false
    val entries get() = tracks.toList()

    fun replace(next: List<T>) {
        priority = false
        pick = null
        tracks.clear()
        tracks.addAll(next)
    }

    fun add(track: T, first: Boolean = false) {
        if (first) {
            remove(id(track))
            tracks.add(0, track)
            priority = true
            pick = 0
        } else if (tracks.none { id(it) == id(track) }) tracks.add(track)
    }

    fun remove(key: String) {
        val index = tracks.indexOfFirst { id(it) == key }
        if (index < 0) return
        tracks.removeAt(index)
        if (index == 0) priority = false
        pick = pick?.let { if (it == index) null else if (it > index) it - 1 else it }
    }

    fun move(key: String, delta: Int) {
        pick = null
        val index = tracks.indexOfFirst { id(it) == key }
        if (index < 0) return
        val target = (index + delta).coerceIn(tracks.indices)
        if (index == 0 || target == 0) priority = false
        tracks.add(target, tracks.removeAt(index))
    }

    fun startAt(index: Int): T? {
        pick = null
        val track = tracks.getOrNull(index) ?: return null
        priority = false
        tracks.subList(0, index + 1).clear()
        return track
    }

    fun forecast(shuffle: Boolean): List<T> {
        if (tracks.isEmpty()) return emptyList()
        if (!shuffle || priority) { pick = null; return entries }
        val index = pick ?: tracks.indices.random().also { pick = it }
        return listOf(tracks[index]) + tracks.filterIndexed { i, _ -> i != index }
    }

    fun takeNext(shuffle: Boolean = false): T? {
        val index = if (shuffle && !priority) pick ?: tracks.indices.randomOrNull() ?: 0 else 0
        pick = null
        priority = false
        return if (tracks.isEmpty()) null else tracks.removeAt(index)
    }
}
