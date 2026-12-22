package com.ferrous.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executor
import java.util.concurrent.Executors

internal data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val art: String,
    val provider: String,
    val ref: String,
    val duration: Long,
    val tags: List<String> = emptyList(),
    val isrc: String = "",
    val editorial: Double = 0.0,
    val youtubeId: String = "",
    val albumId: String = "",
    val releaseYear: Int = 0,
    val artistIds: List<String> = emptyList(),
    val explicit: Boolean = false
) {
    fun toJson() = JSONObject()
        .put("id", id).put("title", title).put("artist", artist).put("album", album).put("art", art)
        .put("provider", provider).put("ref", ref).put("duration", duration)
        .put("tags", JSONArray(tags)).put("isrc", isrc).put("editorial", editorial)
        .put("youtube_id", youtubeId).put("album_id", albumId).put("release_year", releaseYear)
        .put("artist_ids", JSONArray(artistIds)).put("explicit", explicit)

    companion object {
        fun fromJson(j: JSONObject) = Track(
            j.getString("id"), j.getString("title"), j.getString("artist"), j.optString("album"),
            j.optString("art"), j.getString("provider"), j.getString("ref"), j.optLong("duration"),
            j.optJSONArray("tags")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            j.optString("isrc"), j.optDouble("editorial", 0.0), j.optString("youtube_id"),
            j.optString("album_id"), j.optInt("release_year"),
            j.optJSONArray("artist_ids")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(),
            j.optBoolean("explicit")
        )

        fun list(a: JSONArray?): List<Track> = a?.let { List(it.length()) { index -> fromJson(it.getJSONObject(index)) } }
            ?: emptyList()
    }
}

internal data class LocalLibrary(
    val recent: List<Track> = emptyList(),
    val liked: List<Track> = emptyList(),
    val hidden: List<Track> = emptyList(),
    val local: List<Track> = emptyList()
)

internal data class DailyMix(val title: String, val subtitle: String, val tracks: List<Track>)

internal data class MediaSourceOption(
    val uri: String, val bitrate: Int = -1, val headers: Map<String, String> = emptyMap(),
    val hls: Boolean = false, val nativeTube: Boolean = false, val bytes: Long = -1
)
internal data class PlaybackTarget(val track: Track, val sources: List<MediaSourceOption>, val catalog: Boolean = false)
internal data class RecommendationSnapshot(val tracks: List<Track>, val rankedAt: Long)
internal data class ArtistChoice(val name: String, val art: String = "")
internal class StreamUnavailable(message: String) : Exception(message)

internal interface MusicRepository {
    fun library(): LocalLibrary
    fun rank(anchor: Track? = null, excluded: Collection<String> = emptyList(),
             limit: Int = 12, queue: Boolean = false, mode: PlayMode? = null): List<Track>
    fun search(query: String): List<Track>
    fun spotify(url: String): JSONObject
    fun home(country: String, cached: Boolean = false): List<Track>
    fun dailyMixes(): List<DailyMix>
    fun artist(name: String): JSONObject
    fun lyrics(track: Track): JSONObject
    fun resolve(track: Track, fresh: Boolean = false): PlaybackTarget
    fun warmRadio(track: Track)
    fun save(tracks: List<Track>)
    fun listen(id: String, track: Track, kind: String, heard: Long, duration: Long)
    fun vote(track: Track, value: Int)
    fun reset()
}

internal class Preferences(context: Context) {
    private val store = context.getSharedPreferences("ferrous_settings", Context.MODE_PRIVATE)
    fun value(key: String, fallback: String) = store.getString(key, fallback) ?: fallback
    fun enabled(key: String, fallback: Boolean = false) = store.getBoolean(key, fallback)
    fun set(key: String, value: String) = store.edit().putString(key, value).apply()
    fun set(key: String, value: Boolean) = store.edit().putBoolean(key, value).apply()
    fun names(key: String): List<String> = runCatching {
        val data = JSONArray(value(key, "[]"))
        List(data.length()) { data.getString(it) }
    }.getOrDefault(emptyList())

    fun setProfile(name: String, genres: List<String>, artists: List<String>) {
        store.edit().putString("listener_name", name)
            .putString("taste_genres", JSONArray(genres).toString())
            .putString("taste_artists", JSONArray(artists).toString())
            .putBoolean("profile_done", true).apply()
    }
}

