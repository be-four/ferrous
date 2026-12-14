package com.ferrous.music

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

/** Continue the current stream in one pass rather than racing it with a second writer. */
@UnstableApi
internal class WaveLoadControl(private val unmetered: () -> Boolean) : DefaultLoadControl(
    DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE), 15_000, 480_000, 350, 2500,
    12 * 1024 * 1024, false, 0, false
) {
    private var checkedAt = -5000L
    private var extended = false

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (parameters.bufferedDurationUs >= 45_000_000L) {
            val now = SystemClock.elapsedRealtime()
            if (now - checkedAt >= 3000) {
                checkedAt = now
                extended = unmetered()
            }
            if (!extended || !parameters.playWhenReady) return false
        }
        return super.shouldContinueLoading(parameters)
    }
}
