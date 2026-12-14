package com.ferrous.music

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.Executors

internal object Downloads {
    data class Request(val track: Track, val source: String, val wave: Boolean = false)
    data class Batch(val queued: Int, val alreadySaved: Int, val unavailable: Int)
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = linkedSetOf<() -> Unit>()
    private val pending = linkedMapOf<String, Track>()
    var lastFailure: String? = null
        private set

    @Volatile var paused = false
        private set
    @Volatile var percent = -1
        private set
    private val cancelled = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val failures = linkedMapOf<String,Track>()
    private var started = false
    private var jobs = 0
    private var activeId = ""
    private fun save(app: Context) {
        app.getSharedPreferences("transfers",0).edit()
            .putString("queue",org.json.JSONArray(pending.values.map(Track::toJson)).toString())
            .putString("failed",org.json.JSONArray(failures.values.map(Track::toJson)).toString())
            .putBoolean("paused",paused).apply()
    }
    fun restore(app: Context) {
        if (started) return
        started = true
        val prefs = app.getSharedPreferences("transfers",0)
        paused = prefs.getBoolean("paused",false)
        fun saved(key:String) = runCatching { Track.list(org.json.JSONArray(prefs.getString(key,"[]"))) }.getOrDefault(emptyList())
        saved("failed").forEach { failures[it.id] = it }
        saved("queue").filter { savedFile(app,it)==null }.forEach { pending[it.id]=it }
        if (!paused) resume(app)
    }
    fun pause(app: Context) { paused=true; save(app); update() }
    fun cancel(app: Context) {
        cancelled.addAll(pending.keys)
        pending.clear()
        paused=false
        save(app)
        update()
    }
    fun retryCount() = failures.size
    fun retry(app: Context) {
        val list = failures.values.toList()
        failures.clear()
        enqueue(app,list,LocalMusicRepository(app)::attachedAudio)
        save(app)
    }
    fun resume(app: Context) {
        if (jobs>0) return
        val list = pending.values.toList()
        pending.clear()
        paused=false
        enqueue(app,list,LocalMusicRepository(app)::attachedAudio)
        save(app)
        update()
    }
    fun draining() = jobs > 0
    private fun progress(bytes:Long,total:Long) {
        if (paused || activeId in cancelled) throw IOException("Paused")
        if (total <= 0) return
        val pct = (bytes*100/total).toInt().coerceIn(0,100)
        if (pct >= percent+5) {
            percent=pct
            main.post { update() }
        }
    }
    fun add(listener: () -> Unit) { listeners.add(listener) }
    fun remove(listener: () -> Unit) { listeners.remove(listener) }
    fun pending() = pending.values.toList()
    fun isPending(track: Track) = track.id in pending
    private fun update() { listeners.toList().forEach { it() } }