internal class LocalMusicRepository(context: Context) : MusicRepository {
    private val app = context.applicationContext
    private val options = Preferences(app)
    val starter by lazy {
        Track.list(JSONArray(app.assets.open("starter.json").bufferedReader().use { it.readText() }))
    }
    val catalogFallback by lazy {
        Track.list(JSONArray(app.assets.open("catalog-fallback.json").bufferedReader().use { it.readText() }))
    }
    private val path get() = app.getDatabasePath("ferrous-listening.db").apply { parentFile?.mkdirs() }.absolutePath

    private fun call(operation: String, vararg params: Pair<String, Any?>): String {
        val module = python(app, path, starter)
        val payload = JSONObject()
        params.forEach { (key, value) -> if (value != null) payload.put(key, value) }
        return module.callAttr("call", path, operation, payload.toString()).toString()
    }

    fun backup() = JSONObject(call("backup"))
    fun restore(data:JSONObject) { call("restore","data" to data) }
    fun wrapped(start: Long, end: Long) = JSONObject(call("wrapped", "start" to start, "end" to end))
    fun recap() = JSONObject(call("recap"))
    override fun library(): LocalLibrary {
        val state = JSONObject(call("library"))
        return LocalLibrary(
            Track.list(state.optJSONArray("recent")), Track.list(state.optJSONArray("liked")),
            Track.list(state.optJSONArray("hidden")), Track.list(state.optJSONArray("local"))
        )
    }

    private fun taste() = JSONObject()
        .put("genres", JSONArray(options.names("taste_genres")))
        .put("artists", JSONArray(options.names("taste_artists")))

    override fun rank(anchor: Track?, excluded: Collection<String>, limit: Int, queue: Boolean, mode: PlayMode?): List<Track> =
        Track.list(JSONArray(call("rank", "anchor" to anchor?.toJson(), "excluded" to JSONArray(excluded.toList()),
            "limit" to limit, "queue" to queue, "mode" to mode?.id, "personalized" to options.enabled("personalized", true),
            "exploration" to options.value("exploration", "0.3").toDouble(),
            "exclude_demo" to (anchor?.provider != "demo"), "taste" to taste())))

    fun homeRecommendations(): RecommendationSnapshot {
        val data = JSONObject(call("home_recommendations", "taste" to taste(),
            "personalized" to options.enabled("personalized", true),
            "exploration" to options.value("exploration", "0.3").toDouble()))
        return RecommendationSnapshot(Track.list(data.optJSONArray("tracks")), data.optLong("at") * 1000)
    }

    override fun search(query: String) = Track.list(JSONArray(call("search", "query" to query)))
    override fun spotify(url: String) = JSONObject(call("spotify", "url" to url))
    fun album(track: Track) = JSONObject(call("album", "track" to track.toJson()))

    override fun home(country: String, cached: Boolean): List<Track> =
        Track.list(JSONArray(call(if (cached) "cached_home" else "home", "country" to country, "taste" to taste())))

    override fun dailyMixes(): List<DailyMix> {
        val date = java.time.LocalDate.now().toString()
        val response = JSONArray(call("daily_mixes", "day" to date,
            "personalized" to options.enabled("personalized", true),
            "exploration" to options.value("exploration", "0.3").toDouble(), "taste" to taste()))
        return List(response.length()) { index ->
            val mix = response.getJSONObject(index)
            DailyMix(mix.getString("title"), mix.getString("subtitle"), Track.list(mix.getJSONArray("tracks")))
        }
    }

    fun canPlayNatively(track: Track): Boolean =
        track.provider in listOf("demo", "local", "direct", "youtube", "spotify") || attachedAudio(track).isNotBlank()

    fun attachedAudio(track: Track): String {
        val copy = options.value("local_copy:${track.id}", "")
        if (copy.startsWith("content://") && runCatching {
            app.contentResolver.openFileDescriptor(android.net.Uri.parse(copy), "r")?.use { true } == true
        }.getOrDefault(false)) return copy
        return options.value("audio:${track.id}", "")
    }

    override fun artist(name: String) = JSONObject(call("artist", "name" to name))

    override fun lyrics(track: Track) = JSONObject(call("lyrics", "track" to track.toJson()))

