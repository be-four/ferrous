package com.ferrous.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class CloudError(val code: Int, message: String) : Exception(message)

internal data class TrendingEntry(val title: String, val artist: String, val starts: Long)
internal data class TrendingChart(val window: String, val fromDate: String, val throughDate: String,
    val tracks: List<TrendingEntry>, val artists: List<TrendingEntry>)

internal object CloudContract {
    fun trending(data: JSONObject, window: String): TrendingChart {
        require(window in setOf("day", "week", "month") && data.getString("window") == window)
        require(data.getString("metric") == "playback_started" && data.getString("timezone") == "UTC")
        fun rows(key: String, artist: Boolean): List<TrendingEntry> {
            val raw = data.getJSONArray(key)
            return (0 until minOf(raw.length(), 10)).mapNotNull { i ->
                val item = raw.optJSONObject(i) ?: return@mapNotNull null
                val title = item.optString(if (artist) "name" else "title").trim().take(160)
                val starts = item.optLong("starts", 0)
                if (title.isBlank() || starts <= 0) null else TrendingEntry(title,
                    if (artist) "" else item.optString("artist").trim().take(160), starts)
            }
        }
        return TrendingChart(window, data.getString("from_date"), data.getString("through_date"),
            rows("tracks", false), rows("artists", true))
    }
    const val backend = "https://ferrous-backend-liard.vercel.app/api/v1"
    const val version = "1.24.0"
    const val batchSize = 50
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun safeId(value: String) = if (value.matches(Regex("[A-Za-z0-9:_-]{1,128}"))) value else "id:" + hash(value)
    fun publicTrack(track: Track) = track.provider in setOf("spotify", "youtube", "demo", "ytmusic")
    fun song(track: Track) = JSONObject().put("track_id", safeId(track.id))
        .put("title", track.title.trim().ifBlank { "Untitled" }.take(160))
        .put("artist", track.artist.trim().ifBlank { "Unknown artist" }.take(160))
        .put("artist_id", safeId(track.artistIds.firstOrNull()?.takeIf { it.isNotBlank() } ?: "artist:" + hash(track.artist)))
    fun event(id: String, track: Track, kind: String, heard: Long, duration: Long, now: Instant): JSONObject? {
        if (!publicTrack(track) || heard < 0 || duration <= 0) return null
        val uuid = runCatching { UUID.fromString(id).toString() }.getOrNull() ?: return null
        val type = when (kind) { "finish" -> "playback_completed"; "skip" -> "track_skipped"; "leave" -> "playback_paused"; "start" -> "playback_started"; else -> return null }
        return JSONObject().put("event_id", uuid).put("track", song(track)).put("occurred_at", now.epochSecond).put("kind", type)
    }
    fun heartbeat(sequence: Long, track: Track?, state: String, share: Boolean): JSONObject {
        val playing = state == "playing" && track != null && publicTrack(track)
        return JSONObject().put("app_version", version).put("sequence", sequence)
            .put("state", if (playing) "playing" else if (state == "paused") "paused" else "idle").apply {
                if (playing) put("track", if (share) song(checkNotNull(track)) else JSONObject().put("track_id", "private").put("artist_id", "private").put("title", "Private listening").put("artist", "Private listening"))
            }
    }
    fun httpsLink(value: String): Boolean = runCatching {
        val uri = java.net.URI(value); uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)
    fun campaignArtwork(value: String): Boolean = httpsLink(value) && runCatching {
        val uri = java.net.URI(value)
        val host = uri.host.lowercase(java.util.Locale.ROOT)
        (uri.port == -1 || uri.port == 443) && (host == "i.scdn.co" || host.endsWith(".public.blob.vercel-storage.com"))
    }.getOrDefault(false)
    fun campaignPlacement(item: JSONObject, placement: String): Boolean {
        val selected = item.optString("placement", "both")
        return selected == "both" || selected == placement
    }
    fun updateLink(value: String): Boolean = httpsLink(value) && runCatching {
        val uri = java.net.URI(value); uri.host.equals("github.com", true) && uri.path.startsWith("/be-four/ferrous/releases/")
    }.getOrDefault(false)
    // Dismiss a published revision, not its permanent campaign ID. Editing
    // content or artwork creates a new revision without re-showing unchanged ones.
    fun campaignRevision(item: JSONObject): String {
        val fields = listOf("id","title","body","category","image_url","action_url","action_label","placement","starts_at","ends_at","minimum_app_version","maximum_app_version")
        return "rev:" + hash(JSONArray(fields.map { item.optString(it, "") }).toString())
    }
    fun campaignDismissed(item: JSONObject, dismissed: Set<String>): Boolean {
        if (campaignRevision(item) in dismissed) return true
        // Older installs saved plain IDs. Preserve old text dismissals, but allow
        // a newly rich campaign to appear instead of hiding it forever.
        return !campaignArtwork(item.optString("image_url", "")) && item.optString("id") in dismissed
    }
    fun activeAnnouncements(raw: JSONArray, now: Long, dismissed: Set<String>): JSONArray = JSONArray().apply {
        (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }.filter {
            it.optBoolean("enabled", true) && it.optLong("starts_at") <= now && now < it.optLong("ends_at") &&
                it.optString("id").isNotBlank() && !campaignDismissed(it, dismissed)
        }.sortedByDescending { it.optInt("priority") }.take(20).forEach { put(it) }
    }
}

