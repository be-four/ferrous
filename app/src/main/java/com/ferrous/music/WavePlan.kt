package com.ferrous.music

/** Build a bounded rolling window. The first few tracks get a playable head first. */
internal data class WaveStep<T>(val track: T, val full: Boolean)

internal object WavePlan {
    const val HEAD = 512L * 1024
    const val MAX_BYTES = 192L * 1024 * 1024
    const val WINDOW_BYTES = 144L * 1024 * 1024
    fun <T> steps(queue: List<T>, album: Boolean): List<WaveStep<T>> {
        val window = queue.take(if (album) 10 else 1)
        return window.take(3).map { WaveStep(it, false) } +
            if (album) window.map { WaveStep(it, true) } else emptyList()
    }
    fun length(size: Long, full: Boolean): Long =
        if (size <= 0) HEAD else if (full) size else minOf(size, HEAD)
}
