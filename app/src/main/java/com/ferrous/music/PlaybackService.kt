package com.ferrous.music

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import java.util.UUID
import java.util.concurrent.Executors

internal object PlaybackView {
    var diagnostics = "No playback yet"
    var details: AudioDetails? = null
    var streamEngine: String? = null
    var bands: EqBands? = null
    var sleepDeadline = 0L
    var track: Track? = null
    var pending: Track? = null
    var error: String? = null
    var queue: List<Track> = emptyList()
    var suggestion: Track? = null
    var mode = PlayMode.PERSONAL
    private val listeners = linkedSetOf<() -> Unit>()
    fun add(listener: () -> Unit) { listeners.add(listener) }
    fun remove(listener: () -> Unit) { listeners.remove(listener) }
    fun update() { listeners.toList().forEach { it() } }
}

@UnstableApi
class PlaybackService : MediaSessionService() {
    private lateinit var repository: LocalMusicRepository
    private lateinit var preferences: Preferences
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val explicit = PlayQueue(Track::id)
    private var mode = PlayMode.PERSONAL
    private var searchAnchor: Track? = null
    private var planVersion = 0
    private lateinit var buffer: WaveBuffer
    private val warmCheck = Runnable { warmNext() }
    private val previous = mutableListOf<Track>()
    private val sessionPlayed = linkedSetOf<String>()
    private val sessionSelected = linkedSetOf<String>()
    private val failedTracks = linkedSetOf<String>()
    @Volatile private var nativeCatalogStream = false
    private var playbackSelectedAt = 0L
    private var active: Track? = null
    private var audioStarted = false
    private var eventId = ""
    private var heard = 0L
    private var startedAt = 0L
    private var activeDuration = 0L
    @Volatile private var generation = 0
    private var streamJob: java.util.concurrent.Future<*>? = null
    private lateinit var effects: AudioEffects
    private val audioEffectsWorker = Executors.newSingleThreadExecutor()
    private var equalizerSession = 0
    private val timerHandler = Handler(Looper.getMainLooper())
    private val cloud by lazy { FerrousCloud.get(this) }
    private val cloudTicker = object : Runnable {
        override fun run() {
            if (player.isPlaying) cloud.poll(active, "playing", foreground = false)
            timerHandler.postDelayed(this, 15_000)
        }
    }
    private var measuredBitrate = -1
    private var currentFormat: Format? = null
    private val sleep = Runnable {
        player.pause()
        PlaybackView.sleepDeadline = 0L
        PlaybackView.update()
    }
    private var closed = false
    private val widgetListener: () -> Unit = { Widgets.refresh(applicationContext) }