    fun artistChoices(query: String): List<ArtistChoice> {
        val rows = JSONArray(call("artist_choices", "query" to query))
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            ArtistChoice(row.getString("name"), row.optString("art"))
        }
    }

    fun warmStream(track: Track) {
        if (track.provider in listOf("youtube", "spotify") && Downloads.savedFile(app, track) == null
            && attachedAudio(track).isBlank()) resolve(track)
    }

    override fun resolve(track: Track, fresh: Boolean): PlaybackTarget {
        Downloads.savedFile(app, track)?.let {
            return PlaybackTarget(track, listOf(MediaSourceOption(android.net.Uri.fromFile(it).toString())))
        }
        val custom = attachedAudio(track)
        if (custom.isNotBlank()) return PlaybackTarget(track, listOf(MediaSourceOption(custom)))
        return when (track.provider) {
            "demo" -> PlaybackTarget(track, listOf(MediaSourceOption("asset:///${track.ref}")))
            "local", "direct" -> PlaybackTarget(track, listOf(MediaSourceOption(track.ref)))
            else -> {
                val key = track.id + "|" + track.youtubeId
                if (fresh) {
                    matches.invalidate(key)
                    forgetWave(track.youtubeId.ifBlank { track.ref })
                }
                matches.get(key) {
                    val result = JSONObject(call("match_recording", "track" to track.toJson()))
                    if (result.has("error")) throw StreamUnavailable(result.getString("error"))
                    val matched = Track.fromJson(result.getJSONObject("track"))
                    val video = matched.youtubeId
                    if (!video.matches(Regex("[A-Za-z0-9_-]{11}")))
                        throw StreamUnavailable("No valid YouTube Music ID for " + track.title)
                    PlaybackTarget(matched, listOf(MediaSourceOption("wave://song/$video")), catalog = true)
                }
            }
        }
    }

    fun waveTicket(video: String): WaveTicket = tickets.get(video) {
        python(app, path, starter)
        val result = JSONObject(Python.getInstance().getModule("wave_adapter")
            .callAttr("prepare", video).toString())
        val uri = android.net.Uri.parse(result.getString("uri"))
        check(uri.scheme == "http" && uri.host == "127.0.0.1" && uri.port > 0) { "Invalid Wave relay" }
        WaveTicket(uri, result.getString("key"), result.getLong("length"), result.getLong("ttl") * 1000)
    }

    fun forgetWave(video: String) = tickets.invalidate(video)

    override fun warmRadio(track: Track) {
        call("related", "track" to track.toJson())
    }

    override fun save(tracks: List<Track>) {
        call("save", "tracks" to JSONArray(tracks.map(Track::toJson)))
    }

    override fun listen(id: String, track: Track, kind: String, heard: Long, duration: Long) {
        call("event", "event_id" to id, "track" to track.toJson(), "kind" to kind,
            "heard" to heard, "duration" to duration)
    }

    override fun vote(track: Track, value: Int) {
        call("feedback", "track" to track.toJson(), "value" to value)
    }

    override fun reset() { call("reset") }
 
    fun packageUpdates(action: String): JSONObject {
        python(app, path, starter)
        return JSONObject(Python.getInstance().getModule("package_updates").callAttr("run", action).toString())
    }

    companion object {
        private var module: PyObject? = null
        private val matches = StreamCache<PlaybackTarget>(SystemClock::elapsedRealtime, ttlMs = 3_600_000, capacity = 128)
        private val tickets = StreamCache<WaveTicket>(SystemClock::elapsedRealtime, ttlMs = 3_600_000,
            capacity = 12, remainingMs = { it.ttlMs })

        @Synchronized
        private fun python(context: Context, path: String, starter: List<Track>): PyObject {
            module?.let { return it }
            if (!Python.isStarted()) Python.start(AndroidPlatform(context))
            Python.getInstance().getModule("package_updates").callAttr("bootstrap", context.noBackupFilesDir.resolve("python-packages-30").absolutePath)
            return Python.getInstance().getModule("ferrous").also {
                val data = JSONObject().put("tracks", JSONArray(starter.map(Track::toJson)))
                it.callAttr("call", path, "init", data.toString())
                module = it
            }
        }
    }
}

internal object Work {
    private val io = Executors.newFixedThreadPool(4)
    private val playback = Executors.newFixedThreadPool(2)
    private val warming = Executors.newSingleThreadExecutor()
    private val images = Executors.newFixedThreadPool(3)
    val events = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun <T> run(work: () -> T, callback: (Result<T>) -> Unit) = on(io, work, callback)

    fun <T> stream(work: () -> T, callback: (Result<T>) -> Unit): java.util.concurrent.Future<*> =
        playback.submit {
            val result = runCatching(work)
            main.post { callback(result) }
        }

    fun prefetch(work: () -> Unit) = on(warming, work) { }

    fun <T> image(work: () -> T, callback: (Result<T>) -> Unit) = on(images, work, callback)

    fun <T> ordered(work: () -> T, callback: (Result<T>) -> Unit = {}) = on(events, work, callback)

    private fun <T> on(executor: Executor, work: () -> T, callback: (Result<T>) -> Unit) {
        executor.execute {
            val result = runCatching(work)
            main.post { callback(result) }
        }
    }
}
