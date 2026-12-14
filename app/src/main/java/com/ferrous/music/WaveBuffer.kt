package com.ferrous.music

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Process
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.IOException
import java.util.concurrent.Executors

internal data class WaveTicket(val uri: Uri, val key: String, val length: Long, val ttlMs: Long)

@UnstableApi
internal class WaveBuffer(context: Context, private val repo: LocalMusicRepository) {
    private val app = context.applicationContext
    private val network = app.getSystemService(ConnectivityManager::class.java)
    private val http = DefaultHttpDataSource.Factory().setReadTimeoutMs(20_000)
    private val pool = Executors.newSingleThreadExecutor()
    @Volatile private var revision = 0L
    @Volatile private var writing: CacheWriter? = null
    private var pending = emptyList<Track>()
    private var full = false
    private var active = false
    private var networkMode = 0

    companion object {
        @Volatile private var shared: SimpleCache? = null
        fun clear(context: Context) {
            val cache = disk(context.applicationContext) ?: throw IOException("Cache is unavailable")
            cache.keys.toList().forEach(cache::removeResource)
        }

        @Synchronized private fun disk(app: Context): SimpleCache? {
            shared?.let { return it }
            val folder = app.cacheDir.resolve("wave-audio-v1")
            val cache = SimpleCache(folder, LeastRecentlyUsedCacheEvictor(WavePlan.MAX_BYTES),
                StandaloneDatabaseProvider(app))
            return try {
                cache.checkInitialization()
                shared = cache
                cache
            } catch (_: Exception) {
                cache.release()
                null
            }
        }
    }

    private val store by lazy {
        runCatching { disk(app) }.getOrNull()?.let {
            CacheDataSource.Factory().setCache(it).setUpstreamDataSourceFactory(http)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        }
    }

    // Both readers use the same format-specific key. No signed CDN URL reaches Media3.
    fun source(): DataSource.Factory {
        val backend = DataSource.Factory { store?.createDataSource() ?: http.createDataSource() }
        return ResolvingDataSource.Factory(backend) { spec ->
            val id = requireNotNull(spec.uri.lastPathSegment)
            try {
                val ticket = repo.waveTicket(id)
                val builder = spec.buildUpon().setUri(ticket.uri).setKey(ticket.key)
                if (spec.length == C.LENGTH_UNSET.toLong() && ticket.length > spec.position) {
                    builder.setLength(ticket.length - spec.position)
                }
                builder.build()
            } catch (e: Exception) { throw IOException("Wave Streamer • $id", e) }
        }
    }

    fun cancel() {
        revision++
        writing?.cancel()
        active = false
        pending = emptyList()
    }

    fun close() {
        cancel()
        pool.shutdown()
    }

    fun unmetered() = allowed() == 2

    private fun allowed(): Int = try {
        val metered = network.isActiveNetworkMetered
        when {
            network.activeNetwork == null -> 0
            !metered -> 2
            network.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> 0
            else -> 1
        }
    } catch (_: Exception) { 0 }

    // Called on the service thread. Cancellation never interrupts a shared Python resolution.
    fun schedule(queue: List<Track>, album: Boolean) {
        val window = queue.asSequence().filter { it.provider == "youtube" || it.provider == "spotify" }
            .distinctBy { it.id }.take(10).toList()
        val mode = allowed()
        if (window.isEmpty() || mode == 0) { cancel(); return }
        if (active && pending == window && full == album && mode == networkMode) return
        cancel()
        pending = window
        networkMode = mode
        full = album
        active = true
        val token = revision
        pool.execute {
            if (revision != token) return@execute
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val factory = store ?: return@execute
            val whole = album && mode == 2
            val rejected = hashSetOf<String>()
            var planned = 0L
            for (step in WavePlan.steps(window, whole)) {
                if (revision != token || allowed() < mode || app.cacheDir.usableSpace < 256L*1024*1024) break
                val track = step.track
                if (track.id in rejected) continue
                var resolvedId: String? = null
                try {
                    val target = repo.resolve(track)
                    if (!target.catalog || revision != token) continue
                    resolvedId = target.track.youtubeId
                    val ticket = repo.waveTicket(resolvedId)
                    if (revision != token) break
                    val length = WavePlan.length(ticket.length, step.full)
                    if (step.full) {
                        planned += length
                        if (planned > WavePlan.WINDOW_BYTES) break
                    }
                    if (shared?.isCached(ticket.key, 0, length) == true) continue
                    val spec = DataSpec.Builder().setUri(ticket.uri).setKey(ticket.key)
                        .setLength(length).setFlags(DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION).build()
                    var checked = android.os.SystemClock.elapsedRealtime()
                    val writer = CacheWriter(factory.createDataSource(), spec, null) { _, _, _ ->
                        if (revision != token) throw java.io.InterruptedIOException()
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - checked >= 1000) {
                            checked = now
                            if (allowed() < mode) throw java.io.InterruptedIOException()
                        }
                    }
                    writing = writer
                    if (revision != token) break
                    writer.cache()
                } catch (e: Exception) {
                    if (revision != token) break
                    resolvedId?.let(repo::forgetWave)
                    rejected.add(track.id)
                    val status = generateSequence<Throwable>(e) { it.cause }
                        .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
                        .firstOrNull()?.responseCode
                    if (status in listOf(401,403,429) || rejected.size >= 2 ||
                        e.message?.contains("429") == true || e.message?.contains("LOGIN_REQUIRED") == true) break
                } finally { writing = null }
            }
        }
    }
}