    fun enqueue(context: Context, tracks: List<Track>, audioLink: (Track) -> String): Batch {
        val app = context.applicationContext
        val unique = tracks.distinctBy(Track::id)
        val requests = unique.mapNotNull { track ->
            if (track.id in cancelled || savedFile(app, track) != null || isPending(track)) return@mapNotNull null
            val source = when (track.provider) {
                "demo" -> "asset:///${track.ref}"
                "local", "direct" -> track.ref
                else -> audioLink(track)
            }
            if (source.isBlank() && track.provider in setOf("youtube", "spotify")) {
                return@mapNotNull Request(track, "", true)
            }
            val scheme = Uri.parse(source).scheme
            if (scheme !in listOf("https", "content", "asset", "file")) return@mapNotNull null
            if (scheme == "file" && track.provider != "local") return@mapNotNull null
            Request(track, source)
        }
        val available = unique.count { savedFile(app, it) != null || isPending(it) }
        if (requests.isNotEmpty()) {
            requests.forEach { pending[it.track.id] = it.track }
            save(app)
            if (paused) { update(); return Batch(requests.size,available,unique.size-available-requests.size) }
            jobs += requests.size
            runCatching { app.startForegroundService(android.content.Intent(app,TransferService::class.java)) }
            lastFailure = null
            update()
            executor.execute {
                for (request in requests) {
                    activeId=request.track.id
                    percent = -1
                    val result = runCatching {
                        progress(0,0)
                        if ((request.wave || request.source.startsWith("https://")) && Preferences(app).enabled("download_wifi")) {
                            val cm=app.getSystemService(android.net.ConnectivityManager::class.java)
                            if (cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)!=true)
                                throw IOException("Connect to Wi-Fi and retry")
                        }
                        if (app.filesDir.usableSpace < 16L*1024*1024) throw IOException("Storage nearly full")
                        copy(app, request)
                    }
                    main.post {
                        jobs--
                        if (cancelled.remove(request.track.id) || paused && result.isFailure) {
                            save(app); update(); return@post
                        }
                        pending.remove(request.track.id)
                        failures.remove(request.track.id)
                        if (jobs==0) percent = -1
                        if (result.isFailure) {
                            failures[request.track.id] = request.track
                            val error = result.exceptionOrNull()
                            val detail = when (error) {
                                is java.net.SocketTimeoutException -> "Connection timed out."
                                is SecurityException -> "File access was revoked."
                                is Exception -> error.message?.replace(Regex("""https?://\S+"""), "[URL hidden]")
                                else -> null
                            }
                            lastFailure = listOfNotNull("Couldn’t save ${request.track.title}.", detail).joinToString(" ")
                        }
                        save(app)
                        update()
                    }
                }
            }
        }
        return Batch(requests.size, available, unique.size - available - requests.size)
    }

    fun savedFile(context: Context, track: Track): File? =
        directory(context, track).takeIf { it.resolve("track.json").isFile }
            ?.resolve("audio")?.takeIf { it.isFile && it.length() > 0 }

    fun list(context: Context) = OfflineAudio.savedTracks(context.filesDir.resolve("downloads"))

    fun forget(context: Context, track: Track) {
        executor.execute {
            val folder = directory(context, track)
            folder.resolve("track.json").delete()
            folder.resolve("audio").delete()
            folder.resolve("cover.jpg").delete()
            Preferences(context).set("offlineLyrics:${track.id}","")
            main.post { update() }
        }
    }

    private fun directory(context: Context, track: Track): File {
        val hex = "0123456789abcdef"
        val key = buildString(64) {
            for (byte in MessageDigest.getInstance("SHA-256").digest(track.id.toByteArray())) {
                val n = byte.toInt() and 255
                append(hex[n ushr 4])
                append(hex[n and 15])
            }
        }
        return context.filesDir.resolve("downloads").resolve(key)
    }

    private fun copy(context: Context, request: Request) {
        val folder = directory(context, request.track).apply { mkdirs() }
        val data = folder.resolve("audio.part")
        val metadata = folder.resolve("track.part")
        try {
            val uri = Uri.parse(request.source)
            if (request.wave) saveWave(context, request.track, data) else when (uri.scheme) {
                "asset" -> context.assets.open(uri.path.orEmpty().trimStart('/')).use { OfflineAudio.write(it, data) }
                "content" -> context.contentResolver.openInputStream(uri)?.use { OfflineAudio.write(it, data) }
                    ?: throw IOException("Audio file is unavailable")
                "file" -> {
                    val source = File(uri.path ?: throw IOException("Audio file is unavailable"))
                    if (!source.isFile || !source.canRead()) throw IOException("Audio file is unavailable")
                    source.inputStream().use { OfflineAudio.write(it, data) }
                }
                "https" -> fetchWithRetry(URL(request.source), data)
                else -> throw IOException("Unsupported audio source")
            }
            progress(0,0)
            val saved = runCatching {
                val url=request.track.art
                if (!url.startsWith("https://")) return@runCatching request.track
                val bitmap=Art.offlineBitmap(context,url) ?: return@runCatching request.track
                val cover=folder.resolve("cover.jpg")
                check(cover.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,88,it) })
                request.track.copy(art="offline:"+folder.name)
            }.getOrDefault(request.track)
            metadata.writeText(saved.toJson().toString())
            commit(data, folder.resolve("audio"))
            commit(metadata, folder.resolve("track.json"))
        } finally {
            data.delete()
            metadata.delete()
        }
    }

    private fun saveWave(context: Context, track: Track, data: File) {
        val repo = LocalMusicRepository(context)
        val source = Uri.parse(repo.resolve(track).sources.first().uri)
        check(source.scheme == "wave" && source.host == "song") { "Unexpected audio source" }
        val video = requireNotNull(source.lastPathSegment)
        repeat(2) { attempt ->
            val ticket = repo.waveTicket(video)
            val connection = URL(ticket.uri.toString()).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8000
                connection.readTimeout = 30000
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("Range", "bytes=0-")
                val code = connection.responseCode
                if (code !in listOf(200, 206)) {
                    val detail = connection.errorStream?.bufferedReader()?.use { it.readLine()?.take(512) }
                    throw IOException(detail ?: "Wave • $video • HTTP $code")
                }
                val length = OfflineAudio.responseLength(code, connection.contentLengthLong,
                    connection.getHeaderField("Content-Range"))
                if (length > maxBytes || ticket.length > maxBytes) throw IOException("Audio is too large")
                if (length <= 0 && ticket.length <= 0) throw IOException("Cannot verify audio length")
                val written = connection.inputStream.use { OfflineAudio.write(it, data) { n -> progress(n, if (length>0) length else ticket.length) } }
                if ((length > 0 && written != length) || (ticket.length > 0 && written != ticket.length))
                    throw IOException("Incomplete audio file")
                return
            } catch (error: IOException) {
                if (paused || activeId in cancelled || attempt > 0 || error.message == "Audio is too large") throw error
                repo.forgetWave(video)
                data.delete()
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun commit(source: File, destination: File) {
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private val httpError = Regex("Audio request returned HTTP [0-9]{3}")
    private val failureDetails = setOf("Audio file is unavailable", "Source is not a supported audio file",
        "Incomplete audio file", "Audio is too large", "Too many audio redirects")

    private fun fetchWithRetry(source: URL, output: File) {
        try {
            fetch(source, output)
        } catch (e: IOException) {
            val status = e.message?.let(httpError::matchEntire)?.value?.takeLast(3)?.toIntOrNull()
            if (e !is java.net.SocketTimeoutException && e !is java.net.SocketException &&
                e.message != "Incomplete audio file" && status !in listOf(408, 502, 503, 504)) throw e
            output.delete()
            fetch(source, output)
        }
    }

    private fun fetch(start: URL, output: File) {
        var location = start
        repeat(5) {
            if (location.protocol != "https" || location.userInfo != null) throw IOException("Invalid HTTPS audio URL")
            val connection = location.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.connectTimeout = 9000
                connection.readTimeout = 14000
                val code = connection.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val next = connection.getHeaderField("Location") ?: throw IOException("Missing redirect")
                    location = URL(location, next)
                } else {
                    val expected = OfflineAudio.responseLength(code, connection.contentLengthLong,
                        connection.getHeaderField("Content-Range"))
                    if (expected > maxBytes) throw IOException("Audio is too large")
                    val written = connection.inputStream.use { OfflineAudio.write(it, output) { n -> progress(n,expected) } }
                    if (expected >= 0 && written != expected) throw IOException("Incomplete audio file")
                    return
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many audio redirects")
    }

    private val maxBytes = OfflineAudio.maxBytes
}