    private var retries = 0
    private fun checkpoint() {
        if (preferences.enabled("private_session")) return
        val t = active ?: return
        if (closed || player.currentMediaItem?.mediaId != t.id || player.playbackState == Player.STATE_ENDED) return
        SessionStore.save(applicationContext, SessionStore.Snapshot(t,explicit.entries,mode,searchAnchor,player.currentPosition))
    }
    private val saveTick = object : Runnable {
        override fun run() {
            if (!closed && player.isPlaying) {
                checkpoint()
                timerHandler.postDelayed(this,10000)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        timerHandler.postDelayed(cloudTicker, 15_000)
        repository = LocalMusicRepository(this)
        preferences = Preferences(this)
        buffer = WaveBuffer(this, repository)
        effects = AudioEffects(preferences)
        val load = WaveLoadControl {
            !preferences.enabled("battery_saver") && nativeCatalogStream && preferences.value("wave_prefetch", "auto") == "auto" && buffer.unmetered()
        }
        player = ExoPlayer.Builder(this).setLoadControl(load).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
        }
        val activity = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setSessionActivity(activity).setCallback(Commands()).build()
        Widgets.command = { action ->
            if (closed || active == null) false else {
                when (action) {
                    "play" -> if (player.playWhenReady) player.pause() else player.play()
                    "next" -> advance(true)
                    "previous" -> backTrack()
                }
                true
            }
        }
        PlaybackView.add(widgetListener)
        applyAudioSettings()
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format,
                                                   decoderReuseEvaluation: DecoderReuseEvaluation?) {
                currentFormat = format
                updateAudioDetails()
            }
            override fun onAudioSessionIdChanged(eventTime: AnalyticsListener.EventTime, audioSessionId: Int) {
                attachEffects(audioSessionId)
            }
        })
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                timerHandler.removeCallbacks(saveTick)
                checkpoint()
                if (isPlaying) {
                    timerHandler.postDelayed(saveTick,10000)
                    if (!audioStarted) PlaybackView.diagnostics = "First audio · ${SystemClock.elapsedRealtime()-playbackSelectedAt} ms · Retries $retries"
                }
                Widgets.playing = isPlaying
                widgetListener()
                settleClock()
                if (!isPlaying) stopWarmup()
                if (isPlaying && active != null) {
                    if (!audioStarted) {
                        active?.let { cloud.record(UUID.randomUUID().toString(), it, "start", 0, it.duration.coerceAtLeast(1)) }
                        if (nativeCatalogStream) {
                            val engine = "Wave Streamer"
                            Log.d("Ferrous", "Audio started via $engine in ${SystemClock.elapsedRealtime() - playbackSelectedAt} ms")
                        }
                    }
                    if (PlaybackView.pending?.id == active?.id) {
                        PlaybackView.pending = null
                        PlaybackView.error = null
                        PlaybackView.streamEngine = if (nativeCatalogStream) {
                            "Wave Streamer"
                        } else null
                        PlaybackView.update()
                    }
                    audioStarted = true
                    warmNext()
                    attachEffects(player.audioSessionId)
                    sessionPlayed.add(checkNotNull(active).id)
                    startedAt = SystemClock.elapsedRealtime()
                    if (player.duration > 0) activeDuration = player.duration
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (active == null || player.currentMediaItem == null) return
                if (state == Player.STATE_READY && player.duration > 0) activeDuration = player.duration
                if (state == Player.STATE_ENDED) {
                    finalizeListen("finish")
                    if (mode != PlayMode.ORDERED && preferences.enabled("repeat_one")) {
                        heard = 0
                        eventId = UUID.randomUUID().toString()
                        player.seekTo(0)
                        player.play()
                    } else if (explicit.entries.isNotEmpty() || preferences.enabled("autoplay", true)) advance(false)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = active ?: return
                if (player.currentMediaItem?.mediaId != track.id || player.playerError !== error) return
                settleClock()
                if (nativeCatalogStream) repository.forgetWave(track.youtubeId)
                stopWarmup()
                val http = generateSequence(error.cause) { it.cause }
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
                val detail = if (http == null) error.stackTraceToString()
                    else "HTTP ${http.responseCode} ${http.responseMessage.orEmpty()}\n${String(http.responseBody)}"
                PlaybackView.diagnostics = error.errorCodeName + " · " + (http?.responseCode ?: "network") + " · retries $retries"
                if (nativeCatalogStream && retries < 2 && player.playWhenReady &&
                    (http?.responseCode in listOf(408,410,500,502,503,504) || http == null &&
                        error.errorCode in listOf(2001,2002))) {
                    val stamp = generation
                    val position = player.currentPosition.coerceAtLeast(0)
                    retries++
                    timerHandler.postDelayed({
                        if (!closed && generation == stamp && player.playWhenReady && player.playerError === error)
                            open(track,false,true,position,true)
                    }, 1000L * retries * retries)
                    return
                }
                failPlayback(track, "${track.title} · ${error.errorCodeName}\n$detail"
                    .replace(Regex("https?://[^\\s]+"), "[URL hidden]"))
            }
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    private inner class Commands : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val result = super.onConnect(session, controller)
            if (controller.packageName != packageName) return result
            val commands = result.availableSessionCommands.buildUpon()
            COMMANDS.forEach { commands.add(SessionCommand(it, Bundle.EMPTY)) }
            return MediaSession.ConnectionResult.accept(commands.build(), result.availablePlayerCommands)
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo,
                                     customCommand: SessionCommand, args: Bundle) = Futures.immediateFuture(
            if (controller.packageName != packageName) SessionResult(SessionError.ERROR_PERMISSION_DENIED)
            else {
                val track = args.getString("track")?.let { runCatching { Track.fromJson(org.json.JSONObject(it)) }.getOrNull() }
                val tracks = if (args.containsKey("batch")) SessionStore.take(args.getString("batch").orEmpty()) else args.getString("tracks")?.let {
                    runCatching { Track.list(org.json.JSONArray(it)) }.getOrDefault(emptyList())
                } ?: emptyList()
                when (customCommand.customAction) {
                    "open" -> track?.let { start(it, PlayMode.fromId(args.getString("mode"))) }
                    "reload" -> track?.let { finalizeListen("leave"); open(it, remember = false, refreshUrl = true) }
                    "resume-session" -> SessionStore.read(this@PlaybackService)?.let {
                        explicit.replace(it.queue)
                        setMode(it.mode,it.anchor)
                        open(it.track,false,false,it.position)
                    }
                    "radio" -> {
                        val index = args.getInt("index")
                        tracks.getOrNull(index)?.let {
                            previous.clear()
                            previous.addAll(tracks.take(index))
                            explicit.replace(tracks.drop(index + 1))
                            setMode(PlayMode.ORDERED)
                            select(it, remember = false)
                        }
                    }
                    "queue-play" -> {
                        val index = args.getInt("index")
                        val visited = explicit.entries.take(index.coerceIn(0, explicit.entries.size))
                        explicit.startAt(index)?.let {
                            active?.let(previous::add)
                            previous.addAll(visited)
                            setMode(PlayMode.ORDERED)
                            select(it, remember = false)
                        }
                    }
                    "enqueue", "play-next" -> track?.let { t ->
                        if (active?.id != t.id && PlaybackView.pending?.id != t.id) {
                            explicit.add(t, first = customCommand.customAction == "play-next")
                            queueChanged()
                        }
                    }
                    "remove" -> track?.let { explicit.remove(it.id); queueChanged() }
                    "move" -> track?.let { explicit.move(it.id, args.getInt("index")); queueChanged() }
                    "clear-queue" -> { explicit.replace(emptyList()); queueChanged() }
                    "next" -> advance(true)
                    "previous" -> backTrack()
                    "audio-settings" -> applyAudioSettings()
                    "sleep" -> setSleep(args.getInt("minutes"))
                    "refresh" -> { updateSuggestion(); warmNext() }
                }
                SessionResult(SessionResult.RESULT_SUCCESS)
            }
        )
    }

    private fun settleClock() {
        if (startedAt > 0) {
            heard += SystemClock.elapsedRealtime() - startedAt
            startedAt = 0
        }
    }

    private fun finalizeListen(kind: String) {
        val track = active ?: return
        settleClock()
        val duration = activeDuration
        val played = if (duration > 0) heard.coerceAtMost(duration) else heard
        val id = eventId
        if (id.isEmpty() || !audioStarted || (kind != "skip" && played < 1500)) return
        eventId = ""
        if (preferences.enabled("private_session")) return
        cloud.record(id, track, kind, played, duration)
        Work.ordered({ repository.listen(id, track, kind, played, duration) }, ::reportWrite)
    }

    private fun reportWrite(result: Result<Unit>) {
        result.exceptionOrNull()?.let { Log.w("Ferrous", "Could not write a listening event", it) }
    }

    private fun setMode(value: PlayMode, anchor: Track? = null) {
        mode = value
        PlaybackView.mode = value
        searchAnchor = anchor
        PlaybackView.suggestion = null
        planVersion++
    }

    private fun start(track: Track, value: PlayMode) {
        setMode(value, track.takeIf { value == PlayMode.SEARCH })
        explicit.remove(track.id)
        select(track)
    }

    private fun queueChanged() {
        publishQueue()
        updateSuggestion()
    }

    private fun select(track: Track, remember: Boolean = true) {
        if (PlaybackView.pending?.id == track.id &&
            (player.currentMediaItem == null || player.playWhenReady)) return
        failedTracks.remove(track.id)
        if (player.currentMediaItem != null && player.playerError == null && active?.id == track.id && active != null && eventId.isNotEmpty()) {
            finalizeListen("leave")
            logReplay(track)
            heard = 0
            eventId = UUID.randomUUID().toString()
            startedAt = if (player.isPlaying) SystemClock.elapsedRealtime() else 0
            player.seekTo(0)
            player.play()
            queueChanged()
            return
        }
        if (track.id in sessionPlayed && track.id != active?.id) logReplay(track)
        finalizeListen("leave")
        open(track, remember = remember)
    }

    private fun logReplay(track: Track) {
        if (preferences.enabled("private_session")) return
        Work.ordered({ repository.listen(UUID.randomUUID().toString(), track, "replay", 0, track.duration) }, ::reportWrite)
    }

    private fun open(track: Track, remember: Boolean = true, refreshUrl: Boolean = false,
                     resumeAt: Long = 0, recovering: Boolean = false) {
        if (!recovering) retries = 0 else settleClock()
        stopWarmup()
        val request = ++generation
        streamJob?.cancel(true)
        sessionSelected.add(track.id)
        playbackSelectedAt = SystemClock.elapsedRealtime()
        nativeCatalogStream = false
        audioStarted = false
        eventId = ""
        PlaybackView.details = null
        PlaybackView.streamEngine = null
        measuredBitrate = -1
        currentFormat = null
        val last = active
        if (remember && last != null && last.id != track.id) previous.add(last)
        while (previous.size > 100) previous.removeAt(0)
        active = null
        startedAt = 0
        if (!recovering) heard = 0
        player.clearMediaItems()
        PlaybackView.track = null
        PlaybackView.pending = track
        PlaybackView.error = null
        PlaybackView.suggestion = null
        publishQueue()
        streamJob = Work.stream({
            if (request != generation) throw java.util.concurrent.CancellationException()
            repository.resolve(track, fresh = refreshUrl)
        }) { result ->
            if (closed || request != generation) return@stream
            streamJob = null
            result.onSuccess { target ->
                val resolved = target.track
                active = resolved
                activeDuration = resolved.duration
                eventId = UUID.randomUUID().toString()
                PlaybackView.track = resolved
                nativeCatalogStream = target.catalog
                prepareSource(resolved, target.sources.first(), resumeAt)
                if (resolved.provider == "local" || resolved.provider == "demo") {
                    Work.run({ localBitrate(resolved) }) { info ->
                        if (!closed && request == generation) {
                            measuredBitrate = info.getOrDefault(-1)
                            updateAudioDetails()
                        }
                    }
                }
                updateSuggestion()
                if (mode == PlayMode.SEARCH && searchAnchor?.id == resolved.id) {
                    searchAnchor = resolved
                    Work.run({ repository.warmRadio(resolved) }) { warmed ->
                        if (!closed && request == generation && warmed.isSuccess) updateSuggestion()
                    }
                }
            }.onFailure {
                Log.i("Ferrous", "Provider could not resolve ${track.id}: ${it.javaClass.simpleName}")
                active = track
                PlaybackView.track = track
                val causes = generateSequence(it) { cause -> cause.cause }.take(8).toList()
                val detail = causes.filterIsInstance<StreamUnavailable>().firstOrNull()?.message
                    ?: "Audio resolution failed (${causes.last().javaClass.simpleName})."
                failPlayback(track, detail)
                updateSuggestion()
            }
            PlaybackView.update()
        }
    }

    private fun failPlayback(track: Track, message: String) {
        failedTracks.add(track.id)
        PlaybackView.pending = null
        PlaybackView.streamEngine = null
        PlaybackView.error = message
        PlaybackView.update()
    }

    private fun prepareSource(track: Track, source: MediaSourceOption, position: Long = 0,
                              shouldPlay: Boolean = true) {
        measuredBitrate = source.bitrate
        currentFormat = null
        PlaybackView.details = null
        val metadata = MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album)
        if (track.art.startsWith("https://")) metadata.setArtworkUri(Uri.parse(track.art))
        val item = MediaItem.Builder().setMediaId(track.id).setUri(source.uri).setMediaMetadata(metadata.build())
        if (source.hls) item.setMimeType(MimeTypes.APPLICATION_M3U8)
        val media = if (nativeCatalogStream) {
            DefaultMediaSourceFactory(buffer.source()).createMediaSource(item.build())
        } else {
            val http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(7000).setReadTimeoutMs(9000)
                .setUserAgent(source.headers["User-Agent"]).setDefaultRequestProperties(source.headers)
            DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
                .setLoadErrorHandlingPolicy(StreamRetryPolicy).createMediaSource(item.build())
        }
        player.setMediaSource(media, position)
        player.playWhenReady = shouldPlay
        player.prepare()
    }

    private object StreamRetryPolicy : DefaultLoadErrorHandlingPolicy(1) {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val rejection = generateSequence<Throwable>(loadErrorInfo.exception) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
            if (rejection in listOf(401, 403, 404, 410, 416, 429)) return C.TIME_UNSET
            return super.getRetryDelayMsFor(loadErrorInfo)
        }
    }

    private fun localBitrate(track: Track): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            if (track.provider == "demo") {
                assets.openFd(track.ref).use { retriever.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            } else retriever.setDataSource(this, Uri.parse(track.ref))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: -1
        } finally {
            retriever.release()
        }
    }

    private fun updateAudioDetails() {
        PlaybackView.details = currentFormat?.let { AudioDetails.from(it, measuredBitrate) }
        PlaybackView.update()
    }

    private fun attachEffects(id: Int) {
        if (id <= 0 || id == equalizerSession) return
        equalizerSession = id
        audioEffectsWorker.execute {
            val bands = effects.attach(id)
            timerHandler.post {
                if (!closed && equalizerSession == id) {
                    PlaybackView.bands = bands
                    PlaybackView.update()
                }
            }
        }
    }

    private fun applyAudioSettings() {
        audioEffectsWorker.execute(effects::apply)
        val speed = preferences.value("speed", "1.0").toFloatOrNull()?.coerceIn(.75f, 1.5f) ?: 1f
        player.setPlaybackSpeed(speed)
    }

    private fun setSleep(minutes: Int) {
        timerHandler.removeCallbacks(sleep)
        val delay = minutes.coerceIn(0, 120) * 60_000L
        PlaybackView.sleepDeadline = if (delay > 0) SystemClock.elapsedRealtime() + delay else 0L
        if (delay > 0) timerHandler.postDelayed(sleep, delay)
        PlaybackView.update()
    }

    private fun publishQueue() {
        checkpoint()
        PlaybackView.queue = explicit.entries
        PlaybackView.update()
    }

    private fun advance(skipped: Boolean) {
        val anchor = active ?: PlaybackView.pending
        val forecast = PlaybackView.suggestion
        if (skipped) {
            finalizeListen("skip")
            player.pause()
        }
        explicit.takeNext(shuffle = mode != PlayMode.ORDERED && preferences.enabled("shuffle"))?.let {
            open(it)
            return
        }
        if (mode == PlayMode.ORDERED || (!skipped && !preferences.enabled("autoplay", true))) {
            ++generation
            streamJob?.cancel(true)
            streamJob = null
            PlaybackView.pending = null
            PlaybackView.suggestion = null
            publishQueue()
            return
        }
        if (forecast != null && forecast.id !in failedTracks && forecast.id !in sessionSelected) {
            open(forecast)
            return
        }
        val request = ++generation
        streamJob?.cancel(true)
        streamJob = null
        val seed = searchAnchor ?: anchor
        val queueMode = mode
        val excluded = tracksToExclude()
        Work.ordered({ nextRanked(seed, excluded, queueMode) }) { result ->
            if (closed || request != generation) return@ordered
            val next = result.getOrNull()
            if (next == null) {
                PlaybackView.pending = null
                PlaybackView.suggestion = null
                if (skipped) PlaybackView.error = "No fresh tracks in this session. Search or add music to the queue."
                PlaybackView.update()
            } else open(next)
        }
    }

    private fun backTrack() {
        val track = active
        if (track != null && player.currentPosition > 4000) {
            finalizeListen("leave")
            logReplay(track)
            heard = 0
            eventId = UUID.randomUUID().toString()
            startedAt = if (player.isPlaying) SystemClock.elapsedRealtime() else 0
            player.seekTo(0)
        } else {
            val item = previous.removeLastOrNull() ?: return
            finalizeListen("leave")
            if (mode == PlayMode.ORDERED && track != null && track.id != item.id) explicit.add(track, first = true)
            open(item, remember = false)
        }
    }

    private fun tracksToExclude(): List<String> =
        sessionSelected.toList() + failedTracks + listOfNotNull(active?.id, PlaybackView.pending?.id) +
            explicit.entries.map(Track::id)

    private fun nextRanked(seed: Track?, excluded: List<String>, queueMode: PlayMode): Track? =
        repository.rank(seed, excluded, limit = 12, queue = true, mode = queueMode)
            .firstOrNull(repository::canPlayNatively)

    private fun stopWarmup() {
        timerHandler.removeCallbacks(warmCheck)
        buffer.cancel()
    }

    private fun warmNext() {
        timerHandler.removeCallbacks(warmCheck)
        val choice = preferences.value("wave_prefetch", "auto")
        if (preferences.enabled("battery_saver") || closed || !audioStarted || !player.isPlaying || choice == "off") {
            stopWarmup()
            return
        }
        val queue = explicit.forecast(mode != PlayMode.ORDERED && preferences.enabled("shuffle"))
            .ifEmpty { listOfNotNull(PlaybackView.suggestion) }
        if (queue.isEmpty()) { stopWarmup(); return }
        val remaining = player.duration - player.currentPosition
        val threshold = if (remaining in 1..3000) remaining - 150 else 2500L
        if (nativeCatalogStream && player.totalBufferedDuration < threshold) {
            buffer.cancel()
            timerHandler.postDelayed(warmCheck, 750)
            return
        }
        val battery = getSystemService(android.os.BatteryManager::class.java)
        val low = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..15 && !battery.isCharging
        val power = getSystemService(android.os.PowerManager::class.java)
        if (power.isPowerSaveMode || (android.os.Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= 3)) {
            stopWarmup()
            return
        }
        buffer.schedule(queue, choice == "auto" && !low)
        timerHandler.postDelayed(warmCheck, 5000)
    }

    private val ai by lazy { AiClient(applicationContext) }

    private fun updateSuggestion() {
        val explicitNext = explicit.entries.firstOrNull()
        val revision = ++planVersion
        if (explicitNext != null || mode == PlayMode.ORDERED || !preferences.enabled("autoplay", true)) {
            PlaybackView.suggestion = null
            warmNext()
            PlaybackView.update()
            return
        }
        if (PlaybackView.suggestion == null) stopWarmup()
        val anchor = active ?: return
        val request = generation
        val seed = searchAnchor ?: anchor
        val excluded = tracksToExclude()
        val queueMode = mode
        Work.ordered({
            repository.rank(seed, excluded, limit = 12, queue = true, mode = queueMode)
                .filter(repository::canPlayNatively)
        }) { result ->
            fun current() = !closed && request == generation && revision == planVersion &&
                explicit.entries.isEmpty() && preferences.enabled("autoplay",true)
            if (current()) {
                val candidates = result.getOrNull().orEmpty()
                PlaybackView.suggestion = candidates.firstOrNull()
                warmNext()
                PlaybackView.update()
                ai.refine(candidates, anchor) { ranked ->
                    val pick = ranked.firstOrNull()
                    if (current() && pick != null && pick.id !in tracksToExclude() &&
                        pick.id != PlaybackView.suggestion?.id && (player.duration <= 0 ||
                            player.duration - player.currentPosition > 15000)) {
                        PlaybackView.suggestion = pick
                        warmNext()
                        PlaybackView.update()
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        timerHandler.removeCallbacks(cloudTicker)
        checkpoint()
        timerHandler.removeCallbacks(saveTick)
        closed = true
        streamJob?.cancel(true)
        timerHandler.removeCallbacks(warmCheck)
        if (::buffer.isInitialized) buffer.close()
        if (::player.isInitialized) {
            finalizeListen("leave")
            session.release()
            player.release()
        }
        timerHandler.removeCallbacks(sleep)
        audioEffectsWorker.execute(effects::release)
        audioEffectsWorker.shutdown()
        PlaybackView.details = null
        PlaybackView.streamEngine = null
        PlaybackView.bands = null
        PlaybackView.sleepDeadline = 0
        PlaybackView.pending = null
        PlaybackView.track = null
        PlaybackView.error = null
        PlaybackView.suggestion = null
        PlaybackView.queue = emptyList()
        PlaybackView.update()
        Widgets.command = null
        Widgets.playing = false
        PlaybackView.remove(widgetListener)
        widgetListener()
        super.onDestroy()
    }

    companion object {
        val COMMANDS = listOf("resume-session","open", "reload", "radio", "enqueue", "play-next", "queue-play", "remove", "move",
            "clear-queue", "next", "previous", "refresh", "audio-settings", "sleep")
    }
}