/** Separate cloud worker. Public bootstrap does not create an installation. */
internal class FerrousCloud private constructor(context: Context) {
    private val store = context.getSharedPreferences("ferrous_cloud_v2", Context.MODE_PRIVATE)
    private val sessionPrefs = Preferences(context)
    private val worker = Executors.newSingleThreadExecutor()
    private val bootstrapWorker = Executors.newSingleThreadExecutor()
    private val trendingWorker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val callbacks = linkedSetOf<() -> Unit>()
    private val busy = AtomicBoolean()
    private val bootstrapBusy = AtomicBoolean()
    @Volatile var foregroundVisible = false
    @Volatile private var lastPoll = -60_000L
    @Volatile private var lastBootstrap = -60_000L
    @Volatile private var retryAfter = 0L
    @Volatile private var failures = 0
    @Volatile private var suppress = false
    @Volatile var config = JSONObject()
        private set
    @Volatile var preferences = json("preferences")
        private set
    @Volatile var campaignFeed = JSONArray()
        private set
    @Volatile var connection = ""
        private set
    @Volatile var updateAvailable = false
        private set
    @Volatile var updateRequired = false
        private set
    @Volatile var bootstrapComplete = false
        private set
    private val alias = "ferrous-cloud-installation-v2"
    init {
        // Do not import incompatible legacy credentials or previously queued private activity.
        context.getSharedPreferences("ferrous_cloud", Context.MODE_PRIVATE).edit().clear().apply()
        val cached = json("bootstrap")
        val age = Instant.now().epochSecond - store.getLong("bootstrap_at", 0)
        if (age in 0..86400) applyBootstrap(cached)
    }
    fun subscribe(callback: () -> Unit) { callbacks.add(callback) }
    fun unsubscribe(callback: () -> Unit) { callbacks.remove(callback) }
    private fun notifyScreen() { main.post { callbacks.toList().forEach { it() } } }
    private fun json(key: String) = runCatching { JSONObject(store.getString(key, "{}").orEmpty()) }.getOrDefault(JSONObject())
    private fun queue() = runCatching { JSONArray(store.getString("events", "[]").orEmpty()) }.getOrDefault(JSONArray())
    private fun saveQueue(events: JSONArray) { store.edit().putString("events", events.toString()).commit() }
    private fun enabled() = !suppress && !sessionPrefs.enabled("private_session") && preferences.optBoolean("analytics") && !store.getBoolean("pending_revoke", false)
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun token(): String? = store.getString("token", null)?.let { sealed ->
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }
    private fun saveToken(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        check(cipher.iv.size == 12)
        check(store.edit().putString("token", Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)).commit())
    }
    private fun request(method: String, path: String, payload: JSONObject? = null, credential: String? = null): String {
        val conn = (URL(CloudContract.backend + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method; instanceFollowRedirects = false; connectTimeout = 3500; readTimeout = 4500
            setRequestProperty("Accept", "application/json")
            if (credential != null) setRequestProperty("Authorization", "Bearer $credential")
            if (payload != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            if (payload != null) conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            if (status !in 200..299) throw CloudError(status, "Cloud request failed (HTTP $status).")
            if (status == 204) return ""
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
    }
    @Synchronized private fun applyBootstrap(data: JSONObject) {
        val remote = data.optJSONObject("config") ?: return
        val features = remote.optJSONObject("features") ?: JSONObject()
        config = JSONObject(remote.toString()).apply {
            put("downloads_enabled", features.optBoolean("downloads_enabled", true))
            put("lyrics_enabled", features.optBoolean("lyrics_enabled", true))
            put("announcements_enabled", features.optBoolean("announcements_enabled", true))
        }
        updateAvailable = data.optBoolean("update_available")
        updateRequired = data.optBoolean("update_required")
        campaignFeed = if (preferences.optBoolean("announcements", true) && config.optBoolean("announcements_enabled", true))
            CloudContract.activeAnnouncements(data.optJSONArray("announcements") ?: JSONArray(), Instant.now().epochSecond, store.getStringSet("dismissed", emptySet()).orEmpty()) else JSONArray()
    }
    fun bootstrap(force: Boolean = false, completion: (() -> Unit)? = null) {
        val now = SystemClock.elapsedRealtime()
        if ((!force && now - lastBootstrap < 60_000) || !bootstrapBusy.compareAndSet(false, true)) { completion?.let { main.post(it) }; return }
        lastBootstrap = now
        bootstrapWorker.execute {
            try {
                val data = JSONObject(request("GET", "/bootstrap?app_version=${CloudContract.version}"))
                check(data.has("config"))
                store.edit().putString("bootstrap", data.toString()).putLong("bootstrap_at", Instant.now().epochSecond).apply()
                applyBootstrap(data); connection = ""
            } catch (_: Exception) {
                if (Instant.now().epochSecond - store.getLong("bootstrap_at", 0) !in 0..86400) {
                    config = JSONObject(); campaignFeed = JSONArray(); updateAvailable = false; updateRequired = false
                } else applyBootstrap(json("bootstrap"))
                connection = "Cloud temporarily unavailable. Local listening is available."
            } finally {
                bootstrapComplete = true; bootstrapBusy.set(false); notifyScreen(); completion?.let { main.post(it) }
            }
        }
    }
    private fun setPrefs(a: Boolean, l: Boolean, n: Boolean) {
        preferences = JSONObject().put("analytics", a).put("share_now_playing", a && l).put("announcements", n)
        store.edit().putString("preferences", preferences.toString()).commit(); applyBootstrap(json("bootstrap"))
    }
    private fun consentBody(a: Boolean, l: Boolean) = JSONObject().put("analytics", a).put("live_listening", a && l)
    fun privacy(analytics: Boolean, live: Boolean, announcements: Boolean, completion: (Result<Unit>) -> Unit) {
        val old = preferences
        if (!analytics || !live) suppress = true
        action(completion) {
            val had = old.optBoolean("analytics"); val shared = old.optBoolean("share_now_playing")
            if (!analytics) {
                setPrefs(false, false, announcements); saveQueue(JSONArray())
                val auth = token()
                if (auth != null && (had || store.getBoolean("pending_revoke", false))) {
                    store.edit().putBoolean("pending_revoke", true).commit()
                    request("PUT", "/me/consent", consentBody(false, false), auth)
                    store.edit().remove("pending_revoke").commit()
                }
            } else {
                val auth = token()
                check(!store.getBoolean("pending_delete", false)) { "Finish deleting your previous installation first." }
                if (!live && shared) { setPrefs(had, false, announcements); store.edit().putBoolean("pending_revoke", true).commit() }
                if (auth == null) {
                    val data = JSONObject(request("POST", "/installations", JSONObject().put("app_version", CloudContract.version).put("consent", consentBody(true, live))))
                    saveToken(data.getString("access_token")); store.edit().remove("sequence").commit()
                } else request("PUT", "/me/consent", consentBody(true, live), auth)
                store.edit().remove("pending_revoke").commit(); setPrefs(true, live, announcements)
            }
            suppress = false
        }
    }
    fun clearHistory(completion: (Result<Unit>) -> Unit) {
        suppress = true
        action(completion) {
            setPrefs(false, false, preferences.optBoolean("announcements", true)); saveQueue(JSONArray())
            store.edit().putBoolean("pending_delete", true).commit()
            deleteInstallation(); suppress = false
        }
    }
    private fun deleteInstallation() {
        token()?.let { auth -> try { request("DELETE", "/me", credential = auth) } catch (e: CloudError) { if (e.code != 401) throw e } }
        store.edit().remove("token").remove("sequence").remove("pending_delete").remove("pending_revoke").commit()
    }
    fun record(id: String, track: Track, kind: String, heard: Long, duration: Long) {
        if (!enabled()) return
        val event = CloudContract.event(id, track, kind, heard, duration, Instant.now()) ?: return
        worker.execute {
            if (!enabled()) return@execute
            val events = queue(); while (events.length() >= 1000) events.remove(0)
            events.put(event); saveQueue(events)
        }
    }
    private fun sendBatch(auth: String) {
        val raw = queue(); val kept = JSONArray(); val batch = JSONArray(); val now = Instant.now().epochSecond
        for (i in 0 until raw.length()) {
            val item = raw.optJSONObject(i) ?: continue
            if (item.optLong("occurred_at") !in (now-604800)..(now+60)) continue
            kept.put(item); if (batch.length() < CloudContract.batchSize) batch.put(item)
        }
        saveQueue(kept)
        if (batch.length() == 0 || !enabled()) return
        try { request("POST", "/telemetry/events", JSONObject().put("events", batch), auth) }
        catch (e: CloudError) { if (e.code != 422) throw e }
        repeat(batch.length()) { kept.remove(0) }; saveQueue(kept)
    }
    fun poll(track: Track?, state: String, foreground: Boolean) {
        if (foreground || foregroundVisible) bootstrap()
        val now = SystemClock.elapsedRealtime()
        if (!enabled() && !store.getBoolean("pending_revoke", false) && !store.getBoolean("pending_delete", false)) return
        if (now < retryAfter || now - lastPoll < 45_000 || !busy.compareAndSet(false, true)) return
        lastPoll = now
        worker.execute {
            try {
                if (store.getBoolean("pending_delete", false)) deleteInstallation()
                val auth = token() ?: return@execute
                if (store.getBoolean("pending_revoke", false)) {
                    request("PUT", "/me/consent", consentBody(preferences.optBoolean("analytics"), preferences.optBoolean("share_now_playing")), auth)
                    store.edit().remove("pending_revoke").commit(); suppress = false
                }
                if (enabled()) {
                    val seq = store.getLong("sequence", 0) + 1; store.edit().putLong("sequence", seq).commit()
                    request("POST", "/telemetry/heartbeat", CloudContract.heartbeat(seq, track, state, preferences.optBoolean("share_now_playing")), auth)
                    sendBatch(auth)
                }
                failures = 0; retryAfter = 0
            } catch (e: Exception) {
                if (e is CloudError && e.code in listOf(401,403)) {
                    setPrefs(false,false,preferences.optBoolean("announcements",true)); saveQueue(JSONArray())
                    if (e.code == 401) store.edit().remove("token").remove("pending_revoke").remove("pending_delete").commit()
                }
                failures = (failures + 1).coerceAtMost(5)
                retryAfter = SystemClock.elapsedRealtime() + (45_000L shl failures) + kotlin.random.Random.nextLong(5000)
            } finally { busy.set(false) }
        }
    }
    fun interact(id: String, dismissed: Boolean, completion: (Result<Unit>) -> Unit) = action(completion) {
        if (dismissed) {
            val ids = store.getStringSet("dismissed", emptySet()).orEmpty().toMutableSet(); ids.add(id)
            store.edit().putStringSet("dismissed", ids.toList().takeLast(250).toSet()).commit(); applyBootstrap(json("bootstrap"))
        }
    }
    fun trending(window: String, completion: (Result<TrendingChart>) -> Unit) {
        require(window in setOf("day", "week", "month"))
        trendingWorker.execute {
            val result = runCatching { CloudContract.trending(JSONObject(request("GET", "/trending?window=$window")), window) }
            main.post { completion(result) }
        }
    }
    private fun action(completion: (Result<Unit>) -> Unit, work: () -> Unit) {
        worker.execute { val result = runCatching(work); main.post { completion(result) }; notifyScreen() }
    }
    companion object {
        @Volatile private var instance: FerrousCloud? = null
        @Synchronized fun get(context: Context): FerrousCloud = instance ?: FerrousCloud(context.applicationContext).also { instance = it }
    }
}
