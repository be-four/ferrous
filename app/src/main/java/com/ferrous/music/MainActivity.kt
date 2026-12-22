package com.ferrous.music

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Bitmap
import android.media.AudioManager
import android.provider.Settings
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executor

@UnstableApi
class MainActivity : Activity() {
    private lateinit var preferences: Preferences
    private lateinit var repository: LocalMusicRepository
    private lateinit var design: Design
    private val palette get() = design.colors
    private val handler = Handler(Looper.getMainLooper())
    private var library = LocalLibrary()
    private var recommendations: List<Track> = emptyList()
    private var feedGeneration = 0
    private var online: List<Track> = emptyList()
    private var homeLoading = false
    private var homeVersion = 0
    private var profile: ListeningProfile? = null
    private var profileParent = "Home"
    private var searchLoading = false
    private var linkLoading = false
    private var releaseLoading = false
    private var greetingLabel: TextView? = null
    private val waveHosts = mutableMapOf<FrameLayout, SignalWave>()
    private var dailyMixes = emptyList<DailyMix>()
    private var nextGalleryRefresh = 0L
    private var galleryReady = false
    private var galleryLoading = false
    private var galleryGeneration = 0
    private var warmSelection: Runnable? = null
    @Volatile private var warmSelectionId: String? = null
    private val galleryInterval = 600_000L
    private var delayedSelection: Pair<String, Bundle>? = null
    private var homeError = false
    private var playerBackground: FrameLayout? = null
    private var formatText: TextView? = null
    private var routeText: TextView? = null
    private var miniProgress: android.widget.ProgressBar? = null
    private var soundParent = "Player"
    private var artistName = ""
    private var artistProfile: JSONObject? = null
    private var artistLoading = false
    private val artistCache = linkedMapOf<String, JSONObject>()
    private val artistRequests = mutableMapOf<String, MutableList<(JSONObject?) -> Unit>>()
    private var lyricsTrack: Track? = null
    private var lyricsData: TrackLyrics? = null
    private var lyricsLoading = false
    private var lyricsOpen = false
    private var lyricRequest = 0
    private var lyricPanel: PlayerLyrics? = null
    private var lyricArtwork: View? = null
    private var lyricToggle: TextView? = null
    private var localCopyFor: Track? = null
    private var importingLyricsFor: Track? = null
    private var momentText: TextView? = null
    private var momentWave: View? = null
    private var lastControlsTick = 0L
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private var screen = "Home"
    private var subPage = ""
    private var tab = "Playlists"
    private var detail: Detail? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var launch: WebView? = null
    private var introDone = false
    private var chrome: LinearLayout? = null
    private var mini: FrameLayout? = null
    private var scrub: SeekBar? = null
    private var clock: TextView? = null
    private var endClock: TextView? = null
    private var playingIcons = mutableListOf<Pair<FrameLayout, Glyph>>()
    private var progressDrag = false
    private var query = ""
    private var searchResult: LinearLayout? = null
    private var pendingSearch: Runnable? = null
    private var searchVersion = 0
    private var searchType = "Songs"
    private var queryStatus = ""
    private var remote = emptyList<Track>()
    private var lastPlaybackSignature = ""
    private var toastSignature = ""
    private var playbackToast: Toast? = null
    private var returningFromPlayer = "Home"
    private var compact = false

    private data class Detail(
        val title: String, val art: String, val tracks: List<Track>, val playlist: Boolean = false,
        val complete: Boolean = true
    )

    private val playbackUpdate = Runnable { onPlaybackChange() }
    private val observer: () -> Unit = {
        handler.removeCallbacks(playbackUpdate)
        handler.post(playbackUpdate)
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { updateControls() }
        override fun onPlaybackStateChanged(playbackState: Int) { updateControls() }
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            updateControls()
            highlightLyrics()
        }
    }

    private val cloud by lazy { FerrousCloud.get(this) }
    private val cloudObserved: () -> Unit = cloudObserved@{
        if (!introDone || isDestroyed) return@cloudObserved
        if (screen == "Home" || screen == "Settings" && subPage in listOf("Ferrous Cloud", "Announcements")) render(true)
        if (cloud.bootstrapComplete) showStartupNotices()
    }
    private var startupNoticesShown = false
    private var analyticsChoiceShown = false
    private fun offerAnalyticsChoice() {
        if (analyticsChoiceShown || isDestroyed || isFinishing || cloud.preferences.has("analytics")) return
        analyticsChoiceShown = true
        val selected = CheckBox(this).apply {
            text = "Share listening analytics with Ferrous Cloud"
            isChecked = true
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this).setTitle("Help improve Ferrous")
            .setMessage("If enabled, Ferrous sends public-catalog listening activity and active status to its server. This is optional. Your private listening and local files are excluded. Live song sharing stays off. You can change this anytime in Ferrous Cloud settings.")
            .setView(selected)
            .setPositiveButton("Continue") { _, _ ->
                cloud.privacy(selected.isChecked, false, cloud.preferences.optBoolean("announcements", true)) { result ->
                    if (!isDestroyed && result.isFailure) showMessage("Could not save analytics preference. You can retry in Settings.")
                }
            }
            .setNegativeButton("Not now") { _, _ -> cloud.privacy(false, false, cloud.preferences.optBoolean("announcements", true)) {} }
            .setCancelable(false).show()
    }

    private val ticker = object : Runnable {
        override fun run() {
            highlightLyrics()
            val now = SystemClock.uptimeMillis()
            if (now - lastControlsTick >= 500) {
                lastControlsTick = now
                updateControls()
                val media = controller
                cloud.poll(PlaybackView.track, when {
                    media?.isPlaying == true -> "playing"
                    media?.mediaItemCount ?: 0 > 0 -> "paused"
                    else -> "idle"
                }, foreground = true)
            }
            greetingLabel?.let { if (it.text.toString() != greeting()) it.text = greeting() }
            if (introDone && screen in listOf("Home", "Discover") &&
                SystemClock.elapsedRealtime() >= nextGalleryRefresh) refreshGallery()
            handler.postDelayed(this, if (screen == "Player" && lyricsOpen) (if (saving) 250 else 125) else if (saving) 1000 else 500)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        localCopyFor = state?.getString("localCopyFor")?.let { Track.fromJson(JSONObject(it)) }
        preferences = Preferences(this)
        repository = LocalMusicRepository(this)
        setDesign()
        refreshDisplay()
        prepareLaunch(saving || intent.hasExtra("widgetPage") || state != null || preferences.enabled("reduced"))
    }

    override fun onNewIntent(value: Intent) {
        super.onNewIntent(value)
        setIntent(value)
        if (introDone && preferences.enabled("profile_done")) widgetPage(value)
    }

    private fun widgetPage(value: Intent): Boolean {
        val destination = value.getStringExtra("widgetPage") ?: return false
        value.removeExtra("widgetPage")
        if (destination !in listOf("Home", "Discover", "Search", "Library", "Player", "Queue", "Downloads")) return false
        val page = when {
            destination == "Downloads" -> { tab = "Downloads"; "Library" }
            destination == "Library" -> { tab = "Playlists"; "Library" }
            destination in listOf("Player", "Queue") && PlaybackView.track == null && PlaybackView.pending == null -> "Home"
            else -> destination
        }
        if (page == screen) render() else navigate(page)
        return true
    }

    private fun prepareLaunch(skip: Boolean) {
        val now = SystemClock.uptimeMillis()
        val introLength = if (skip) 0L else 3600L
        if (!skip) {
            launch = WebView(this).apply {
                setBackgroundColor(Color.BLACK)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                loadUrl("file:///android_asset/launch.html")
                setContentView(this)
            }
        }
        var feedReady = false
        var finished = false
        fun enterWhenReady(force: Boolean = false) {
            if (finished || isDestroyed) return
            if (!force && (!feedReady || !cloud.bootstrapComplete)) return
            finished = true
            handler.postAtTime({
                if (!isDestroyed) {
                    introDone = true
                    if (!preferences.enabled("profile_done")) openProfile() else if (!widgetPage(intent)) render()
                    launch?.destroy()
                    launch = null
                    offerAnalyticsChoice()
                    showStartupNotices()
                }
            }, (now + introLength).coerceAtLeast(SystemClock.uptimeMillis()))
        }
        loadFeed(after = { feedReady = true; enterWhenReady() })
        cloud.bootstrap(force = true) { enterWhenReady() }
        if (preferences.enabled("profile_done")) refreshOnlineHome()
        handler.postAtTime({ enterWhenReady(true) }, now + introLength + 1200L)
    }

    // A native, scrollable launch notice is shown before normal interaction. No account is required.
    private fun showStartupNotices() {
        if (startupNoticesShown || isDestroyed || isFinishing || !introDone || !cloud.foregroundVisible) return
        val hasNotice = (0 until cloud.campaignFeed.length()).any { i ->
            cloud.campaignFeed.optJSONObject(i)?.let { CloudContract.campaignPlacement(it, "startup") } == true
        } || cloud.updateAvailable || cloud.updateRequired ||
            cloud.config.optString("maintenance_message").isNotBlank()
        if (!hasNotice) return
        startupNoticesShown = true
        val content = design.column().apply { design.pad(this, 18, 8) }
        cloudNotice(content, "startup")
        val scroll = ScrollView(this).apply { addView(content) }
        AlertDialog.Builder(this).setTitle("Ferrous · What's new").setView(scroll)
            .setPositiveButton("Continue") { _, _ -> }.show()
    }

    private var savedDownloads: List<Track>? = null
    private var downloadRevision = 0
    private fun readDownloads() {
        val stamp = ++downloadRevision
        val app = applicationContext
        Work.run({ Downloads.list(app) }) { result ->
            if (stamp != downloadRevision || isDestroyed) return@run
            val updated = result.getOrNull() ?: return@run
            savedDownloads = updated
            if (introDone && screen == "Library") render(true)
        }
    }
    private var lastPendingCount = -1
    private val downloadObserver: () -> Unit = {
        if (Downloads.percent <= 0 || Downloads.pending().size != lastPendingCount) readDownloads()
        lastPendingCount = Downloads.pending().size
        if (screen == "Library") render(true)
        else syncDownloadIcons()
    }
    private val downloadIcons = mutableListOf<Pair<Track, FrameLayout>>()

    override fun onStart() {
        super.onStart()
        cloud.foregroundVisible = true
        cloud.subscribe(cloudObserved)
        if (introDone) showStartupNotices()
        PlaybackView.add(observer)
        Downloads.restore(applicationContext)
        Downloads.add(downloadObserver)
        readDownloads()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture == future) {
                controller = runCatching { future.get() }.getOrNull()
                controller?.addListener(playerListener)
                val delayed = delayedSelection
                delayedSelection = null
                if (delayed != null) controller?.sendCustomCommand(SessionCommand(delayed.first, Bundle.EMPTY), delayed.second)
                onPlaybackChange()
            }
        }, Executor { handler.post(it) })
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onStop() {
        playbackToast?.cancel()
        cloud.foregroundVisible = false
        cloud.unsubscribe(cloudObserved)
        PlaybackView.remove(observer)
        Downloads.remove(downloadObserver)
        handler.removeCallbacks(ticker)
        cancelSelectionWarmup()
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let(MediaController::releaseFuture)
        controllerFuture = null
        super.onStop()
    }

    override fun onDestroy() {
        assistant?.close()
        portraitExecutor.shutdownNow()
        handler.removeCallbacksAndMessages(null)
        launch?.destroy()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setDesign()
        refreshDisplay()
        if (introDone) render()
    }

    @Deprecated("Back button fallback for Android 8–14")
    override fun onBackPressed() {
        when {
            screen == "Profile" -> {
                if (profile?.back() == true) render()
                else if (preferences.enabled("profile_done")) navigate(profileParent, keepPage = true)
                else super.onBackPressed()
            }
            screen == "Sound" -> navigate(soundParent, keepPage = true)
            screen == "Artist" -> navigate("Player", keepPage = true)
            screen == "Player" && lyricsOpen -> toggleLyrics()
            screen == "Player" -> navigate(returningFromPlayer, keepPage = true)
            screen == "Queue" -> navigate("Player", keepPage = true)
            screen == "Detail" -> navigate(detailParent)
            screen == "Settings" && subPage == "Hidden songs" -> openSetting("Personalisation")
            screen == "Settings" && subPage == "Credits" -> openSetting("About Ferrous")
            screen == "Settings" && subPage.isNotBlank() -> openSetting("")
            screen == "Trending" -> navigate(trendingParent, keepPage = true)
            screen == "Settings" -> navigate("Home")
            screen != "Home" -> navigate("Home")
            else -> super.onBackPressed()
        }
    }

    private val saving get() = preferences.enabled("battery_saver")

    private fun setDesign() {
        val mode = if (saving) "oled" else preferences.value("theme", "dark")
        val systemLight = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        design = Design(this, Palette(mode in listOf("light", "mist") || mode == "system" && systemLight,
            preferences.value("accent", "lavender"), mode),
            preferences.value("type", "instrument"), !saving && !preferences.enabled("reduced"),
            preferences.value("interface_font", "geist"),
            preferences.value("font_scale", "1.15").toFloatOrNull()?.coerceIn(.9f, 1.15f) ?: 1.15f)
        compact = resources.configuration.screenWidthDp < 370
    }

    private fun refreshDisplay() {
        val display = if (Build.VERSION.SDK_INT >= 30) this.display else {
            @Suppress("DEPRECATION") windowManager.defaultDisplay
        }
        val profile = display?.mode
        val maxRate = display?.supportedModes
            ?.filter { profile != null && it.physicalWidth == profile.physicalWidth && it.physicalHeight == profile.physicalHeight }
            ?.map { it.refreshRate }?.filter { it in 60f..120.5f }?.maxOrNull()
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = 0
            preferredRefreshRate = if (saving) 60f else if (preferences.enabled("smooth", true)) maxRate ?: 0f else 0f
        }
    }

    private fun loadFeed(after: (() -> Unit)? = null, refresh: Boolean = false) {
        val request = ++feedGeneration
        Work.run({ repository.library() }) { result ->
            if (isDestroyed) return@run
            if (request == feedGeneration) result.onSuccess { state ->
                val changed = state != library
                library = state
                if (introDone && refresh && changed && screen in listOf("Home", "Library", "Discover", "Player", "Settings")) {
                    render(true)
                }
            }
            after?.invoke()
        }
    }

    private fun refreshGallery() {
        if (galleryLoading || SystemClock.elapsedRealtime() < nextGalleryRefresh) return
        val request = ++galleryGeneration
        galleryLoading = true
        Work.run({ repository.homeRecommendations() to repository.dailyMixes() }) { result ->
            if (isDestroyed || request != galleryGeneration) return@run
            galleryLoading = false
            val now = SystemClock.elapsedRealtime()
            val before = Triple(recommendations, dailyMixes, galleryReady)
            val (snapshot, mixes) = result.getOrNull() ?: (RecommendationSnapshot(emptyList(), 0) to emptyList())
            if (snapshot.rankedAt > 0) {
                recommendations = snapshot.tracks
                ai.refine(snapshot.tracks, null) { ranked ->
                    if (!isDestroyed && request == galleryGeneration && recommendations != ranked) {
                        recommendations = ranked
                        if (introDone && screen in listOf("Home","Discover")) render(true)
                    }
                }
                dailyMixes = mixes
                val remaining = (snapshot.rankedAt + galleryInterval - System.currentTimeMillis()).coerceIn(500, galleryInterval)
                nextGalleryRefresh = now + remaining
            } else {
                nextGalleryRefresh = now + if (homeLoading) 3_000 else galleryInterval
            }
            galleryReady = snapshot.rankedAt > 0 || !homeLoading
            if (introDone && screen in listOf("Home", "Discover") &&
                before != Triple(recommendations, dailyMixes, galleryReady)) render(true)
        }
    }

    private fun refreshOnlineHome() {
        if (homeLoading) return
        homeLoading = true
        val request = ++homeVersion
        homeError = false
        val country = Locale.getDefault().country.ifBlank { "ZZ" }
        fun refreshVisibleHome() {
            if (introDone && screen in listOf("Home", "Discover")) render(true)
        }
        if (online.isEmpty()) {
            Work.run({ repository.home(country, cached = true) }) { result ->
                if (!isDestroyed && request == homeVersion && online.isEmpty() && !result.getOrNull().isNullOrEmpty()) {
                    online = result.getOrThrow()
                    refreshVisibleHome()
                }
            }
        }
        Work.run({ repository.home(country) }) { result ->
            if (isDestroyed || request != homeVersion) return@run
            homeLoading = false
            homeError = result.isFailure
            result.getOrNull()?.takeIf { it.isNotEmpty() }?.let { online = it }
            refreshVisibleHome()
            if (!galleryReady) {
                nextGalleryRefresh = 0L
                refreshGallery()
            }
            commandIfReady("refresh")
        }
    }

    private fun navigate(page: String, keepPage: Boolean = false) {
        if (screen == page && page in browsePages) return
        if (screen in browsePages) browsePositions[screen] = contentScroll?.scrollY ?: 0
        if (screen != page) cancelSelectionWarmup()
        if (screen == "Search" && page != "Search") {
            pendingSearch?.let(handler::removeCallbacks)
            searchVersion++
            searchLoading = false
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(window.decorView.windowToken, 0)
        }
        if (page == "Player" && screen !in listOf("Player", "Queue", "Artist", "Sound")) returningFromPlayer = screen
        if (!keepPage && page == "Settings") subPage = ""
        screen = page
        render()
        if (page in listOf("Home", "Library", "Discover")) loadFeed(refresh = true)
        if (page in listOf("Home", "Discover")) refreshGallery()
        if (page in listOf("Home", "Discover") && online.isEmpty() && !homeError) refreshOnlineHome()
    }

    private fun onPlaybackChange() {
        val active = PlaybackView.track ?: PlaybackView.pending
        val signature = listOf(active?.id, PlaybackView.pending?.id, PlaybackView.error,
            if (screen == "Queue") PlaybackView.queue.joinToString { it.id } else null,
            if (screen == "Queue") PlaybackView.suggestion?.id else null, PlaybackView.mode,
            if (screen == "Sound") PlaybackView.bands else null,
            if (screen == "Sound") PlaybackView.sleepDeadline else null).joinToString("|")
        if (!introDone) return
        if (signature == lastPlaybackSignature) { updateControls(); return }
        lastPlaybackSignature = signature
        val error = PlaybackView.error
        if (error != toastSignature) {
            playbackToast?.cancel()
            playbackToast = error?.takeIf { screen != "Player" }?.let {
                Toast.makeText(this, it, Toast.LENGTH_SHORT).apply { show() }
            }
        }
        toastSignature = error.orEmpty()
        if (screen in listOf("Player", "Queue", "Sound")) render(true)
        else updateMini()
        if (active != null && PlaybackView.pending == null && screen == "Library") loadFeed(refresh = true)
    }

    private var detailParent = "Home"
    private fun showDetail(value: Detail) {
        if (screen != "Detail") detailParent = screen
        detail = value
        releaseLoading = false
        navigate("Detail")
    }

    private fun render(keepScroll: Boolean = false) {
        if (isDestroyed || !introDone) return
        val oldScroll = if (keepScroll) contentScroll?.scrollY ?: 0 else browsePositions[screen] ?: 0
        activeShelf = ""
        shelfIndex = 0
        playingIcons.clear()
        downloadIcons.clear()
        waveHosts.clear()
        greetingLabel = null
        scrub = null
        clock = null
        endClock = null
        progressDrag = false
        formatText = null
        routeText = null
        miniProgress = null
        playerBackground = null
        lyricPanel = null
        lyricArtwork = null
        lyricToggle = null
        momentText = null
        momentWave = null
        searchResult = null
        chrome = null
        mini = null
        contentScroll = null
        window.statusBarColor = palette.bg
        window.navigationBarColor = palette.bg
        window.decorView.systemUiVisibility = if (palette.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        if (screen == "Player" && !saving && preferences.enabled("awake")) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val wrap = FrameLayout(this).apply { setBackgroundColor(palette.bg) }
        if (screen == "Player") playerBackground = wrap
        val root = design.column()
        val maxWidth = minOf(resources.displayMetrics.widthPixels, dp(730))
        wrap.addView(root, FrameLayout.LayoutParams(maxWidth, MATCH, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        setContentView(wrap)
        if (screen !in listOf("Search", "Profile", "Library", "Discover")) root.addView(topBar(), LinearLayout.LayoutParams(MATCH, dp(59)))
        val content = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            clipToPadding = false
        }
        contentScroll = content
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val body = design.column().apply { design.pad(this, 18, 2); isFocusableInTouchMode = true }
        content.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
        body.requestFocus()
        when (screen) {
            "Profile" -> profile?.bind(body, { render() }, ::finishProfile)
            "Home" -> home(body)
            "Search" -> search(body)
            "Discover" -> discover(body)
            "Library" -> library(body)
            "Detail" -> renderDetail(body)
            "Settings" -> settings(body)
            "Trending" -> trending(body)
            "Player" -> player(body)
            "Queue" -> queue(body)
            "Sound" -> sound(body)
            "Artist" -> artist(body)
        }
        body.addView(design.gap(if(screen=="Profile")23 else 72))
        if(screen!="Profile")attachAssistant(wrap,content)
        if (screen in listOf("Home", "Search", "Discover", "Library", "Detail", "Settings", "Artist", "Sound", "Queue", "Trending")) {
            chrome = design.column()
            mini = FrameLayout(this)
            chrome?.addView(mini, LinearLayout.LayoutParams(MATCH, WRAP))
            chrome?.addView(navBar(), LinearLayout.LayoutParams(MATCH, dp(66)).apply {
                setMargins(dp(10), dp(5), dp(10), dp(7))
            })
            root.addView(chrome, LinearLayout.LayoutParams(MATCH, WRAP))
            updateMini()
        }
        if (oldScroll != 0) content.post { content.scrollTo(0, oldScroll) }
        updateControls()
    }

    private var contentScroll: ScrollView? = null
    private val browsePages = setOf("Home", "Discover", "Library")
    private val browsePositions = mutableMapOf<String, Int>()
    private val shelfPositions = android.util.LruCache<String, Int>(60)
    private var activeShelf = ""
    private var shelfIndex = 0

    private fun topBar(): LinearLayout {
        val row = design.row()
        design.pad(row, 18, 0)
        if (screen in listOf("Detail", "Settings", "Player", "Queue", "Sound", "Artist", "Trending")) {
            row.addView(design.icon(if (screen == "Player") "down" else "back", if (screen == "Player") "Minimize player" else "Go back",
                fill = if (screen == "Player") palette.panel2 else Color.TRANSPARENT) { onBackPressed() })
            val name = when (screen) {
                "Player" -> "Now playing"
                "Settings" -> "Settings"
                "Trending" -> "Ferrous Trending"
                "Queue" -> "Up next"
                "Sound" -> "Audio studio"
                "Artist" -> "Artist"
                else -> if (detail?.playlist == true) "Playlist" else "Collection"
            }
            row.addView(design.tag(name.uppercase(), palette.muted).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(0, WRAP, 1f))
            if (screen == "Player") {
                val item = PlaybackView.track ?: PlaybackView.pending
                row.addView(design.icon("more", "Track options") { if (item != null) trackOptions(item) })
            } else row.addView(View(this), LinearLayout.LayoutParams(dp(43), dp(43)))
            return row
        }
        val badge = ImageView(this).apply {
            setImageResource(R.drawable.brand)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = design.shape(palette.panel, 11)
            contentDescription = "Ferrous"
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(36), dp(36)))
        row.addView(design.gap(9))
        row.addView(design.text("Ferrous", 22, weight = true).apply { typeface = design.manrope },
            LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(design.icon("trending", "Ferrous Trending", ink = palette.accent, fill = palette.panel2) { openTrending() })
        row.addView(design.gap(6))
        row.addView(design.icon("settings", "Open settings", fill = palette.panel2) { navigate("Settings") })
        return row
    }

    private fun navBar(): LinearLayout = design.row().apply {
        background = design.shape(palette.panel, 33, (palette.ink and 0xffffff) or 0x22000000)
        design.pad(this, 6, 6)
        val labels = preferences.enabled("nav_labels", true)
        listOf("Home" to "home", "Search" to "search", "Discover" to "discover", "Library" to "library").forEach { (title, icon) ->
            val selected = screen == title || screen == "Detail" && detailParent == title
            val ink = if (selected) palette.onAccent else palette.muted
            val tabView = design.column().apply {
                gravity = Gravity.CENTER
                contentDescription = title
                isSelected = selected
                if (selected) background = design.shape(palette.accent, 27)
                val side = dp(if (labels) 21 else 24)
                addView(Glyph(this@MainActivity, icon, ink), LinearLayout.LayoutParams(side, side))
                if (labels) {
                    addView(design.gap(2))
                    addView(design.text(title, 11, ink, selected).apply {
                        gravity = Gravity.CENTER
                        isSingleLine = true
                        setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                    }, LinearLayout.LayoutParams(MATCH, dp(17)))
                }
                design.tap(this, 27) { navigate(title) }
            }
            addView(tabView, LinearLayout.LayoutParams(0, MATCH, 1f))
        }
    }

    private fun heading(parent: LinearLayout, title: String, description: String = "") {
        parent.addView(design.gap(12))
        val label = design.text(title, 52, headline = true)
        if (screen == "Library" || screen == "Discover") {
            val row = design.row()
            row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(design.icon("trending", "Ferrous Trending", ink = palette.accent, fill = palette.panel2) { openTrending() })
        row.addView(design.gap(6))
        row.addView(design.icon("settings", "Open settings", fill = palette.panel2) { navigate("Settings") })
            parent.addView(row)
        } else parent.addView(label)
        if (description.isNotBlank()) {
            parent.addView(design.gap(4))
            parent.addView(design.text(description, 14, palette.muted))
        }
        parent.addView(design.gap(19))
    }

    private fun suggestions(): List<Track> {
        val hiddenIds = library.hidden.mapTo(hashSetOf(), Track::id)
        val hiddenKeys = library.hidden.mapTo(hashSetOf(), ::songKey)
        val hiddenVideos = library.hidden.map(::videoKey).filter(String::isNotEmpty).toSet()
        val catalog = online.ifEmpty { repository.catalogFallback }
        return (recommendations.filter { it.provider in listOf("youtube", "spotify") } + catalog)
            .filterNot { it.id in hiddenIds || songKey(it) in hiddenKeys || videoKey(it) in hiddenVideos }
            .distinctBy(::songKey)
    }

    private val spaces = Regex("[^\\p{L}\\p{N}]+")
    private fun normalizeKey(value: String) = value.lowercase(Locale.ROOT).replace(spaces, " ").trim()
    private fun songKey(track: Track) = normalizeKey(track.title) + "|" + normalizeKey(track.artist.substringBefore(","))
    private fun videoKey(track: Track) = track.youtubeId.ifBlank { if (track.provider == "youtube") track.ref else "" }

    private fun greeting(): String {
        val time = java.time.LocalTime.now().hour
        val message = when (time) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
        val name = preferences.value("listener_name", "").trim()
        return if (name.isEmpty()) message else "$message, $name"
    }

    private var assistant: AssistantPanel? = null
    private val assistantHistory = mutableListOf<String>()
    private var assistantTracks = emptyList<Track>()
    private fun attachAssistant(wrap: FrameLayout, content: ScrollView) {
        val fab = ImageView(this).apply {
            contentDescription = "Ferrous Assistant"
            background = design.shape(palette.accent, 24)
            setImageResource(R.drawable.brand)
            clipToOutline = true
            elevation = dp(5).toFloat()
            design.tap(this, 24) { openAssistant() }
        }
        wrap.addView(fab, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END or Gravity.TOP).apply { marginEnd = dp(15) })
        content.addOnLayoutChangeListener { _,_,_,_,bottom,_,_,_,_ -> fab.translationY = (bottom - dp(60)).coerceAtLeast(0).toFloat() }
        if (design.motion && assistantHistory.isEmpty()) {
            fab.alpha = 0f
            fab.animate().alpha(1f).setDuration(150).start()
        }
    }

    private fun openAssistant() {
        val locked = preferences.enabled("private_session")
        if (locked) { assistantHistory.clear(); assistantTracks = emptyList() }
        assistant?.close()
        assistant = AssistantPanel(this,design,greeting(),locked,assistantHistory,::assistantSnapshot,
            ::assistantPerform,::assistantLookup,::assistantStore,{ assistantTracks=it }) { action,t ->
            if(action=="play") play(t,PlayMode.SEARCH) else trackOptions(t)
        }.also { it.show() }
    }

    private fun assistantSnapshot(): JSONObject {
        if(preferences.enabled("private_session")) return JSONObject()
        fun titles(list:List<Track>) = list.filter { it.provider in listOf("youtube","spotify") }
            .take(6).joinToString(" | ") { "${it.title} – ${it.artist}" }.take(300)
        val info=JSONObject().put("privateListening",false)
            .put("screen",when(screen) { "Settings"->"Settings $subPage"; "Library"->"Library $tab"; else->screen })
            .put("state",when { PlaybackView.pending!=null->"loading";PlaybackView.error!=null->"playback error";controller?.isPlaying==true->"playing";else->"idle or paused" })
            .put("track",titles(listOfNotNull(PlaybackView.track)))
            .put("liked",titles(library.liked)).put("recent",titles(library.recent))
            .put("results",titles(assistantTracks)).put("next",titles(PlaybackView.queue))
            .put("artists",preferences.names("taste_artists").joinToString())
            .put("profile",preferences.names("taste_genres").joinToString())
            .put("counts","Liked ${library.liked.size}, recent ${library.recent.size}, queued ${PlaybackView.queue.size}, downloads ${savedDownloads?.size ?: "unknown"}")
            .put("playlists",localPlaylists().keys.take(12).joinToString())
        val defaults=mapOf("theme" to "dark","accent" to "lavender","speed" to "1.0","exploration" to "0.3","font_scale" to "1.15","lyrics_size" to "22","wave_prefetch" to "auto","eq_preset" to "Flat")
        val enabled=setOf("autoplay","personalized","lyrics_follow","player_artists","mini_art","player_moment","nav_labels","art_colours","mini_progress","smooth")
        val states=AssistantAction.toggles.map { "$it=${preferences.enabled(it,it in enabled)}" } +
            defaults.map { (key,v)->"$key=${preferences.value(key,v)}" }
        return info.put("settings",states.joinToString())
    }

    private fun assistantLookup(plan:List<AssistantAction>, done:(List<Track>,String)->Unit) {
        fun arg(kind:String)=plan.firstOrNull { it.kind==kind }?.value.orEmpty()
        val source=arg("list").ifBlank { "last" }
        val terms=arg("find").split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val filters=arg("filter").split('|').map { normalizeKey(it) }.filter { it.isNotEmpty() }
        val count=arg("take").toIntOrNull() ?: if(terms.isEmpty()) 500 else 20
        val existing=if(source.startsWith("playlist:"))localPlaylists().entries.firstOrNull { it.key.equals(source.substringAfter(':'),true) }?.value.orEmpty() else when(source) {
            "liked" -> library.liked
            "recent" -> library.recent
            "local" -> library.local
            "queue" -> PlaybackView.queue.toList()
            "current" -> listOfNotNull(PlaybackView.track)
            "picks" -> suggestions()
            else -> assistantTracks
        }
        val cached=(library.local+library.liked+library.recent+savedDownloads.orEmpty()+online).distinctBy(Track::id)
        val app=applicationContext
        Work.run({
            var failed=false
            val matches=when {
                terms.isNotEmpty() -> {
                    val sets=terms.map { term ->
                        val local=cached.filter { normalizeKey("${it.title} ${it.artist} ${it.album}").contains(normalizeKey(term)) }
                        val found=runCatching { repository.search(term) }.getOrElse { failed=true; emptyList() }
                        (local+found).distinctBy(::songKey)
                    }
                    (0 until (sets.maxOfOrNull { it.size } ?: 0)).flatMap { i -> sets.mapNotNull { it.getOrNull(i) } }
                }
                source=="downloads" -> Downloads.list(app)
                source=="top" || source=="revisit" -> Track.list(repository.recap().optJSONArray(source))
                else -> existing
            }
            val filtered=matches.distinctBy(Track::id).filter { t ->
                filters.isEmpty() || filters.any { name -> (" "+normalizeKey(t.artist)+" ").contains(" $name ") }
            }
            val sorted=when(arg("sort")){
                "artist" -> filtered.sortedBy { it.artist.lowercase() }
                "title" -> filtered.sortedBy { it.title.lowercase() }
                "album" -> filtered.sortedBy { it.album.lowercase() }
                "reverse" -> filtered.reversed()
                else -> filtered
            }
            sorted.take(count) to failed
        }) { result ->
            if(isDestroyed)return@run
            val (tracks,failed)=result.getOrNull() ?: (emptyList<Track>() to true)
            val label=when {
                failed && tracks.isEmpty() -> "Couldn’t load songs. Check your connection and retry."
                tracks.isEmpty() -> "No matching tracks. Try the song title, film or another artist spelling."
                else -> "${tracks.size} tracks selected · Uncheck any to skip" + if(failed)" · Some searches failed" else ""
            }
            done(tracks,label)
        }
    }

    private fun assistantStore(name:String,tracks:List<Track>){
        if(name.isBlank()) { playList(tracks);return }
        inputDialog("Save ${tracks.size} tracks", "Playlist name", name) { title ->
            val current=localPlaylists().keys.firstOrNull { it.equals(title,true) }
            fun save(){
                val lists=localPlaylists()
                val key=current ?: title
                val before=lists[key].orEmpty()
                val merged=(before+tracks).distinctBy(Track::id)
                lists[key]=merged
                savePlaylists(lists)
                showMessage("Added ${merged.size-before.size} tracks to $key")
                showDetail(Detail(key,merged.firstOrNull()?.art.orEmpty(),merged,true))
            }
            if(current!=null)confirm("Add to $current?", "Existing songs stay in order. Duplicate tracks are skipped.") { save() }
            else save()
        }
    }

    private fun assistantPerform(a:AssistantAction) {
        val track=PlaybackView.track
        val value=a.value
        when(a.kind){
            "open" -> when(value){
                "Home","Discover","Search","Player","Library","Queue","Settings" -> navigate(value)
                "Trending" -> openTrending()
                "Downloads","Liked","Recent","Playlists","On device" -> {
                    tab=value
                    if(screen=="Library")render() else navigate("Library")
                    if(tab=="Downloads")readDownloads()
                }
                "Audio studio" -> openSound(if(screen=="Player") "Player" else "Settings")
                "Listening profile" -> openProfile()
                "Your listening" -> listeningRecap()
                "Import audio files" -> chooseFiles()
                "Backup and restore" -> actionDialog("Library only · No audio or API keys",listOf("Create encrypted backup","Restore and merge")) { backupPicker(it==0) }
                "Streaming diagnostics" -> { navigate("Settings");showMessage("Open Streaming diagnostics") }
                "Lyrics" -> if(track==null)showMessage("Play a song first.") else {navigate("Player");if(!lyricsOpen)toggleLyrics()}
                else -> {subPage=value;navigate("Settings",true)}
            }
            "do" -> when(value){
                "pause" -> controller?.pause()
                "resume" -> if((controller?.mediaItemCount ?: 0)>0)controller?.play() else showMessage("Choose a song first.")
                "previous","next" -> command(value)
                "output" -> showOutput()
                "new playlist" -> newPlaylist()
                "play liked","play downloads","play picks" -> {
                    val songs=when(value){"play liked"->library.liked;"play downloads"->savedDownloads.orEmpty();else->suggestions()}
                    if(songs.isEmpty())showMessage("No songs available.") else playList(songs)
                }
                else -> if(track==null)showMessage("Play a song first.") else when(value){
                    "retry" -> command("reload",track)
                    "like" -> vote(track,1)
                    "unlike" -> if(library.liked.any { it.id==track.id })vote(track,0) else showMessage("Song isn't liked.")
                    "hide" -> vote(track,-1)
                    "download" -> saveDownloads(listOf(track))
                    "options" -> trackOptions(track)
                    "artist" -> pickArtist(track)
                    "add to playlist" -> addToPlaylist(track)
                }
            }
            "taste" -> {
                val artists=preferences.names("taste_artists").toList()
                if(artists.any { it.equals(value,true) })showMessage("Already a favourite artist.")
                else if(artists.size>=8)openProfile()
                else finishProfile(preferences.value("listener_name",""),preferences.names("taste_genres").toList(),artists+value)
            }
            "set" -> {
                val key=a.key
                val v=a.choice
                when(key){
                    "timer" -> command("sleep",minutes=v.toInt())
                    "shift" -> {
                        if(track==null)return showMessage("Play a song first.")
                        val k="shift:${track.id}"
                        val old=preferences.value(k,"0").toLongOrNull() ?: 0L
                        preferences.set(k,if(v=="0")"0" else (old+v.toLong()).coerceIn(-10000L,10000L).toString())
                        highlightLyrics()
                    }
                    in AssistantAction.toggles -> preferences.set(key,v=="on")
                    else -> preferences.set(key,v)
                }
                if(key=="eq_preset")preferences.set("eq",true)
                if(key in listOf("speed","eq","eq_preset"))commandIfReady("audio-settings")
                if(key in listOf("wave_prefetch","shuffle","autoplay","exploration"))commandIfReady("refresh")
                if(key in listOf("battery_saver","theme","accent","font_scale","type","interface_font","reduced"))setDesign()
                if(key in listOf("battery_saver","smooth"))refreshDisplay()
                if(key=="battery_saver")cancelSelectionWarmup()
                if(key=="private_session"){assistantHistory.clear();assistantTracks=emptyList()}
                if(key in listOf("private_session","personalized","battery_saver","exploration")){aiChanged();loadFeed(refresh=true)}
                render(true)
                if(key!="timer")showMessage(a.label)
            }
        }
    }

    private fun openProfile() {
        profileParent = if (screen == "Settings") "Settings" else "Home"
        profile = ListeningProfile(this, { design }, { query, completed ->
            Work.run({ repository.artistChoices(query) }, completed)
        }, preferences.value("listener_name", ""), preferences.names("taste_genres"), preferences.names("taste_artists"))
        navigate("Profile")
    }

    private fun finishProfile(name: String, genres: List<String>, artists: List<String>) {
        preferences.setProfile(name, genres, artists)
        profile = null
        ++homeVersion
        homeLoading = false
        online = emptyList()
        recommendations = emptyList()
        dailyMixes = emptyList()
        ++galleryGeneration
        galleryReady = false
        galleryLoading = false
        nextGalleryRefresh = 0L
        navigate("Home")
        refreshOnlineHome()
        commandIfReady("refresh")
    }

    private var trendingParent = "Home"
    private var trendingWindow = "day"
    private val trendingCharts = mutableMapOf<String, TrendingChart>()
    private val trendingFetched = mutableMapOf<String, Long>()
    private val trendingLoading = mutableSetOf<String>()
    private val trendingErrors = mutableSetOf<String>()

    private fun openTrending() {
        if (screen != "Trending") trendingParent = screen
        navigate("Trending")
        refreshTrending()
    }

    private fun refreshTrending(force: Boolean = false) {
        val window = trendingWindow
        val now = android.os.SystemClock.elapsedRealtime()
        if (window in trendingLoading || (!force && now - (trendingFetched[window] ?: -60_001L) < 60_000L)) return
        trendingLoading.add(window)
        trendingErrors.remove(window)
        if (screen == "Trending") render(true)
        cloud.trending(window) { result ->
            if (isDestroyed) return@trending
            trendingLoading.remove(window)
            result.onSuccess { chart ->
                trendingCharts[window] = chart
                trendingFetched[window] = android.os.SystemClock.elapsedRealtime()
            }.onFailure { trendingErrors.add(window) }
            if (screen == "Trending" && trendingWindow == window) render(true)
        }
    }

    private fun trending(body: LinearLayout) {
        body.addView(design.gap(14))
        body.addView(design.text("Ferrous Trending", 34, headline = true))
        body.addView(design.gap(6))
        body.addView(design.text("What Ferrous listeners are playing", 15, palette.muted))
        body.addView(design.gap(18))
        horizontal(body) { row ->
            listOf("day" to "Today", "week" to "Last 7 days", "month" to "Last 30 days").forEach { (key, label) ->
                row.addView(design.button(label, solid = trendingWindow == key) {
                    trendingWindow = key
                    render()
                    refreshTrending()
                })
                row.addView(design.gap(7))
            }
        }
        body.addView(design.gap(12))
        val chart = trendingCharts[trendingWindow]
        val loading = trendingWindow in trendingLoading
        val failed = trendingWindow in trendingErrors
        if (chart != null) body.addView(design.text("${chart.fromDate} — ${chart.throughDate} · UTC", 12, palette.muted))
        body.addView(design.text("Ranked by recorded playback starts from consenting listeners.", 12, palette.muted))
        body.addView(design.gap(8))
        body.addView(design.button(if (loading) "Refreshing…" else "Refresh charts", icon = "trending") { refreshTrending(true) })
        if (loading && chart == null) {
            body.addView(design.loading("Loading Ferrous charts…"))
            return
        }
        if (failed) body.addView(design.text(if (chart == null) "Charts unavailable. Refresh to try again." else "Could not refresh. Showing last loaded charts.", 14, palette.muted))
        if (chart == null) return
        fun chartSection(label: String, items: List<TrendingEntry>, artists: Boolean) {
            body.addView(design.gap(20))
            section(body, label)
            if (items.isEmpty()) {
                body.addView(design.text("No recorded plays for this period yet.", 14, palette.muted))
                return
            }
            val panel = design.column().apply {
                background = design.shape(palette.panel, 18, palette.line)
                design.pad(this, 12, 6)
            }
            items.forEachIndexed { index, entry ->
                val row = design.row().apply { design.pad(this, 2, 12) }
                row.addView(design.text(String.format(Locale.ROOT, "%02d", index + 1), 18,
                    if (index < 3) palette.accent else palette.muted, weight = true), LinearLayout.LayoutParams(dp(42), WRAP))
                val labels = design.column()
                labels.addView(design.text(entry.title, 16, weight = true))
                val count = "${entry.starts} ${if (entry.starts == 1L) "play" else "plays"}"
                labels.addView(design.text(if (artists || entry.artist.isBlank()) count else "${entry.artist} · $count", 12, palette.muted))
                row.addView(labels, LinearLayout.LayoutParams(0, WRAP, 1f))
                row.addView(Glyph(this@MainActivity, "search", palette.muted), LinearLayout.LayoutParams(dp(20), dp(20)))
                design.tap(row, 12) {
                    openSearch(if (artists) entry.title else "${entry.title} ${entry.artist}".trim())
                }
                panel.addView(row)
            }
            body.addView(panel)
        }
        chartSection("Top 10 songs", chart.tracks, false)
        chartSection("Top 10 artists", chart.artists, true)
    }

    private fun home(body: LinearLayout) {
        body.addView(design.gap(9))
        greetingLabel = design.text(greeting(), if (compact) 29 else 32, weight = true).apply {
            typeface = design.manrope
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }.also { body.addView(it) }
        cloudNotice(body)
        option(body, "Today’s Wrapped", "Open recap · Today, last week or last month") { wrapped() }
        if (!preferences.enabled("private_session") && PlaybackView.track == null && PlaybackView.pending == null) SessionStore.read(this)?.let { snap ->
            option(body,"Continue listening",snap.track.title + " · " + (snap.position / 60000) + "m " + (snap.position / 1000 % 60) + "s","play") { command("resume-session") }
        }
        val picks = suggestions()
        val width = ((minOf(resources.configuration.screenWidthDp, 730) - 60) / 3).coerceIn(72, 158)
        if (!galleryReady && galleryLoading || !galleryReady && homeLoading) {
            body.addView(design.loading("Building your personalised gallery…"))
            body.addView(GallerySkeleton(this, palette, design.motion), LinearLayout.LayoutParams(MATCH, dp(164)))
            if (online.isEmpty()) return
        }
        if (homeError) {
            body.addView(design.gap(7))
            val row = design.row()
            row.addView(design.text(if (picks.isEmpty()) "The music catalog couldn’t load." else "Showing saved songs",
                13, palette.muted), LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(design.button("Refresh") { refreshOnlineHome(); render(true) })
            body.addView(row)
        }
        if (dailyMixes.isNotEmpty()) {
            section(body, "Daily mixes")
            horizontal(body) { row ->
                dailyMixes.forEach { mix ->
                    val cover = mix.tracks.firstOrNull()?.art.orEmpty()
                    card(row, mix.title, mix.subtitle, cover, 142) { openMix(mix) }
                }
            }
        }
        val recents = library.recent.filterNot { it.provider == "demo" }.take(12)
        if (recents.isNotEmpty()) {
            section(body, "Recently played")
            shelf(body, recents, width)
        }
        val picked = picks.take(16)
        if (PlaybackView.track == null && PlaybackView.pending == null) scheduleSelectionWarmup(picked.firstOrNull())
        if (picked.isNotEmpty()) {
            section(body, "Made for you", "Discover") { navigate("Discover") }
            shelf(body, picked, width)
        }
        val albums = (picks + library.local).filter { it.album.isNotBlank() }
        if (albums.isNotEmpty()) {
            section(body, "Albums")
            albumShelf(body, albums)
        }
        val editorial = (preferences.names("taste_genres") + listOf("Artist picks", "Hindi film favourites",
            "Soundtrack favourites", "Indie & acoustic", "After hours", "High energy")).distinct()
        val used = picked.mapTo(hashSetOf(), Track::id)
        for (sectionName in editorial) {
            val tracks = picks.filter { sectionName in it.tags && it.id !in used }.take(16)
            if (tracks.size >= 3) {
                used.addAll(tracks.map(Track::id))
                section(body, sectionName, "See all") {
                    showDetail(Detail(sectionName, tracks.first().art, tracks))
                }
                shelf(body, tracks, width)
            }
        }
        val fresh = picks.filter { it.id !in used }.take(18)
        if (fresh.size >= 3) {
            section(body, "More to explore")
            shelf(body, fresh, width)
        }
        val liked = library.liked.filterNot { it.provider == "demo" }
        if (liked.isNotEmpty()) {
            section(body, "From your likes")
            liked.take(3).forEach { trackRow(body, it) }
        }
    }

    private fun openMix(mix: DailyMix) {
        showDetail(Detail(mix.title, mix.tracks.firstOrNull()?.art.orEmpty(), mix.tracks))
    }

    private fun section(body: LinearLayout, title: String, actionLabel: String = "", action: (() -> Unit)? = null) {
        activeShelf = title
        body.addView(design.gap(24))
        val row = design.row()
        row.addView(design.text(title, 32, headline = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        if (action != null) {
            val actionText = design.text(actionLabel, 12, palette.accent, true)
            design.pad(actionText, 8, 8)
            design.tap(actionText, 10, action)
            row.addView(actionText)
        }
        body.addView(row)
        body.addView(design.gap(12))
    }

    private fun horizontal(body: LinearLayout, fill: (LinearLayout) -> Unit) {
        val holder = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val row = design.row().apply { gravity = Gravity.TOP }
        holder.addView(row, FrameLayout.LayoutParams(WRAP, WRAP))
        fill(row)
        body.addView(holder, LinearLayout.LayoutParams(MATCH, WRAP))
        if (screen in browsePages) {
            val key = "$screen|${activeShelf.ifBlank { "row-${shelfIndex++}" }}"
            val position = shelfPositions.get(key) ?: 0
            holder.setOnScrollChangeListener { _, x, _, _, _ -> shelfPositions.put(key, x) }
            if (position > 0) holder.post { if (holder.isAttachedToWindow) holder.scrollTo(position, 0) }
        }
        activeShelf = ""
    }

    private fun card(parent: LinearLayout, title: String, subtitle: String, art: String, width: Int,
                     track: Track? = null, action: () -> Unit) {
        val item = design.column()
        val cardSize = when (preferences.value("shelf_size", "standard")) {
            "compact" -> (width * .84f).toInt()
            "large" -> (width * 1.19f).toInt()
            else -> width
        }
        item.layoutParams = LinearLayout.LayoutParams(dp(cardSize), WRAP).apply { marginEnd = dp(12) }
        if (track == null) item.addView(design.art(art), LinearLayout.LayoutParams(MATCH, dp(cardSize)))
        else item.addView(FrameLayout(this).apply {
            addView(design.art(art), FrameLayout.LayoutParams(MATCH, MATCH))
            addView(downloadIcon(track, small = true), FrameLayout.LayoutParams(dp(35), dp(35),
                Gravity.TOP or Gravity.END).apply { marginEnd = dp(4); topMargin = dp(4) })
        }, LinearLayout.LayoutParams(MATCH, dp(cardSize)))
        item.addView(design.gap(8))
        item.addView(singleLine(title, 14, true))
        item.addView(design.gap(4))
        item.addView(singleLine(subtitle, 12, false, palette.muted))
        design.tap(item, 12, action)
        parent.addView(item)
    }

    private fun shelf(parent: LinearLayout, list: List<Track>, width: Int) {
        horizontal(parent) { row -> list.forEach { t -> card(row, t.title, t.artist, t.art, width, t) { play(t) } } }
    }

    private fun albumShelf(body: LinearLayout, list: List<Track>) {
        val albums = list.distinctBy(Track::id).groupBy { it.album }.entries.take(12)
        horizontal(body) { row ->
            albums.forEach { (name, tracks) ->
                card(row, name, tracks.first().artist, tracks.first().art, 130) { openAlbum(name, tracks) }
            }
        }
    }

    private fun openAlbum(name: String, tracks: List<Track>) {
        val first = tracks.first()
        val catalogAlbum = first.provider in listOf("spotify", "youtube")
        showDetail(Detail(name, first.art, tracks, complete = !catalogAlbum))
        if (catalogAlbum && first.albumId.isNotBlank()) resolveRelease(detail) { repository.album(first) }
    }

    private fun resolveRelease(initial: Detail?, load: () -> JSONObject) {
        releaseLoading = true
        if (screen == "Detail") render(true)
        Work.run(load) { result ->
            if (isDestroyed || screen != "Detail" || detail !== initial) return@run
            releaseLoading = false
            result.onSuccess { release ->
                val tracks = Track.list(release.optJSONArray("tracks"))
                if (tracks.isNotEmpty()) {
                    detail = Detail(release.getString("title"), release.optString("art"), tracks)
                }
            }.onFailure { if (initial?.tracks.isNullOrEmpty()) showMessage("This album couldn’t be loaded.") }
            render(true)
        }
    }

    private fun singleLine(title: String, size: Int, bold: Boolean = false, ink: Int = palette.ink) =
        design.text(title, size, ink, bold).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    private fun downloadIcon(track: Track, small: Boolean = false): FrameLayout {
        return design.icon("download", "Download ${track.title}", size = if (small) 35 else 42,
            fill = if (small) palette.panel2 else Color.TRANSPARENT) {
            when {
                Downloads.isPending(track) -> showMessage("Saving ${track.title}…")
                Downloads.savedFile(this, track) != null -> confirm("Remove offline copy?", track.title) {
                    Downloads.forget(this, track)
                }
                else -> saveDownloads(listOf(track))
            }
        }.also {
            downloadIcons.add(track to it)
            styleDownloadIcon(track, it)
        }
    }

    private fun styleDownloadIcon(track: Track, view: FrameLayout) {
        val pending = Downloads.isPending(track)
        val saved = Downloads.savedFile(this, track) != null
        (view.getChildAt(0) as Glyph).apply {
            name = if (saved) "saved" else "download"
            ink = if (saved || pending) palette.accent else palette.ink
            alpha = if (pending) .55f else 1f
            invalidate()
        }
        view.contentDescription = when {
            saved -> "Manage offline copy of ${track.title}"
            pending -> "Saving ${track.title}"
            else -> "Download ${track.title}"
        }
    }

    private fun syncDownloadIcons() {
        downloadIcons.removeAll { !it.second.isAttachedToWindow }
        downloadIcons.forEach { (track, icon) -> styleDownloadIcon(track, icon) }
    }

    private fun downloadLink(track: Track) = repository.attachedAudio(track)

    private fun saveDownloads(tracks: List<Track>) {
        if (!cloud.config.optBoolean("downloads_enabled", true)) {
            showMessage("New downloads are temporarily unavailable.")
            return
        }
        val batch = Downloads.enqueue(this, tracks, ::downloadLink)
        val message = buildList {
            if (batch.queued > 0) add("${batch.queued} queued in Library downloads")
            if (batch.alreadySaved > 0) add("${batch.alreadySaved} saved or queued")
            if (batch.unavailable > 0) {
                add(if (tracks.size == 1) "Missing a supported audio source for this track."
                    else "${batch.unavailable} tracks have no supported audio source")
            }
        }.joinToString(" · ")
        showMessage(message.ifBlank { "There are no tracks to save." })
    }

    private fun downloads(body: LinearLayout) {
        body.addView(design.button("Save audio files", icon = "plus") { chooseFiles(offline = true) },
            LinearLayout.LayoutParams(WRAP, WRAP))
        body.addView(design.gap(12))
        settingToggle(body,"Wi-Fi only","Only start network downloads over Wi-Fi.","download_wifi",false)
        val pending = Downloads.pending()
        if (pending.isNotEmpty()) {
            val progress = if (Downloads.percent >= 0) " · ${Downloads.percent}%" else ""
            body.addView(design.text("${pending.first().title}$progress · ${pending.size} remaining",14,palette.accent))
            if (!Downloads.paused) option(body,"Pause downloads","Interrupted files restart when resumed") { Downloads.pause(applicationContext) }
            else if (!Downloads.draining()) option(body,"Resume downloads","Continue pending songs") { Downloads.resume(applicationContext) }
            option(body,"Cancel pending downloads","Keep completed songs") { Downloads.cancel(applicationContext) }
        }
        if (Downloads.retryCount()>0 && !Downloads.paused) option(body,"Retry failed songs","${Downloads.retryCount()} failed") { Downloads.retry(applicationContext) }
        Downloads.lastFailure?.let { body.addView(design.text(it, 14, palette.muted)) }
        val saved = savedDownloads ?: run { body.addView(design.loading("Reading downloads…")); return }
        if (saved.isEmpty() && pending.isEmpty()) {
            body.addView(design.text("Saved songs appear here for offline playback.", 14, palette.muted))
        } else if (saved.isNotEmpty()) {
            val actions = design.row()
            actions.addView(design.button("Play all", true, "play") { playList(saved) })
            actions.addView(design.gap(8))
            actions.addView(design.button("Shuffle", icon = "shuffle") { playList(saved.shuffled()) })
            body.addView(actions)
            body.addView(design.gap(12))
            saved.forEachIndexed { index, track -> trackRow(body, track, onPlay = { playList(saved,index) }) }
        }
    }

    private fun trackRow(body: LinearLayout, track: Track, onPlay: (() -> Unit)? = null,
                         menu: (() -> Unit)? = null, remove: (() -> Unit)? = null) {
        val outer = design.row()
        val selectable = design.row().apply {
            design.pad(this, 0, 6)
            addView(design.art(track.art, 9), LinearLayout.LayoutParams(dp(46), dp(46)))
            addView(design.gap(12))
            val labels = design.column()
            labels.addView(singleLine(track.title, 15, true))
            labels.addView(design.gap(4))
            labels.addView(singleLine(track.artist + if (track.album.isBlank()) "" else " · ${track.album}",
                12, false, palette.muted))
            addView(labels, LinearLayout.LayoutParams(0, WRAP, 1f))
            design.tap(this, 12, onPlay ?: { play(track) })
        }
        outer.addView(selectable, LinearLayout.LayoutParams(0, WRAP, 1f))
        outer.addView(downloadIcon(track))
        if (remove == null) outer.addView(design.icon("more", "Options for ${track.title}", size = 42, action =
            menu ?: { trackOptions(track) }))
        else outer.addView(design.icon("minus", "Remove ${track.title}", size = 41, action = remove))
        body.addView(outer)
    }

    private fun discover(body: LinearLayout) {
        heading(body, "Discover", "Find a mood or start with a song you love.")
        val moods = listOf("Late Night" to "ember", "Focus" to "afterglow", "Energy" to "motion", "Ambient" to "still")
        moods.chunked(2).forEach { pairs ->
            val row = design.row()
            pairs.forEachIndexed { i, (mood, art) ->
                val panel = FrameLayout(this).apply {
                    background = design.shape(palette.panel, 15)
                    clipToOutline = true
                    addView(design.art("art/$art.jpg", 15), FrameLayout.LayoutParams(MATCH, MATCH))
                    addView(View(this@MainActivity).apply {
                        background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                            intArrayOf(color("#E817100E"), color("#19221111")))
                    }, FrameLayout.LayoutParams(MATCH, MATCH))
                    addView(design.text(mood, 28, color("#FFF1DE"), headline = true).apply { design.pad(this, 11, 9) },
                        FrameLayout.LayoutParams(WRAP, WRAP, Gravity.START or Gravity.BOTTOM))
                    design.tap(this, 15) {
                        openSearch("$mood music")
                    }
                }
                row.addView(panel, LinearLayout.LayoutParams(0, dp(102), 1f))
                if (i == 0) row.addView(design.gap(12))
            }
            body.addView(row)
            body.addView(design.gap(12))
        }
        section(body, "Your next listen")
        suggestions().take(9).forEach { trackRow(body, it) }
        section(body, "Explore online")
        horizontal(body) { row ->
            listOf("Hindi film songs", "Indie India", "Jazz piano", "Electronic").forEach { seed ->
                row.addView(design.button(seed) { openSearch(seed) })
                row.addView(design.gap(8))
            }
        }
    }

    private fun search(body: LinearLayout) {
        body.addView(design.gap(13))
        body.addView(design.text("Search", 30, weight = true))
        body.addView(design.gap(12))
        val row = design.row().apply {
            background = design.shape(palette.panel, 14, palette.line)
            design.pad(this, 13, 0)
        }
        row.addView(Glyph(this, "search", palette.muted), LinearLayout.LayoutParams(dp(19), dp(19)))
        row.addView(design.gap(11))
        val field = edit("Songs, artists, albums", query).apply {
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
                submitQuery()
                true
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s?.toString().orEmpty()
                    pendingSearch?.let(handler::removeCallbacks)
                    searchVersion++
                    remote = emptyList()
                    searchLoading = query.trim().length >= 3
                    queryStatus = ""
                    renderResults()
                    if (query.trim().length >= 3) {
                        pendingSearch = Runnable { submitQuery() }.also { handler.postDelayed(it, 490) }
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        row.addView(field, LinearLayout.LayoutParams(0, dp(47), 1f))
        body.addView(row)
        body.addView(design.gap(10))
        horizontal(body) { actions ->
            listOf("Songs", "Albums", "Artists").forEach { filter ->
                actions.addView(design.button(filter, solid = searchType == filter) {
                    searchType = filter
                    render(true)
                })
                actions.addView(design.gap(6))
            }
        }
        body.addView(design.gap(12))
        val actions = design.row()
        actions.addView(design.button("Spotify link", icon = "link") { importSpotify() })
        actions.addView(design.gap(9))
        actions.addView(design.button("Audio link", icon = "plus") { importDirect() })
        body.addView(actions)
        body.addView(design.gap(16))
        searchResult = design.column().also { body.addView(it) }
        renderResults()
    }

    private fun submitQuery() {
        pendingSearch?.let(handler::removeCallbacks)
        val value = query.trim()
        if (value.length < 2) return
        val generation = ++searchVersion
        searchLoading = true
        queryStatus = ""
        renderResults()
        Work.run({ repository.search(value) }) { result ->
            if (isDestroyed || generation != searchVersion || screen != "Search") return@run
            searchLoading = false
            remote = result.getOrDefault(emptyList())
            queryStatus = if (result.isFailure) "Online search is unavailable. Check your connection and try again."
            else if (remote.isEmpty()) "No online matches." else ""
            renderResults()
        }
    }

    private fun openSearch(seed: String) {
        query = seed
        remote = emptyList()
        searchType = "Songs"
        queryStatus = ""
        navigate("Search")
        submitQuery()
    }

    private val portraits = android.util.LruCache<String, String>(100)
    private val portraitPending = mutableMapOf<String, MutableList<java.lang.ref.WeakReference<ImageView>>>()

    private fun searchCard(body: LinearLayout, name: String, items: List<Track>, artist: Boolean, click: () -> Unit) {
        val row = design.row()
        row.background = design.shape(palette.panel, 18)
        design.pad(row, 10, 9)
        val key = name.trim().lowercase(Locale.ROOT)
        val cover = items.firstOrNull { it.art.isNotBlank() }?.art.orEmpty()
        val path = if (artist) portraits.get(key) ?: artistCache[key]?.optString("art")?.takeIf { it.isNotBlank() } ?: cover else cover
        val tile = FrameLayout(this)
        tile.background = design.shape(palette.panel2, if (artist) 30 else 10)
        tile.clipToOutline = true
        tile.addView(design.text(name.take(1).uppercase(), 21, palette.accent, true).apply { gravity = Gravity.CENTER })
        val picture = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        tile.addView(picture, FrameLayout.LayoutParams(MATCH, MATCH))
        Art.load(picture, path)
        row.addView(tile, LinearLayout.LayoutParams(dp(56), dp(56)))
        row.addView(design.gap(13))
        val info = design.column()
        info.addView(design.text(name, 15, weight = true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        info.addView(design.text(if (items.size == 1) "1 track" else "${items.size} tracks", 12, palette.muted))
        row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(Glyph(this, "chevron", palette.muted), LinearLayout.LayoutParams(dp(20), dp(20)))
        design.tap(row, 18) { click() }
        body.addView(row)
        body.addView(design.gap(8))
        if (!artist || path != cover) return
        picture.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!picture.isAttachedToWindow || !picture.getLocalVisibleRect(android.graphics.Rect())) return true
                picture.viewTreeObserver.removeOnPreDrawListener(this)
                val pending = portraitPending.getOrPut(key) { mutableListOf() }
                pending.add(java.lang.ref.WeakReference(picture))
                if (pending.size > 1 || portraitExecutor.isShutdown) return true
                portraitExecutor.execute {
                    val art = runCatching {
                        repository.artistChoices(name).firstOrNull { it.name.trim().equals(name.trim(), true) }?.art
                    }.getOrNull()
                    handler.post {
                        val targets = portraitPending.remove(key).orEmpty()
                        if (!isDestroyed && !art.isNullOrBlank()) {
                            portraits.put(key, art)
                            targets.mapNotNull { it.get() }.filter { it.isAttachedToWindow }.forEach { Art.load(it, art) }
                        }
                    }
                }
                return true
            }
        }.also { listener ->
            picture.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    v.viewTreeObserver.removeOnPreDrawListener(listener)
                    v.removeOnAttachStateChangeListener(this)
                }
            })
        })
    }

    private val portraitExecutor = java.util.concurrent.Executors.newFixedThreadPool(2)

    private fun renderResults() {
        val body = searchResult ?: return
        body.removeAllViews()
        if (linkLoading) body.addView(design.loading("Opening Spotify link…"))
        val key = query.trim()
        if (key.isBlank()) {
            section(body, "Browse songs")
            suggestions().take(5).forEach { trackRow(body, it) }
            return
        }
        val cached = (library.local + library.liked + library.recent + suggestions()).filterNot { it.provider == "demo" }
            .filter { "${it.title} ${it.artist} ${it.album}".contains(key, true) }
        val tracks = (remote + cached).distinctBy(::songKey)
        if (searchType == "Songs" && !searchLoading) scheduleSelectionWarmup(remote.firstOrNull())
        else cancelSelectionWarmup()
        when (searchType) {
            "Albums", "Artists" -> {
                val grouping = if (searchType == "Albums") tracks.groupBy { it.albumId.ifBlank { it.album.trim().lowercase(Locale.ROOT) } }
                    else tracks.groupBy { it.artist.substringBefore(",").trim().lowercase(Locale.ROOT) }
                grouping.filterKeys { it.isNotBlank() }.forEach { (_, items) ->
                    val name = if (searchType=="Albums") items.first().album else items.first().artist.substringBefore(",").trim()
                    searchCard(body, name, items, searchType == "Artists") {
                        if (searchType == "Artists") openArtist(name) else openAlbum(name, items)
                    }
                }
            }
            else -> tracks.forEach { trackRow(body, it, onPlay = { play(it, PlayMode.SEARCH) }) }
        }
        if (searchLoading) body.addView(design.loading("Searching songs…"))
        else if (queryStatus.isNotBlank()) body.addView(design.text(queryStatus, 14, palette.muted))
        else if (tracks.isEmpty()) body.addView(design.text("Enter a title or artist, then search.", 14, palette.muted))
    }

    private fun importSpotify() {
        inputDialog("Open a Spotify link", "https://open.spotify.com/…") { link ->
            linkLoading = true
            renderResults()
            Work.run({ repository.spotify(link) }) { result ->
                if (isDestroyed) return@run
                linkLoading = false
                if (screen != "Search") return@run
                renderResults()
                result.onSuccess { item ->
                    val tracks = Track.list(item.optJSONArray("tracks"))
                    showDetail(Detail(item.getString("title"), item.optString("art"), tracks))
                }.onFailure { showMessage("Spotify link unavailable. Try a public track, album, artist or playlist link.") }
            }
        }
    }

    private fun importDirect() {
        inputDialog("Add a direct audio link", "https://…/track.mp3") { value ->
            val uri = Uri.parse(value)
            if (uri.scheme != "https" || uri.host.isNullOrBlank()) {
                showMessage("Enter an HTTPS audio link.")
                return@inputDialog
            }
            val item = Track("direct:$value", uri.lastPathSegment?.substringBeforeLast(".")?.ifBlank { null }
                ?: "Audio stream", "Direct audio", "", "", "direct", value, 0)
            Work.ordered({ repository.save(listOf(item)) }) { result ->
                result.onSuccess { if (!isDestroyed) { loadFeed(); play(item) } }
                    .onFailure { showMessage("Could not save this audio link.") }
            }
        }
    }

    private fun library(body: LinearLayout) {
        heading(body, "Your library")
        option(body, "Wrapped", "Explore your listening by date") { wrapped() }
        val count = savedDownloads?.size
        val waiting = Downloads.pending().size
        val detail = when (count) {
            null -> "Checking saved songs…"
            0 -> "Save songs to listen offline"
            1 -> "1 song available offline"
            else -> "$count songs available offline"
        } + if (waiting > 0) " · $waiting saving" else ""
        val downloadRow = design.row()
        val selected = tab == "Downloads"
        downloadRow.background = design.shape(palette.panel, 18, if (selected) palette.accent else 0)
        design.pad(downloadRow, 13, 12)
        val badge = FrameLayout(this)
        badge.background = design.shape(palette.accent, 14)
        badge.addView(Glyph(this, "download", palette.onAccent), FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER))
        downloadRow.addView(badge,LinearLayout.LayoutParams(dp(46),dp(46)))
        downloadRow.addView(design.gap(13))
        val copy = design.column()
        copy.addView(design.text("Downloads", 17, weight = true))
        copy.addView(design.text(detail, 12, palette.muted))
        downloadRow.addView(copy, LinearLayout.LayoutParams(0,WRAP,1f))
        downloadRow.addView(Glyph(this, "chevron", palette.muted),LinearLayout.LayoutParams(dp(20),dp(20)))
        downloadRow.isSelected = selected
        design.tap(downloadRow,18) { tab = "Downloads"; readDownloads(); render() }
        body.addView(downloadRow)
        body.addView(design.gap(14))
        horizontal(body) { row ->
            listOf("Playlists", "Liked", "Recent", "On device").forEach { title ->
                row.addView(design.button(title, solid = tab == title) { tab = title; render(true) })
                row.addView(design.gap(7))
            }
        }
        body.addView(design.gap(19))
        if (tab == "Downloads") { downloads(body); return }
        if (tab == "Playlists") {
            if (ai.enabled) option(body,"Create AI playlist","Choose from current recommendations using a prompt") {
                inputDialog("Send a prompt to ${ai.provider.name}", "Acoustic Hindi favourites") { prompt ->
                    showMessage("Choosing songs…")
                    ai.makeMix(prompt,suggestions()) { songs, error ->
                        if (!isDestroyed) {
                            if (songs.isEmpty()) showMessage(error)
                            else {
                                val lists=localPlaylists()
                                var title=prompt.take(60)
                                var n=2
                                while (title in lists) title=prompt.take(60)+" "+n++
                                lists[title]=songs
                                savePlaylists(lists)
                                if (screen=="Library") showDetail(Detail(title,songs.first().art,songs,true))
                                else showMessage("Saved to Playlists")
                            }
                        }
                    }
                }
            }
            option(body,"Your listening","Top artists, most played and smart playlists") { listeningRecap() }
            body.addView(design.button("New playlist", icon = "plus") { newPlaylist() }, LinearLayout.LayoutParams(WRAP, WRAP))
            body.addView(design.gap(14))
            localPlaylists().forEach { (name, tracks) ->
                option(body, name, "${tracks.size} tracks", "chevron") {
                    showDetail(Detail(name, tracks.firstOrNull()?.art.orEmpty(), tracks, true))
                }
            }
            if (localPlaylists().isEmpty()) body.addView(design.text("Create a playlist, then add tracks from their options.", 14, palette.muted))
            return
        }
        val tracks = when (tab) {
            "Liked" -> library.liked
            "Recent" -> library.recent
            else -> library.local
        }
        if (tab == "On device") {
            body.addView(design.button("Import audio files", true, "plus") { chooseFiles() }, LinearLayout.LayoutParams(WRAP, WRAP))
            body.addView(design.gap(9))
        }
        if (tracks.isEmpty()) {
            val label = when (tab) {
                "Liked" -> "Liked songs will appear here."
                "Recent" -> "Songs you listen to will appear here."
                else -> "Your imported files and saved audio links will appear here."
            }
            body.addView(design.text(label, 14, palette.muted))
        } else tracks.forEach { trackRow(body, it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        localCopyFor?.let { outState.putString("localCopyFor", it.toJson().toString()) }
        super.onSaveInstanceState(outState)
    }

    @Suppress("DEPRECATION")
    private fun chooseLocalCopy(track: Track) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        localCopyFor = track
        runCatching { startActivityForResult(intent, IMPORT_COPY) }.onFailure {
            localCopyFor = null
            showMessage("No audio file picker available.")
        }
    }

    private fun chooseFiles(offline: Boolean = false) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, if (offline) IMPORT_OFFLINE else IMPORT_AUDIO)
    }

    @Deprecated("Document picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode in 701..702) {
            if(resultCode==RESULT_OK) data?.data?.takeIf { it.scheme=="content" }?.let { backupPassword(it,requestCode==701) }
            return
        }
        if (requestCode == IMPORT_COPY) {
            val track = localCopyFor ?: return
            localCopyFor = null
            val uri = data?.data?.takeIf { resultCode == RESULT_OK && it.scheme == "content" } ?: return
            Work.run({
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                check(readAudioFile(uri).duration > 0)
                preferences.set("local_copy:${track.id}", uri.toString())
            }) { result ->
                if (isDestroyed) return@run
                if (result.isFailure) showMessage("Could not read that file. Choose another audio file.")
                else if (PlaybackView.track?.id == track.id && PlaybackView.pending == null && PlaybackView.error != null)
                    command("reload", track)
                else showMessage("Local copy attached to ${track.title}.")
            }
            return
        }
        if (requestCode == IMPORT_LYRICS) {
            val uri = data?.data?.takeIf { resultCode == RESULT_OK }
            if (uri == null) importingLyricsFor = null else readLyricsFile(uri)
            return
        }
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode !in listOf(IMPORT_AUDIO, IMPORT_OFFLINE)) return
        val offline = requestCode == IMPORT_OFFLINE
        val files = buildList {
            data.data?.let(::add)
            data.clipData?.let { clip -> for (index in 0 until clip.itemCount) add(clip.getItemAt(index).uri) }
        }.distinct()
        if (files.isEmpty()) return
        Work.run({
            val added = files.mapNotNull { uri ->
                runCatching {
                    val grant = runCatching {
                        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    if (!offline) grant.getOrThrow()
                    readAudioFile(uri)
                }.getOrNull()
            }
            if (!offline) repository.save(added)
            added
        }) { result ->
            if (isDestroyed) return@run
            val tracks = result.getOrDefault(emptyList())
            if (tracks.isEmpty()) showMessage("The selected files could not be imported.")
            else if (offline) saveDownloads(tracks)
            else {
                showMessage("Imported ${tracks.size} audio ${if (tracks.size == 1) "file" else "files"}.")
                loadFeed(refresh = true)
            }
        }
    }

    private fun readAudioFile(uri: Uri): Track {
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var artwork = ""
        try {
            retriever.setDataSource(this, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            retriever.embeddedPicture?.takeIf { it.size <= 6_000_000 }?.let { bytes ->
                val name = java.security.MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray())
                    .take(12).joinToString("") { "%02x".format(it) } + ".jpg"
                val folder = java.io.File(filesDir, "covers").apply { mkdirs() }
                runCatching { java.io.File(folder, name).writeBytes(bytes) }.onSuccess { artwork = "cover:$name" }
            }
        } catch (_: RuntimeException) {
            // The system player may still be able to decode a file without readable tags.
        } finally {
            retriever.release()
        }
        if (title.isNullOrBlank()) {
            title = contentResolver.query(uri, arrayOf("_display_name"), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }?.substringBeforeLast(".")
        }
        return Track("file:$uri", title ?: "Imported audio", artist ?: "Unknown artist", album.orEmpty(),
            artwork, "local", uri.toString(), duration)
    }

    private fun localPlaylists(): LinkedHashMap<String, List<Track>> {
        val raw = JSONObject(preferences.value("playlists", "{}"))
        val result = linkedMapOf<String, List<Track>>()
        raw.keys().forEach { name -> result[name] = Track.list(raw.getJSONArray(name)) }
        return result
    }

    private fun savePlaylists(all: Map<String, List<Track>>) {
        val data = JSONObject()
        all.forEach { (name, tracks) -> data.put(name, JSONArray(tracks.map(Track::toJson))) }
        preferences.set("playlists", data.toString())
    }

    private fun newPlaylist(track: Track? = null) {
        inputDialog("New playlist", "Playlist name") { name ->
            val lists = localPlaylists()
            if (lists.keys.any { it.equals(name, true) }) {
                showMessage("A playlist with that name already exists.")
                return@inputDialog
            }
            lists[name] = listOfNotNull(track)
            savePlaylists(lists)
            if (screen == "Library") render(true)
            if (track != null) showMessage("Added to $name.")
        }
    }

    private fun addToPlaylist(track: Track) {
        val all = localPlaylists()
        val actions = all.keys.toList() + "New playlist"
        actionDialog("Add to playlist", actions) { index ->
            if (index == actions.lastIndex) newPlaylist(track)
            else {
                val name = actions[index]
                all[name] = (all[name].orEmpty() + track).distinctBy(Track::id)
                savePlaylists(all)
                showMessage("Added to $name.")
            }
        }
    }

    private fun renderDetail(body: LinearLayout) {
        val item = detail ?: return
        val imageSize = minOf(250, resources.configuration.screenWidthDp - 64)
        body.addView(design.art(item.art, 17), LinearLayout.LayoutParams(dp(imageSize), dp(imageSize)).apply { gravity = Gravity.CENTER })
        body.addView(design.gap(15))
        body.addView(design.text(item.title, 45, headline = true))
        body.addView(design.gap(5))
        val year = item.tracks.firstOrNull()?.releaseYear?.takeIf { it > 0 && item.title == item.tracks.first().album }
        val trackCount = "${item.tracks.size} ${if (item.tracks.size == 1) "track" else "tracks"}"
        if (item.tracks.isNotEmpty()) {
            body.addView(design.text(listOfNotNull(year?.toString(), trackCount).joinToString(" · "), 13, palette.muted))
        }
        body.addView(design.gap(12))
        if (releaseLoading) {
            body.addView(design.loading("Loading album tracks…"))
            return
        }
        if (!item.complete && item.tracks.isNotEmpty()) {
            body.addView(design.text("Showing available album tracks", 13, palette.muted))
            body.addView(design.gap(9))
        }
        if (item.tracks.isNotEmpty()) {
            val controls = design.row()
            controls.addView(design.button("Play", true, "play") { playList(item.tracks) })
            controls.addView(design.gap(9))
            controls.addView(design.button(if (item.complete) "Download all" else "Download available", icon = "download") {
                saveDownloads(item.tracks)
            })
            body.addView(controls)
        }
        if (item.playlist) {
            body.addView(design.gap(9))
            body.addView(design.button("Edit playlist", icon = "settings") { editPlaylist(item) },
                LinearLayout.LayoutParams(WRAP, WRAP))
        }
        body.addView(design.gap(13))
        item.tracks.forEachIndexed { index, track ->
            val remove: (() -> Unit)? = if (item.playlist) ({
                val lists = localPlaylists()
                val remaining = lists[item.title].orEmpty().filterNot { it.id == track.id }
                lists[item.title] = remaining
                savePlaylists(lists)
                detail = item.copy(tracks = remaining)
                render(true)
            }) else null
            trackRow(body, track, onPlay = { playList(item.tracks, index) }, remove = remove)
        }
    }

    private fun editPlaylist(item: Detail) {
        actionDialog(item.title, listOf("Rename playlist", "Delete playlist")) { index ->
            if (index == 0) inputDialog("Rename playlist", "Playlist name", item.title) { name ->
                val lists = localPlaylists()
                if (name != item.title && lists.keys.any { it.equals(name, true) }) {
                    showMessage("A playlist with that name already exists.")
                } else {
                    lists.remove(item.title)
                    lists[name] = item.tracks
                    savePlaylists(lists)
                    detail = item.copy(title = name)
                    render(true)
                }
            } else confirm("Delete this playlist?", "Your liked songs and imported audio stay in your library.") {
                val lists = localPlaylists()
                lists.remove(item.title)
                savePlaylists(lists)
                navigate("Library")
            }
        }
    }

    private fun updateMini() {
        val host = mini ?: return
        val item = PlaybackView.track ?: PlaybackView.pending
        val signature = listOf(item?.id, item?.art, PlaybackView.pending != null, PlaybackView.error != null)
        if (host.tag == signature && host.childCount > 0) {
            updateControls()
            return
        }
        host.tag = signature
        host.removeAllViews()
        miniProgress = null
        host.visibility = if (item == null) View.GONE else View.VISIBLE
        if (item == null) return
        playingIcons.removeAll {
            val detached = !it.first.isAttachedToWindow
            if (detached) waveHosts.remove(it.first)
            detached
        }
        val row = design.row().apply {
            background = design.shape(palette.panel2, 12)
            design.pad(this, 8, 6)
        }
        val label = design.row().apply {
            if (preferences.enabled("mini_art", true)) {
                addView(design.art(item.art, 7), LinearLayout.LayoutParams(dp(39), dp(39)))
                addView(design.gap(8))
            }
            addView(design.column().apply {
                addView(singleLine(item.title, 13, true))
                addView(design.gap(3))
                val subtitle = when {
                    PlaybackView.pending != null -> "Opening audio…"
                    PlaybackView.error != null -> "Playback failed"
                    else -> item.artist
                }
                addView(singleLine(subtitle, 11, false, palette.muted))
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
            design.tap(this, 11) { navigate("Player") }
        }
        row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(transportPlay(43, false))
        row.addView(design.icon("next", "Next track", 37) { command("next") })
        val miniShell = design.column()
        miniShell.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        if (preferences.enabled("mini_progress", true)) {
            miniProgress = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progressTintList = ColorStateList.valueOf(palette.accent)
                progressBackgroundTintList = ColorStateList.valueOf(palette.line)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }.also { miniShell.addView(it, LinearLayout.LayoutParams(MATCH, dp(2))) }
        }
        host.addView(miniShell, FrameLayout.LayoutParams(MATCH, WRAP).apply {
            marginStart = dp(10); marginEnd = dp(10); topMargin = dp(4); bottomMargin = dp(5)
        })
        updateControls()
    }

    private var routeReadAt = 0L

    private fun player(body: LinearLayout) {
        val track = PlaybackView.track ?: PlaybackView.pending ?: selectedTrack
        if (track == null) {
            heading(body, "Now playing", "Choose a song to start playing.")
            body.addView(design.button("Browse music", true) { navigate("Discover") }, LinearLayout.LayoutParams(WRAP, WRAP))
            return
        }
        val available = minOf(resources.configuration.screenWidthDp, 730) - 36
        val coverScale = when (preferences.value("player_cover_size", "standard")) {
            "compact" -> .70f
            "large" -> .98f
            else -> .85f
        }
        val size = minOf((available * coverScale).toInt(), (resources.configuration.screenHeightDp *
            if (coverScale > .9f) .49f else .40f).toInt(), 450)
        val backdrop = playerBackground
        val corners = when (preferences.value("cover_corners", "round")) {
            "soft" -> 34
            "square" -> 0
            else -> 22
        }
        body.addView(design.gap(if (compact) 10 else 16))
        val artwork = design.art(track.art, corners) { bitmap ->
            if (!saving && backdrop != null && playerBackground === backdrop && preferences.enabled("art_colours", true)) {
                backdrop.background = artworkGradient(bitmap)
            }
        }
        if (preferences.value("player_crop", "fill") == "fit") artwork.scaleType = ImageView.ScaleType.FIT_CENTER
        val stage = FrameLayout(this).apply {
            background = design.shape(palette.panel2, corners)
            clipToOutline = true
            elevation = dp(9f)
            addView(artwork, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        lyricArtwork = artwork
        lyricPanel = PlayerLyrics(this, design, preferences.enabled("lyrics_follow", true),
            preferences.value("lyrics_size", "22").toIntOrNull() ?: 22, { position ->
                if (PlaybackView.track?.id == lyricsTrack?.id && controller?.isCurrentMediaItemSeekable == true) {
                    controller?.seekTo((position-lyricShift()).coerceAtLeast(0))
                }
            }, ::chooseLyricsFile).also {
                stage.addView(it, FrameLayout.LayoutParams(MATCH, MATCH))
            }
        body.addView(stage, LinearLayout.LayoutParams(dp(size), dp(size)).apply { gravity = Gravity.CENTER })
        if (lyricsOpen) loadLyrics(track)
        showLyricPanel(animate = false)
        body.addView(design.gap(20))

        val actions = design.row()
        actions.addView(design.button(if (lyricsOpen) "Artwork" else "Lyrics", solid = lyricsOpen) {
            toggleLyrics()
        }.also { lyricToggle = it.getChildAt(0) as TextView })
        actions.addView(design.gap(8))
        if (lyricsOpen) actions.addView(design.button("Timing") {
            actionDialog("Lyric offset · ${lyricShift()} ms", listOf("Earlier by 500 ms","Earlier by 100 ms","Reset","Later by 100 ms","Later by 500 ms")) { i ->
                val shift = if (i==2) 0L else (lyricShift()+listOf(500,100,0,-100,-500)[i]).coerceIn(-10000L,10000L)
                preferences.set("shift:${track.id}",shift.toString())
                highlightLyrics()
                showMessage("Lyric offset · $shift ms")
            }
        }) else actions.addView(design.button("Artist") { pickArtist(track) })
        actions.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        actions.addView(downloadIcon(track))
        actions.addView(design.icon("settings", "Audio studio", 44, fill = palette.panel2) { openSound("Player") })
        body.addView(actions)
        body.addView(design.gap(12))
        val titles = design.row()
        val info = design.column()
        val playerFont = preferences.value("player_type", "geist")
        val displayTitle = PlayerTitle.parse(track.title)
        info.addView(design.text(displayTitle.song, if (compact) 29 else 34, weight = true, headline = playerFont == "serif").apply {
            if (playerFont != "serif" && playerFont != "interface") typeface = design.typeface(playerFont, true)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        info.addView(design.gap(5))
        info.addView(singleLine(track.artist, 15, false, palette.muted))
        design.tap(info, 8) { pickArtist(track) }
        titles.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        val liked = library.liked.any { it.id == track.id || it.isrc.isNotBlank() && it.isrc == track.isrc }
        titles.addView(design.icon(if (liked) "liked" else "heart", if (liked) "Unlike" else "Like", 46,
            ink = if (liked) palette.accent else palette.ink) { vote(track, if (liked) 0 else 1) })
        body.addView(titles)

        body.addView(design.gap(10))
        val progress = makeSlider("Playback position", 1000, 0) { value ->
            if (duration() > 0) controller?.seekTo(duration() * value / 1000)
        }
        scrub = progress
        body.addView(progress, LinearLayout.LayoutParams(MATCH, dp(29)))
        val times = design.row()
        clock = design.text("0:00", 12, palette.muted).also {
            times.addView(it, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        formatText = design.text("Audio format", 12, palette.accent, true).also {
            it.gravity = Gravity.CENTER
            design.tap(it, 10) { showAudioDetails() }
            times.addView(it, LinearLayout.LayoutParams(0, dp(32), 2f))
        }
        endClock = design.text(timeLabel(track.duration), 12, palette.muted).also {
            it.gravity = Gravity.END
            times.addView(it, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        body.addView(times)

        val controls = design.row().apply { gravity = Gravity.CENTER }
        val shuffle = preferences.enabled("shuffle")
        val repeat = preferences.enabled("repeat_one")
        listOf(
            design.icon("shuffle", if (shuffle) "Shuffle on" else "Shuffle off", 42,
                if (shuffle) palette.accent else palette.muted) { preferences.set("shuffle", !shuffle); commandIfReady("refresh"); render(true) },
            design.icon("previous", "Previous track", 47) { command("previous") },
            transportPlay(if (preferences.value("transport_size", "standard") == "large") 72 else 64, true),
            design.icon("next", "Next track", 47) { command("next") },
            design.icon("repeat", if (repeat) "Repeat one on" else "Repeat one off", 42,
                if (repeat) palette.accent else palette.muted) { preferences.set("repeat_one", !repeat); render(true) }
        ).forEachIndexed { i, control ->
            if (i != 0) controls.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            controls.addView(control)
        }
        body.addView(controls)
        if (preferences.enabled("player_moment", true)) {
            val status = design.row().apply { gravity = Gravity.CENTER }
            momentWave = SignalWave(this, palette.accent, design.motion).apply { visibility = View.GONE }.also {
                status.addView(it, LinearLayout.LayoutParams(dp(19), dp(17)).apply { marginEnd = dp(6) })
            }
            momentText = design.text("", 12, palette.muted, true).also {
                it.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                status.addView(it, LinearLayout.LayoutParams(WRAP, WRAP))
            }
            body.addView(status, LinearLayout.LayoutParams(MATCH, dp(31)))
        } else body.addView(design.gap(16))
        val footer = design.row()
        val output = design.row().apply {
            design.pad(this, 10, 8)
            background = design.shape(palette.panel2, 16)
            addView(Glyph(this@MainActivity, "speaker", palette.accent), LinearLayout.LayoutParams(dp(17), dp(17)))
            addView(design.gap(7))
            routeText = singleLine(audioOutput(this@MainActivity), 12, true).also {
                addView(it, LinearLayout.LayoutParams(0, WRAP, 1f))
            }
            design.tap(this, 16) { showOutput() }
        }
        footer.addView(output, LinearLayout.LayoutParams(0, dp(43), 1f))
        footer.addView(design.gap(8))
        footer.addView(design.icon("share", "Share track", 43, fill = palette.panel2) { shareTrack(track) })
        footer.addView(design.gap(5))
        footer.addView(design.icon("queue", "Queue", 43, fill = palette.panel2) { navigate("Queue", keepPage = true) })
        footer.addView(design.gap(5))
        footer.addView(design.icon("more", "Track options", 43, fill = palette.panel2) { trackOptions(track) })
        body.addView(footer)
        val error = PlaybackView.error
        if (error != null) {
            body.addView(design.gap(12))
            body.addView(design.text(error, 13, palette.muted).apply { setTextIsSelectable(true) })
            body.addView(design.gap(8))
            body.addView(design.button("Retry", icon = "play") { command("reload", track) },
                LinearLayout.LayoutParams(WRAP, WRAP))
            if (track.provider in listOf("youtube", "spotify") && (error.contains("sign-in", true) || error.contains("sign in", true) || error.contains("HTTP 403"))) {
                body.addView(design.gap(8))
                val video = videoKey(track)
                if (video.matches(Regex("[A-Za-z0-9_-]{11}"))) {
                    body.addView(design.button("Open in YouTube Music", icon = "play") {
                        external("https://music.youtube.com/watch?v=$video")
                    }, LinearLayout.LayoutParams(WRAP, WRAP))
                    body.addView(design.gap(8))
                }
                body.addView(design.button("Use my audio file", icon = "plus") { chooseLocalCopy(track) },
                    LinearLayout.LayoutParams(WRAP, WRAP))
            }
        }
        if (preferences.enabled("player_artists", true)) playerArtists(body, track)
    }

    private fun artworkGradient(bitmap: Bitmap): GradientDrawable {
        val x = bitmap.width.coerceAtLeast(1) - 1
        val y = bitmap.height.coerceAtLeast(1) - 1
        val samples = listOf(bitmap.getPixel(x / 3, y / 3), bitmap.getPixel(x * 2 / 3, y / 2),
            bitmap.getPixel(x / 2, y * 2 / 3))
        val hsv = FloatArray(3)
        Color.colorToHSV(Color.rgb(samples.map(Color::red).average().toInt(), samples.map(Color::green).average().toInt(),
            samples.map(Color::blue).average().toInt()), hsv)
        hsv[1] = hsv[1].coerceIn(.13f, .62f)
        hsv[2] = if (palette.light) .96f else .32f
        if (palette.light) hsv[1] *= .25f
        val top = Color.HSVToColor(hsv)
        hsv[2] = if (palette.light) .91f else .19f
        val middle = Color.HSVToColor(hsv)
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, middle, palette.bg))
    }

    private fun showAudioDetails() {
        val info = PlaybackView.details
        val (alert, content) = dialog("Audio details")
        val detail = when {
            info == null -> "Format appears once Ferrous reads the audio stream."
            else -> listOfNotNull(info.summary, info.sampleRate.takeIf { it > 0 }?.let { "$it Hz" },
                info.channels.takeIf { it > 0 }?.let { if (it == 1) "Mono" else if (it == 2) "Stereo" else "$it channels" })
                .joinToString(" · ")
        }
        content.addView(design.text(detail, 15, palette.muted))
        alert.show()
    }

    private fun showOutput() {
        val (alert, content) = dialog("Audio output")
        content.addView(design.text(audioOutput(this), 17, weight = true))
        content.addView(design.gap(12))
        content.addView(design.button("Device sound settings", true) {
            alert.dismiss()
            val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_VOLUME else Settings.ACTION_SOUND_SETTINGS
            runCatching { startActivity(Intent(action)) }.onFailure { showMessage("Sound settings are unavailable.") }
        }, LinearLayout.LayoutParams(WRAP, WRAP))
        content.addView(design.gap(8))
        content.addView(design.button("Bluetooth settings") {
            alert.dismiss()
            runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                .onFailure { showMessage("Bluetooth settings are unavailable.") }
        }, LinearLayout.LayoutParams(WRAP, WRAP))
        alert.show()
    }

    private fun shareTrack(track: Track) {
        val text = linkFor(track)?.let { "${track.title} — ${track.artist}\n$it" }
            ?: "${track.title} — ${track.artist}"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text), "Share track"))
    }

    private fun makeSlider(label: String, maximum: Int, value: Int, apply: (Int) -> Unit): SeekBar =
        SeekBar(this).apply {
            max = maximum.coerceAtLeast(1)
            progress = value.coerceIn(0, max)
            progressTintList = ColorStateList.valueOf(palette.accent)
            thumbTintList = ColorStateList.valueOf(palette.accent)
            progressBackgroundTintList = ColorStateList.valueOf(palette.line)
            contentDescription = label
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    if (bar === scrub) {
                        clock?.text = timeLabel(duration() * progress / 1000)
                        if (!progressDrag) apply(progress)
                    } else apply(progress)
                }
                override fun onStartTrackingTouch(bar: SeekBar) { if (bar === scrub) progressDrag = true }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    if (bar === scrub) {
                        apply(bar.progress)
                        progressDrag = false
                    }
                }
            })
        }

    private fun openSound(from: String) {
        soundParent = from
        navigate("Sound", keepPage = true)
    }

    private fun sound(body: LinearLayout) {
        heading(body, "Audio studio")
        option(body, "Output", audioOutput(this), "speaker", ::showOutput)
        val volume = audioManager
        val volumeMax = volume?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
        if (volume != null && volumeMax > 0) {
            body.addView(design.text("Media volume", 15, weight = true))
            body.addView(makeSlider("Media volume", volumeMax, volume.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                runCatching { volume.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
            }, LinearLayout.LayoutParams(MATCH, dp(46)))
        }
        val bands = PlaybackView.bands
        settingToggle(body, "Equalizer", "Applies to audio played by Ferrous.", "eq", false) {
            commandIfReady("audio-settings")
        }
        val preset = preferences.value("eq_preset", "Flat")
        option(body, "Preset", preset) {
            val presets = listOf("Flat", "Warm", "Vocal", "Bass", "Treble", "Custom")
            actionDialog("Equalizer preset", presets) {
                preferences.set("eq_preset", presets[it])
                preferences.set("eq", true)
                commandIfReady("audio-settings")
                render(true)
            }
        }
        if (bands != null) {
            bands.centers.forEachIndexed { index, frequency ->
                val key = "eq_band_$index"
                val old = if (preset == "Custom") preferences.value(key, "0").toIntOrNull() ?: 0
                    else presetGain(preset, frequency)
                val hz = if (frequency >= 1000) "${frequency / 1000f} kHz" else "$frequency Hz"
                val reading = design.text("$hz  ·  ${gainLabel(old)}", 13, palette.muted)
                body.addView(reading)
                body.addView(makeSlider(hz, bands.high - bands.low, old - bands.low) {
                    val value = it + bands.low
                    if (preferences.value("eq_preset", "Flat") != "Custom") {
                        bands.centers.forEachIndexed { band, center ->
                            preferences.set("eq_band_$band", presetGain(preset, center).toString())
                        }
                    }
                    preferences.set(key, value.toString())
                    preferences.set("eq_preset", "Custom")
                    preferences.set("eq", true)
                    reading.text = "$hz  ·  ${gainLabel(value)}"
                    commandIfReady("audio-settings")
                }, LinearLayout.LayoutParams(MATCH, dp(39)))
            }
            if (bands.bassSupported) {
                body.addView(design.text("Bass boost", 14, palette.muted))
                val bass = preferences.value("bass", "0").toIntOrNull() ?: 0
                body.addView(makeSlider("Bass boost", 10, bass / 100) {
                    preferences.set("bass", (it * 100).toString())
                    preferences.set("eq", true)
                    commandIfReady("audio-settings")
                }, LinearLayout.LayoutParams(MATCH, dp(43)))
            }
        } else {
            body.addView(design.text("Band controls appear when the device exposes an equalizer for Ferrous audio.", 13, palette.muted))
            body.addView(design.gap(9))
        }
        option(body, "Playback speed", "${preferences.value("speed", "1.0")}×") {
            val speeds = listOf("0.75", "1.0", "1.1", "1.25", "1.5")
            actionDialog("Playback speed", speeds.map { "$it×" }) {
                preferences.set("speed", speeds[it]); commandIfReady("audio-settings"); render(true)
            }
        }
        val remaining = PlaybackView.sleepDeadline - SystemClock.elapsedRealtime()
        option(body, "Sleep timer", if (remaining > 0) "${(remaining + 59_999) / 60_000} min remaining" else "Off") {
            val minutes = listOf(0, 15, 30, 45, 60, 90)
            actionDialog("Sleep timer", minutes.map { if (it == 0) "Off" else "$it minutes" }) {
                command("sleep", minutes = minutes[it]); render(true)
            }
        }
    }

    private fun gainLabel(value: Int) = String.format(Locale.ROOT, "%+.1f dB", value / 100f)

    private fun pickArtist(track: Track) {
        val names = track.artist.split(",").map(String::trim).filter(String::isNotBlank)
        if (names.size > 1) actionDialog("Choose artist", names) { openArtist(names[it]) }
        else openArtist(names.firstOrNull() ?: track.artist)
    }

    private fun artistResult(name: String, callback: (JSONObject?) -> Unit) {
        val key = name.lowercase(Locale.ROOT)
        artistCache[key]?.let { callback(it); return }
        artistRequests[key]?.let { it.add(callback); return }
        artistRequests[key] = mutableListOf(callback)
        Work.run({ repository.artist(name) }) { result ->
            val listeners = artistRequests.remove(key).orEmpty()
            if (!isDestroyed) {
                val value = result.getOrNull()
                if (value != null) {
                    if (artistCache.size >= 30) artistCache.remove(artistCache.keys.first())
                    artistCache[key] = value
                }
                listeners.forEach { it(value) }
            }
        }
    }

    private fun playerArtists(body: LinearLayout, track: Track) {
        val names = track.artist.split(",").map(String::trim)
            .filter { it.isNotBlank() && !it.equals("Unknown artist", true) }.distinct()
        val primary = names.firstOrNull() ?: return
        section(body, if (names.size == 1) "About the artist" else "Artists")
        val card = design.column()
        body.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
        fun draw(profile: JSONObject?) {
            card.removeAllViews()
            val row = design.row().apply {
                design.pad(this, 10, 8)
                background = design.shape(palette.panel, 14)
            }
            val image = profile?.optString("art").orEmpty()
            if (image.isNotBlank()) {
                row.addView(design.art(image, 14), LinearLayout.LayoutParams(dp(66), dp(66)))
                row.addView(design.gap(12))
            }
            val info = design.column()
            info.addView(design.text(primary, 20, weight = true))
            val monthly = profile?.optString("monthly").orEmpty()
            if (monthly.isNotBlank()) {
                info.addView(design.gap(4))
                info.addView(design.text(monthly, 12, palette.muted))
            }
            row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(Glyph(this, "chevron", palette.muted), LinearLayout.LayoutParams(dp(24), dp(24)))
            design.tap(row, 14) { openArtist(primary) }
            card.addView(row)
            val bio = profile?.optString("description").orEmpty()
            if (bio.isNotBlank()) {
                card.addView(design.gap(10))
                card.addView(design.text(bio, 14, palette.muted).apply {
                    maxLines = 4
                    ellipsize = TextUtils.TruncateAt.END
                })
            }
            names.drop(1).take(7).forEach { credit ->
                card.addView(design.gap(7))
                option(card, credit, "Artist profile") { openArtist(credit) }
            }
        }
        val cached = artistCache[primary.lowercase(Locale.ROOT)]
        draw(cached)
        if (cached != null || track.provider == "demo") return
        val scroll = contentScroll ?: return
        var requested = false
        fun loadVisible() {
            if (requested || !card.isAttachedToWindow || !card.getLocalVisibleRect(android.graphics.Rect())) return
            requested = true
            scroll.setOnScrollChangeListener(null as View.OnScrollChangeListener?)
            artistResult(primary) { profile -> if (screen == "Player" && card.isAttachedToWindow) draw(profile) }
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> loadVisible() }
        scroll.post { loadVisible() }
    }

    private fun openArtist(name: String) {
        artistName = name
        artistProfile = artistCache[name.lowercase(Locale.ROOT)]
        artistLoading = artistProfile == null
        navigate("Artist", keepPage = true)
        if (!artistLoading) return
        artistResult(name) { profile ->
            if (artistName == name) {
                artistLoading = false
                artistProfile = profile
                if (screen == "Artist") render(true)
            }
        }
    }

    private fun artist(body: LinearLayout) {
        val profile = artistProfile
        val art = profile?.optString("art").orEmpty()
        if (art.isNotBlank()) {
            body.addView(design.art(art, 22), LinearLayout.LayoutParams(MATCH, dp(230)))
            body.addView(design.gap(9))
        }
        heading(body, artistName)
        val monthly = profile?.optString("monthly").orEmpty()
        if (monthly.isNotBlank()) {
            body.addView(design.tag(monthly.uppercase(Locale.ROOT) + " MONTHLY LISTENERS"))
            body.addView(design.gap(11))
        }
        val bio = profile?.optString("description").orEmpty()
        if (bio.isNotBlank()) body.addView(design.text(bio, 15, palette.muted))
        else if (artistLoading) body.addView(design.loading("Loading artist profile…"))
        else body.addView(design.text("No artist biography available.", 14, palette.muted))
        val releases = profile?.optJSONArray("releases")
        if (releases != null && releases.length() > 0) {
            section(body, "Releases")
            horizontal(body) { row ->
                for (index in 0 until releases.length()) {
                    val release = releases.getJSONObject(index)
                    val name = release.getString("name")
                    val image = release.optString("art")
                    card(row, name, artistName, image, 122) {
                        showDetail(Detail(name, image, emptyList()))
                        resolveRelease(detail) { repository.spotify(release.getString("url")) }
                    }
                }
            }
        }
        val tracks = Track.list(profile?.optJSONArray("tracks"))
        if (tracks.isNotEmpty()) {
            section(body, "Top songs")
            tracks.forEach { trackRow(body, it) }
        } else if (!artistLoading) {
            body.addView(design.gap(13))
            body.addView(design.button("Search songs") { openSearch(artistName) }, LinearLayout.LayoutParams(WRAP, WRAP))
        }
    }

    private fun toggleLyrics() {
        if (!lyricsOpen && !cloud.config.optBoolean("lyrics_enabled", true)) {
            showMessage("Lyrics are temporarily unavailable.")
            return
        }
        val track = PlaybackView.track ?: PlaybackView.pending ?: selectedTrack ?: return
        lyricsOpen = !lyricsOpen
        if (lyricsOpen) loadLyrics(track)
        showLyricPanel(animate = true)
    }

    private fun showLyricPanel(animate: Boolean) {
        val panel = lyricPanel ?: return
        val artwork = lyricArtwork ?: return
        val motion = animate && design.motion
        panel.animate().cancel()
        artwork.animate().cancel()
        artwork.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val button = lyricToggle
        button?.text = if (lyricsOpen) "Artwork" else "Lyrics"
        button?.setTextColor(if (lyricsOpen) palette.onAccent else palette.ink)
        (button?.parent as? View)?.background = design.shape(if (lyricsOpen) palette.accent else palette.panel2, 23)
        if (lyricsOpen) {
            panel.show(lyricsData, lyricsLoading)
            panel.visibility = View.VISIBLE
            panel.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            panel.alpha = if (motion) 0f else 1f
            if (motion) {
                panel.translationY = 0f
                panel.animate().alpha(1f).translationY(0f).setDuration(230).start()
                artwork.animate().alpha(.25f).setDuration(230).start()
            } else {
                panel.translationY = 0f
                artwork.alpha = .25f
            }
            panel.post { highlightLyrics() }
        } else {
            panel.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (motion) {
                artwork.animate().alpha(1f).setDuration(210).start()
                panel.animate().alpha(0f).translationY(0f).setDuration(210).withEndAction {
                    if (!lyricsOpen) panel.visibility = View.GONE
                }.start()
            } else {
                artwork.alpha = 1f
                panel.visibility = View.GONE
            }
        }
    }

    private fun loadLyrics(track: Track) {
        if (lyricsTrack?.id == track.id) return
        val request = ++lyricRequest
        lyricsTrack = track
        val saved = preferences.value("lyrics:${track.id}", "")
        lyricsData = saved.takeIf { it.isNotBlank() }?.let { TrackLyrics.parse(it, "Imported lyrics") }
        if (lyricsData==null && Downloads.savedFile(this,track)!=null) {
            val cached=preferences.value("offlineLyrics:${track.id}","")
            if (cached.isNotBlank()) lyricsData=TrackLyrics.parse(cached,"Offline lyrics")
        }
        lyricsLoading = lyricsData == null && track.provider in listOf("youtube", "spotify")
        if (!lyricsLoading) return
        Work.run({ repository.lyrics(track) }) { result ->
            if (isDestroyed || request != lyricRequest) return@run
            lyricsLoading = false
            if (Downloads.savedFile(this,track)!=null) result.getOrNull()?.optString("text")?.takeIf { it.length in 1..100000 }?.let {
                preferences.set("offlineLyrics:${track.id}",it)
            }
            lyricsData = result.getOrNull()?.let { TrackLyrics.parse(it.optString("text"), it.optString("source")) }
            if (screen == "Player" && lyricsOpen) {
                lyricPanel?.show(lyricsData, false)
                highlightLyrics()
            }
        }
    }

    private fun lyricShift() = preferences.value("shift:${lyricsTrack?.id}","0").toLongOrNull() ?: 0L
    private fun highlightLyrics() {
        if (screen != "Player" || !lyricsOpen || PlaybackView.track?.id != lyricsTrack?.id) return
        controller?.currentPosition?.let { lyricPanel?.sync((it+lyricShift()).coerceAtLeast(0)) }
    }

    private fun chooseLyricsFile() {
        importingLyricsFor = lyricsTrack ?: return
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*"), IMPORT_LYRICS)
    }

    private fun readLyricsFile(uri: Uri) {
        val track = importingLyricsFor ?: return
        importingLyricsFor = null
        Work.run({
            val buffer = CharArray(65_537)
            val length = contentResolver.openInputStream(uri)?.bufferedReader()?.use { input ->
                var count = 0
                while (count < buffer.size) {
                    val read = input.read(buffer, count, buffer.size - count)
                    if (read < 0) break
                    count += read
                }
                count
            } ?: -1
            require(length in 1..65_536)
            String(buffer, 0, length).also { require('\u0000' !in it) }
        }) { result ->
            result.onSuccess { text ->
                val lyrics = TrackLyrics.parse(text, "Imported lyrics")
                if (lyrics.lines.isEmpty()) showMessage("This file contains no readable lyrics.")
                else {
                    preferences.set("lyrics:${track.id}", text)
                    if (lyricsTrack?.id == track.id) {
                        ++lyricRequest
                        lyricsData = lyrics
                        lyricsLoading = false
                        if (screen == "Player" && lyricsOpen) {
                            lyricPanel?.show(lyrics, false)
                            highlightLyrics()
                        }
                    }
                }
            }.onFailure { showMessage("Choose a text or LRC file under 64 KB.") }
        }
    }


    private fun queue(body: LinearLayout) {
        heading(body, "Up next", PlaybackView.mode.label)
        PlaybackView.track?.let {
            body.addView(design.tag("PLAYING", palette.muted))
            body.addView(design.gap(5))
            trackRow(body, it, onPlay = { command("reload", it) })
        }
        val queued = PlaybackView.queue
        if (queued.isEmpty()) {
            section(body, "Your queue")
            body.addView(design.text("Add songs from any track’s options.", 14, palette.muted))
        } else {
            section(body, "Your queue", "Clear") { command("clear-queue") }
            queued.forEachIndexed { index, track ->
                val playFromHere = { command("queue-play", index = index); Unit }
                trackRow(body, track, onPlay = playFromHere, menu = {
                    val actions = mutableListOf<Pair<String, () -> Unit>>("Play from here" to playFromHere)
                    if (index > 0) actions.add("Move up" to { command("move", track, index = -1) })
                    if (index < queued.lastIndex) actions.add("Move down" to { command("move", track, index = 1) })
                    if (index > 0) actions.add("Play next" to { command("play-next", track) })
                    actions.add("Remove from queue" to { command("remove", track) })
                    actionDialog(track.title, actions.map { it.first }) { actions[it].second() }
                })
            }
        }
        val suggestion = PlaybackView.suggestion
        if (suggestion != null && preferences.enabled("autoplay", true)) {
            section(body, "Autoplay")
            trackRow(body, suggestion, onPlay = { command("next") })
        }
    }

    private fun transportPlay(size: Int, solid: Boolean): FrameLayout {
        val icon = design.icon("play", "Play", size, if (solid) palette.onAccent else palette.ink,
            if (solid) palette.accent else Color.TRANSPARENT) {
            val player = controller
            if (player == null || player.mediaItemCount == 0) {
                val track = PlaybackView.track ?: selectedTrack
                if (PlaybackView.pending == null && track != null) command("reload", track)
            } else if (player.playerError != null) {
                if (PlaybackView.pending == null) PlaybackView.track?.let { command("reload", it) }
            }
            else if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause()
            else if (player.playbackState == Player.STATE_ENDED) PlaybackView.track?.let { command("reload", it) }
            else player.play()
        }
        playingIcons.add(icon to icon.getChildAt(0) as Glyph)
        if (!solid || !preferences.enabled("player_moment", true)) {
            val wave = SignalWave(this, if (solid) palette.onAccent else palette.accent, design.motion)
            wave.visibility = View.GONE
            val waveSize = dp((size * .48f).toInt())
            icon.addView(wave, FrameLayout.LayoutParams(waveSize, waveSize, Gravity.CENTER))
            waveHosts[icon] = wave
        }
        return icon
    }

    private fun updateControls() {
        val media = controller
        val playing = media?.playWhenReady == true && media.playbackState != Player.STATE_ENDED &&
            (media.playerError == null || PlaybackView.pending != null)
        val waiting = PlaybackView.pending != null ||
            (media?.playbackState == Player.STATE_BUFFERING && media.playWhenReady && PlaybackView.error == null)
        val moment = when {
            waiting -> "Pulling moment for you"
            media?.isPlaying == true -> "In your moment"
            else -> ""
        }
        momentText?.let {
            if (it.text.toString() != moment) {
                it.text = moment
                it.setTextColor(if (waiting) palette.muted else palette.accent)
                if (design.motion && moment.isNotEmpty()) {
                    it.animate().cancel()
                    it.alpha = .45f
                    it.animate().alpha(1f).setDuration(180).start()
                }
            }
        }
        momentWave?.let {
            val value = if (waiting) View.VISIBLE else View.GONE
            if (it.visibility != value) it.visibility = value
        }
        playingIcons.forEach { (host, glyph) ->
            val wave = waveHosts[host]
            val showWave = waiting && wave != null
            val desired = if (showWave) View.VISIBLE else View.GONE
            if (wave != null && wave.visibility != desired) {
                wave.visibility = desired
                if (showWave) wave.invalidate()
            }
            glyph.visibility = if (showWave) View.INVISIBLE else View.VISIBLE
            val kind = if (playing) "pause" else "play"
            if (glyph.name != kind) {
                glyph.name = kind
                glyph.invalidate()
            }
            host.contentDescription = if (waiting && !playing) "Opening audio" else if (playing) "Pause" else "Play"
        }
        val duration = duration()
        val position = media?.currentPosition?.coerceAtLeast(0) ?: 0L
        miniProgress?.progress = if (duration > 0) ((position * 1000) / duration).coerceIn(0,1000).toInt() else 0
        val format = listOfNotNull(PlaybackView.details?.summary, PlaybackView.streamEngine)
            .joinToString(" · ").ifEmpty { "Audio format" }
        formatText?.let { if (it.text.toString() != format) it.text = format }
        if (routeText != null && SystemClock.uptimeMillis() - routeReadAt > 1400) {
            routeReadAt = SystemClock.uptimeMillis()
            routeText?.text = audioOutput(this)
        }
        if (!progressDrag) {
            scrub?.isEnabled = duration > 0 && media?.isCurrentMediaItemSeekable == true
            scrub?.progress = if (duration > 0) ((position * 1000) / duration).coerceIn(0,1000).toInt() else 0
            clock?.text = timeLabel(position)
        }
        endClock?.text = timeLabel(if (duration > 0) duration else PlaybackView.track?.duration ?: selectedTrack?.duration ?: 0)
    }

    private fun duration() = controller?.duration?.takeIf { it > 0 } ?: 0

    private fun timeLabel(ms: Long): String {
        val seconds = ms.coerceAtLeast(0) / 1000
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
    }

    private var selectedTrack: Track? = null

    private fun cancelSelectionWarmup() {
        warmSelection?.let(handler::removeCallbacks)
        warmSelection = null
        warmSelectionId = null
    }

    private fun scheduleSelectionWarmup(track: Track?) {
        if (saving || track == null || track.id == warmSelectionId) return
        cancelSelectionWarmup()
        warmSelectionId = track.id
        warmSelection = Runnable {
            Work.prefetch {
                if (warmSelectionId == track.id) repository.warmStream(track)
            }
        }.also { handler.postDelayed(it, 650) }
    }

    private fun play(track: Track, mode: PlayMode = PlayMode.PERSONAL) {
        cancelSelectionWarmup()
        if (command("open", track, mode = mode)) selectedTrack = track
    }

    private fun playList(tracks: List<Track>, index: Int = 0) {
        val first = tracks.getOrNull(index) ?: return
        if (command("radio", tracks = tracks, index = index)) selectedTrack = first
    }

    private fun command(action: String, track: Track? = null, tracks: List<Track>? = null, minutes: Int = 0,
                        mode: PlayMode = PlayMode.PERSONAL, index: Int = 0): Boolean {
        val args = Bundle().apply {
            if (action == "sleep") putInt("minutes", minutes)
            if (action == "open") putString("mode", mode.id)
            if (action in listOf("radio", "move", "queue-play")) putInt("index", index)
            track?.let { putString("track", it.toJson().toString()) }
            tracks?.let { putString("batch", SessionStore.put(it)) }
        }
        val media = controller
        if (media == null || !media.isConnected) {
            if (controllerFuture?.isDone == false && action in listOf("open", "radio", "resume-session")) {
                delayedSelection = action to args
                return true
            }
            showMessage("The player is starting. Try again in a moment.")
            return false
        }
        media.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
        return true
    }

    private fun linkFor(track: Track) = when (track.provider) {
        "spotify" -> "https://open.spotify.com/track/${track.ref}"
        "youtube" -> "https://music.youtube.com/watch?v=${track.ref}"
        "direct" -> track.ref
        else -> null
    }

    private fun trackOptions(track: Track) {
        val liked = library.liked.any { it.id == track.id || it.isrc.isNotBlank() && it.isrc == track.isrc }
        val hidden = library.hidden.any { it.id == track.id }
        val link = linkFor(track)
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        actions.add((if (liked) "Remove like" else "Like song") to { vote(track, if (liked) 0 else 1) })
        actions.add("Play next" to { command("play-next", track) })
        actions.add("Download song" to { saveDownloads(listOf(track)) })
        actions.add("Add to queue" to { if (command("enqueue", track)) showMessage("Added ${track.title} to the queue.") })
        if (track in recommendations || track == PlaybackView.suggestion) actions.add("Why this song?" to {
            val artists = track.artist.split(",").map { it.trim().lowercase() }
            val like = library.liked.firstOrNull { it.artist.split(",").any { a -> a.trim().lowercase() in artists } }
            val recent = library.recent.firstOrNull { it.tags.intersect(track.tags.toSet()).isNotEmpty() }
            val reason = when {
                !preferences.enabled("personalized",true) -> "Personalisation is off. This is a catalog selection."
                like != null -> "Artist in common with a favourite · " + like.title
                recent != null -> "Shares musical tags with " + recent.title
                else -> "Discovery pick from the available catalog."
            }
            showMessage(reason)
        })
        actions.add("Add to playlist" to { addToPlaylist(track) })
        actions.add((if (hidden) "Show in recommendations" else "Hide from recommendations") to { vote(track, if (hidden) 0 else -1) })
        if (track.provider in listOf("youtube", "spotify")) {
            if (preferences.value("local_copy:${track.id}", "").isNotBlank()) {
                actions.add("Detach local copy" to { preferences.set("local_copy:${track.id}", "") })
            }
            actions.add("Attach audio link" to { attachAudio(track) })
            if (preferences.value("audio:${track.id}", "").isNotBlank()) {
                actions.add("Remove audio link" to { preferences.set("audio:${track.id}", ""); command("reload", track) })
            }
        }
        if (link != null && track.provider != "youtube") actions.add("Open source" to { external(link) })
        actionDialog(track.title, actions.map { it.first }) { actions[it].second() }
    }

    private fun attachAudio(track: Track) {
        val key = "audio:${track.id}"
        inputDialog("Attach audio", "Direct HTTPS audio URL", preferences.value(key, "")) { value ->
            val uri = Uri.parse(value)
            if (uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null) {
                preferences.set(key, value)
                if (command("reload", track)) {
                    selectedTrack = track
                    navigate("Player")
                }
            } else showMessage("Enter a direct HTTPS link to an audio file.")
        }
    }

    private fun vote(track: Track, value: Int) {
        Work.ordered({ repository.vote(track, value) }) { result ->
            if (isDestroyed) return@ordered
            if (result.isSuccess) {
                showMessage(when (value) {
                    1 -> "Added to liked songs."
                    -1 -> "Hidden from recommendations."
                    else -> "Feedback removed."
                })
                loadFeed(refresh = true)
                if (controller != null) command("refresh")
            } else showMessage("Could not save your feedback.")
        }
    }

    private fun cloudSettings(body: LinearLayout) {
        if (cloud.connection.isNotBlank()) body.addView(design.text(cloud.connection, 14, palette.muted))
        val data = cloud.preferences
        val analytics = data.optBoolean("analytics")
        val live = data.optBoolean("share_now_playing")
        val notices = data.optBoolean("announcements", true)
        fun change(a: Boolean, l: Boolean, n: Boolean) {
            cloud.privacy(a, l, n) { result ->
                if (!isDestroyed) {
                    showMessage(if (result.isSuccess) "Privacy preferences saved."
                        else result.exceptionOrNull()?.message ?: "Unable to sync privacy settings.")
                    render(true)
                }
            }
        }
        option(body, "Listening analytics", "Send playback activity and listening history.", if (analytics) "On" else "Off") {
            if (analytics) change(false, false, notices)
            else confirm("Enable listening analytics?", "Ferrous Cloud will receive public catalog track activity and active status. This is optional, and you can disable it anytime.") {
                change(true, false, notices)
            }
        }
        if (analytics) option(body, "Share current song", "Let Ferrous administrators see public catalog songs you’re playing now.", if (live) "On" else "Off") {
            change(analytics, !live, notices)
        }
        option(body, "In-app announcements", "Show Ferrous messages and banners.", if (notices) "On" else "Off") {
            change(analytics, live, !notices)
        }
        body.addView(design.text("Appearance and player settings stay on this device.", 14, palette.muted))
        option(body, "Delete Cloud installation", "Remove personal server history and stop cloud analytics") {
            confirm("Delete Cloud installation?", "This removes personal server history and stops analytics. Anonymous aggregate counts may remain.") {
                cloud.clearHistory { if (!isDestroyed) showMessage(if (it.isSuccess) "Cloud installation deleted."
                    else it.exceptionOrNull()?.message ?: "Could not clear Cloud history.") }
            }
        }
    }

    private fun cloudNotice(body: LinearLayout, placement: String = "home") {
        val config = cloud.config
        val maintenance = config.optString("maintenance_message")
        if (maintenance.isNotBlank()) {
            body.addView(design.gap(12))
            body.addView(design.text(maintenance, 14, palette.accent))
        }
        if (cloud.updateAvailable || cloud.updateRequired) {
            body.addView(design.gap(12))
            body.addView(design.text(if (cloud.updateRequired) "Update recommended for Cloud compatibility" else "A Ferrous update is available", 17, palette.accent, weight = true))
            val link = config.optString("update_url")
            if (CloudContract.updateLink(link)) body.addView(design.button("View release") { external(link) })
            else body.addView(design.text("Check the official Ferrous release page for updates.", 14, palette.muted))
        }
        for (index in 0 until cloud.campaignFeed.length()) {
            cloud.campaignFeed.optJSONObject(index)?.takeIf { CloudContract.campaignPlacement(it, placement) }?.let { campaignCard(body, it) }
        }
    }

    private fun campaignCard(body: LinearLayout, item: JSONObject) {
        val id = item.optString("id")
        if (id.isBlank()) return
        body.addView(design.gap(13))
        val card = design.column().apply {
            background = design.shape(palette.panel, 15, palette.line)
            design.pad(this, 13, 10)
        }
        val artwork = item.optString("image_url", "")
        if (CloudContract.campaignArtwork(artwork)) {
            // Preserve portrait campaign posters rather than cutting them into a landscape crop.
            val image = design.art(artwork, 12).apply {
                contentDescription = "Campaign artwork"
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                maxHeight = dp(520)
                minimumHeight = dp(120)
            }
            card.addView(image, LinearLayout.LayoutParams(MATCH, WRAP))
            card.addView(design.gap(10))
        }
        card.addView(design.text(item.optString("category", "news").replaceFirstChar { it.uppercase() }, 12, palette.accent, weight = true))
        val row = design.row()
        row.addView(design.text(item.optString("title"), 17, weight = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(design.icon("minus", "Dismiss announcement", 40) {
            card.visibility = View.GONE
            cloud.interact(CloudContract.campaignRevision(item), true) { if (!isDestroyed && it.isFailure) showMessage("Could not dismiss. Try again.") }
        })
        card.addView(row)
        card.addView(design.text(item.optString("body"), 14, palette.muted))
        val link = item.optString("action_url")
        if (CloudContract.httpsLink(link) && (item.optString("category") != "update" || CloudContract.updateLink(link))) {
            card.addView(design.gap(8))
            card.addView(design.button(item.optString("action_label", "Learn more").take(40).ifBlank { "Learn more" }) { external(link) }, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        body.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private var packages: JSONObject? = null
    private var packageBusy = false
    private val packagePage = "Update packages"

    private fun managePackages(action: String) {
        if (packageBusy) return
        packageBusy = true
        Work.run({ repository.packageUpdates(action) }) { result ->
            packageBusy = false
            packages = result.getOrElse { JSONObject().put("message", it.toString()) }
            if (!isDestroyed && screen == "Settings" && subPage == packagePage) render(true)
        }
        if (action != "list") render(true)
    }

    private fun packageSettings(body: LinearLayout) {
        if (packages == null && !packageBusy) managePackages("list")
        val report = packages ?: JSONObject()
        val pending = report.optBoolean("pending")
        body.addView(design.text("Python " + report.optString("python"), 22, headline = true))
        body.addView(design.gap(8))
        body.addView(design.text("Ferrous checks PyPI for compatible Python packages. The runtime and native libraries update with the app.", 14, palette.muted))
        body.addView(design.gap(16))
        if (packageBusy) {
            body.addView(design.loading("Checking packages…"))
        } else {
            val summary = report.optString("message")
            if (summary.isNotBlank()) {
                body.addView(design.text(summary, 15, weight = true))
                body.addView(design.gap(12))
            }
            if (pending) {
                option(body, "Open app info", "After playback ends, tap Force stop and reopen Ferrous to finish verification.") {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            } else {
                body.addView(design.button("Check for updates", true) { managePackages("check") })
                body.addView(design.gap(8))
                body.addView(design.button("Update all") {
                    confirm("Update all compatible packages?", "Download Python code from PyPI and verify it before the next launch. New versions can affect playback. You can restore bundled packages here.") {
                        managePackages("update")
                    }
                })
            }
            if (report.optBoolean("changed")) {
                body.addView(design.gap(8))
                body.addView(design.button("Restore bundled packages") {
                    confirm("Restore original versions?", "Discard staged updates and use the versions shipped with Ferrous on the next launch.") { managePackages("restore") }
                })
            }
        }
        val rows = report.optJSONArray("rows") ?: return
        for (i in 0 until rows.length()) {
            val item = rows.getJSONObject(i)
            body.addView(design.gap(16))
            body.addView(design.text(item.getString("name") + "  ·  " + item.getString("version"), 15, weight = true))
            val status = item.optString("status")
            if (status.isNotBlank()) body.addView(design.text(status, 14, palette.muted))
        }
    }

    private val ai by lazy { AiClient(applicationContext) }
    private val aiPage = "AI recommendations"
    private var testingAi = false

    private fun aiChanged() {
        ++galleryGeneration
        galleryLoading = false
        nextGalleryRefresh = 0
        recommendations = emptyList()
        commandIfReady("refresh")
        if (screen == "Settings" && !isDestroyed) render(true)
    }

    private fun keyDialog() {
        val (alert, box) = dialog("API key · " + ai.provider.name)
        box.addView(design.text(ai.base, 12, palette.muted))
        box.addView(design.gap(10))
        val field = edit("Paste your API key", "").apply {
            setSingleLine(true)
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            design.pad(this, 12, 8)
            background = design.shape(palette.bg, 12, palette.line)
        }
        box.addView(field, LinearLayout.LayoutParams(MATCH, dp(50)))
        box.addView(design.gap(12))
        box.addView(design.button("Save encrypted key", true) {
            val value = field.text.toString().trim()
            if (value.isNotBlank()) {
                field.text.clear()
                alert.dismiss()
                ai.saveKey(value) { if (!isDestroyed) { showMessage(it); aiChanged() } }
            }
        })
        alert.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        alert.show()
    }

    private fun pickAiModel(value: String) {
        runCatching { ai.choose(value) }.onSuccess { aiChanged() }.onFailure { showMessage("Invalid model ID") }
    }

    private fun modelList(models: List<String>, start: Int = 0) {
        val page = models.drop(start).take(40)
        val choices = if (start + page.size < models.size) page + "More models →" else page
        actionDialog("Select a model", choices) { index ->
            if (index == page.size) modelList(models, start + page.size) else pickAiModel(page[index])
        }
    }

    private fun checkAi(list: Boolean) {
        if (testingAi) return
        testingAi = true
        render(true)
        ai.probe(list) { message, models ->
            testingAi = false
            if (!isDestroyed && screen == "Settings" && subPage == aiPage) {
                render(true)
                if (models.isNotEmpty()) modelList(models) else showMessage(message)
            }
        }
    }

    private fun aiSettings(body: LinearLayout) {
        val provider = ai.provider
        val blocked = saving || !preferences.enabled("personalized", true)
        val state = when {
            !ai.enabled -> "Local ranking"
            preferences.enabled("private_session") -> "Paused for private listening"
            saving -> "Paused by battery saver"
            blocked -> "Paused · Personalisation is off"
            else -> provider.name + " · " + ai.model
        }
        body.addView(design.text(state, 17, palette.accent, true))
        body.addView(design.gap(8))
        body.addView(design.text("Ferrous ranks songs locally first. AI can reorder the shortlist. Albums and your queue keep their order.", 14, palette.muted))
        body.addView(design.gap(15))
        option(body, "Provider", provider.name) {
            actionDialog("AI provider", AiRanking.providers.map { it.name }) { i ->
                ai.select(AiRanking.providers[i].name)
                aiChanged()
            }
        }
        if (provider.base.isBlank()) option(body, "Custom API base URL", ai.base.ifBlank { "OpenAI-compatible HTTPS endpoint" }) {
            inputDialog("HTTPS base URL", "https://example.com/v1", ai.base) { url ->
                runCatching { AiRanking.base(url) }.onSuccess { clean ->
                    if (clean != ai.base) confirm("Use this provider?", "Only use a trusted service. Changing this URL removes the previous custom key.\n$clean") {
                        ai.endpoint(clean)
                        aiChanged()
                    }
                }.onFailure { showMessage("Enter an HTTPS base URL without a query, password or fragment.") }
            }
        }
        if (ai.base.isBlank()) return
        option(body, "API key", if (ai.hasKey) "Encrypted on this device · Tap to replace" else "Add your own key") { keyDialog() }
        option(body, "Model", ai.model.ifBlank { "Choose a model or enter its ID" }) {
            val items = provider.models + "Enter custom model ID"
            actionDialog("Model", items) { i ->
                if (i == provider.models.size) inputDialog("Custom model ID", "Exact provider model ID", ai.model, ::pickAiModel)
                else pickAiModel(items[i])
            }
        }
        if (ai.hasKey && !testingAi) {
            option(body, "Fetch available models", "List models from this provider where supported.") { checkAi(true) }
            if (ai.ready) option(body, "Test connection", "Send sample songs and check the ranking response. API charges may apply.") { checkAi(false) }
        }
        if (testingAi) body.addView(design.loading("Contacting provider…"))
        if (ai.status.isNotBlank()) {
            body.addView(design.text(ai.status, 13, palette.muted))
            body.addView(design.gap(12))
        }
        option(body,"AI influence","${ai.influence}% AI · ${100-ai.influence}% local") {
            val levels = listOf(15,30,50,70)
            actionDialog("AI influence",levels.map { "$it%" }) { ai.configure("blend",levels[it]); aiChanged() }
        }
        option(body,"Daily request limit","${ai.used} of ${ai.cap} today · Last ranking ${ai.latency} ms") {
            val limits = listOf(10,25,50,100,250)
            actionDialog("Daily request limit",limits.map { it.toString() }) { ai.configure("daily",limits[it]); aiChanged() }
        }
        val notice = "When enabled, Ferrous sends song titles and artists from up to 16 candidates, 6 likes, 5 recent plays and the current song to ${ai.base}. Local files and audio are excluded. Your provider may charge per request."
        option(body, "Use AI ranking", "Requires an API key and model. Changes to either turn AI off.", if (ai.enabled) "On" else "Off") {
            when {
                ai.enabled -> { ai.toggle("enabled",false); aiChanged() }
                !ai.ready -> showMessage("Add your provider key and choose a model first.")
                else -> confirm("Enable AI ranking?", notice) { ai.toggle("enabled",true); aiChanged() }
            }
        }
        option(body, "Home and Discover", "Personalise Made for you", if (ai.home) "On" else "Off") {
            ai.toggle("home", !ai.home); aiChanged()
        }
        option(body, "Play Next", "Refine automatic suggestions", if (ai.queue) "On" else "Off") {
            ai.toggle("queue", !ai.queue); aiChanged()
        }
        body.addView(design.text(notice, 12, palette.muted))
        body.addView(design.gap(14))
        if (ai.hasKey) option(body, "Remove API key", provider.name) {
            confirm("Remove saved key?", "AI ranking will turn off.") { ai.forget(); aiChanged() }
        }
    }

    private fun wrapped() {
        val (picker, choices) = dialog("Wrapped")
        val now = java.time.ZonedDateTime.now()
        val today = now.toLocalDate()
        val monday = today.minusDays(today.dayOfWeek.value.toLong() - 1)
        val month = today.withDayOfMonth(1)
        fun period(label: String, start: java.time.LocalDate, end: java.time.LocalDate) {
            val dates = if (start == end.minusDays(1)) start.toString() else "$start – ${end.minusDays(1)}"
            option(choices, label, dates) {
                picker.dismiss()
                Work.run({ repository.wrapped(start.atStartOfDay(now.zone).toEpochSecond(),
                    end.atStartOfDay(now.zone).toEpochSecond()) }) { result ->
                    if (isDestroyed || isFinishing) return@run
                    val data = result.getOrNull() ?: return@run showMessage("Listening history unavailable")
                    val (sheet, box) = dialog(label)
                    val plays = data.optInt("plays")
                    box.addView(design.text(dates, 14, palette.muted))
                    box.addView(design.text("${data.optLong("minutes")} min · $plays listening events", 18, weight = true))
                    val artists = data.getJSONArray("artists")
                    if (plays == 0) box.addView(design.text("No saved plays for these dates.", 15))
                    else box.addView(design.text(List(artists.length()) { artists.getString(it) }.joinToString(" · "), 15, palette.accent))
                    val tracks = Track.list(data.optJSONArray("top"))
                    if (tracks.isNotEmpty()) option(box, "Most played", tracks.first().title) {
                        sheet.dismiss()
                        showDetail(Detail(label, tracks.first().art, tracks))
                    }
                    box.addView(design.text("Based on up to 3,000 recent events on this device.", 12, palette.muted))
                    sheet.show()
                }
            }
        }
        period("Today’s Wrapped", today, today.plusDays(1))
        period("Last week’s Wrapped", monday.minusWeeks(1), monday)
        period("Last month’s Wrapped", month.minusMonths(1), month)
        picker.show()
    }

    private fun listeningRecap() {
        Work.run({ repository.recap() }) { result ->
            if (isDestroyed) return@run
            val data = result.getOrNull() ?: return@run showMessage("Listening history unavailable")
            val (alert,box) = dialog("Your listening")
            box.addView(design.text("${data.optLong("minutes")} min · ${data.optInt("plays")} listening events",16,weight=true))
            val names = data.getJSONArray("artists")
            box.addView(design.text(List(names.length()){names.getString(it)}.joinToString("  ·  "),14,palette.accent))
            box.addView(design.gap(15))
            val recent = library.recent.map { it.id }.toSet()
            for ((name,songs) in listOf("Most played" to Track.list(data.optJSONArray("top")),
                    "Forgotten favourites" to Track.list(data.optJSONArray("revisit")),
                    "Fresh discoveries" to suggestions().filterNot { it.id in recent }.take(30))) {
                option(box,name,"${songs.size} songs") {
                    if (songs.isEmpty()) showMessage("More listening history needed")
                    else { alert.dismiss(); showDetail(Detail(name,songs.first().art,songs)) }
                }
            }
            alert.show()
        }
    }

    private fun backupPicker(export: Boolean) {
        val intent = Intent(if (export) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(if(export) "application/octet-stream" else "*/*")
        if (export) intent.putExtra(Intent.EXTRA_TITLE,"Ferrous-library.frb")
        startActivityForResult(intent,if(export) 701 else 702)
    }

    private fun backupPassword(uri:Uri,export:Boolean) {
        val (alert,box) = dialog(if(export) "Encrypt library" else "Restore library")
        box.addView(design.text(if(export) "Remember this password. It cannot be recovered." else
            "Merge history and likes. Existing playlist names and feedback take priority.",14,palette.muted))
        val field = edit("Password · 10+ characters").apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        box.addView(field)
        box.addView(design.button(if(export) "Save backup" else "Merge backup",true) {
            val pass = field.text.toString()
            if (pass.length < 10) { field.error = "Use at least 10 characters"; return@button }
            field.text.clear()
            alert.dismiss()
            Work.ordered({
                val playlists = localPlaylists()
                if (export) {
                    val lists = JSONObject()
                    playlists.forEach { (name,songs) ->
                        lists.put(name,JSONArray(songs.filter { it.provider in listOf("youtube","spotify","demo") }.map(Track::toJson)))
                    }
                    val bytes=BackupCipher.pack(pass,repository.backup().put("lists",lists).put("schema",1).toString())
                    requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { it.write(bytes) }
                } else {
                    val bytes=requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                        val out=java.io.ByteArrayOutputStream()
                        val block=ByteArray(16384)
                        while(true) {
                            val n=input.read(block)
                            if (n<0) break
                            require(out.size()+n<=32000000)
                            out.write(block,0,n)
                        }
                        out.toByteArray()
                    }
                    val data=JSONObject(BackupCipher.unpack(pass,bytes))
                    require(data.getInt("schema")==1)
                    val lists=data.getJSONObject("lists")
                    lists.keys().forEach { name ->
                        val tracks=Track.list(lists.getJSONArray(name))
                        require(tracks.all { it.provider in listOf("youtube","spotify","demo") })
                        if (name !in playlists) playlists[name]=tracks
                    }
                    repository.restore(data)
                    savePlaylists(playlists)
                }
                Unit
            }) { result ->
                if (!isDestroyed) {
                    if (result.isSuccess) {
                        if (!export) { loadFeed(refresh=true); aiChanged() }
                        showMessage(if (export) "Encrypted backup saved" else "Library restored")
                    } else showMessage(if(export) "Backup failed. Check available space and file access." else "Check password and backup file.")
                }
            }
        })
        alert.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        alert.show()
    }

    private fun settings(body: LinearLayout) {
        if (AboutDeveloper.intercept(this, body, subPage)) return
        heading(body, subPage.ifBlank { "Settings" })
        when (subPage) {
            "" -> {
                option(body, "Ferrous Cloud", "Privacy, announcements and device settings") { openSetting("Ferrous Cloud") }
                option(body, "Announcements", "Updates and messages from Ferrous") { openSetting("Announcements") }
                option(body, "Now Playing", "Lyric size, auto-scroll and playback messages") { openSetting("Now Playing") }
                option(body, "Appearance", "Theme and typography") { openSetting("Appearance") }
                settingToggle(body,"Private listening","Pause new history, session saving, cloud listening analytics and automatic AI requests.","private_session",false) { aiChanged() }
                option(body, aiPage, if (ai.enabled) ai.provider.name + " · " + ai.model else "Providers, models and Play Next") { openSetting(aiPage) }
                option(body, "Personalisation", "Listening signals, discovery and hidden tracks") { openSetting("Personalisation") }
                option(body,"Streaming diagnostics",PlaybackView.diagnostics) {
                    val media = controller
                    val detail = listOfNotNull(PlaybackView.track?.title,PlaybackView.track?.youtubeId,PlaybackView.streamEngine,
                        PlaybackView.details?.toString(),PlaybackView.diagnostics,"Buffered · ${media?.totalBufferedDuration ?: 0} ms",PlaybackView.error).joinToString("\n")
                    confirm("Copy playback details?",detail) {
                        getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Ferrous",detail))
                    }
                }
                option(body, "Playback and audio", "Audio studio, autoplay and offline music") { openSetting("Playback and audio") }
                settingToggle(body, "Battery saver", "OLED black, reduced motion and a 60 Hz target. Pause queue preloading and let the screen sleep.", "battery_saver", false) {
                    cancelSelectionWarmup()
                    setDesign()
                    refreshDisplay()
                    aiChanged()
                }
                option(body, "Display and screen", "Refresh rate, motion and screen wake") { openSetting("Display and screen") }
                option(body,"Backup and restore","Encrypted library, history and playlists") {
                    actionDialog("Catalog songs and playlists only · No audio or API keys",listOf("Create encrypted backup","Restore and merge")) { backupPicker(it==0) }
                }
                option(body, packagePage, "Check versions, update Python libraries and restore originals") { packages = null; openSetting(packagePage) }
                option(body, "About Ferrous", "Version and developer links") { openSetting("About Ferrous") }
            }
            aiPage -> aiSettings(body)
            packagePage -> packageSettings(body)
            "Ferrous Cloud" -> cloudSettings(body)
            "Announcements" -> {
                if (cloud.campaignFeed.length() == 0) {
                    body.addView(design.text(cloud.connection.ifBlank { "No announcements right now." }, 14, palette.muted))
                }
                for (index in 0 until cloud.campaignFeed.length()) {
                    cloud.campaignFeed.optJSONObject(index)?.let { campaignCard(body, it) }
                }
            }
            "Now Playing" -> {
                settingChoice(body, "Cover size", "player_cover_size", "standard",
                    listOf("compact" to "Compact", "standard" to "Standard", "large" to "Large"))
                settingChoice(body, "Artwork framing", "player_crop", "fill", listOf("fill" to "Fill", "fit" to "Show full image"))
                settingChoice(body, "Player title font", "player_type", "geist",
                    listOf("geist" to "Geist", "manrope" to "Manrope", "serif" to "Display font",
                        "system" to "Android Sans", "interface" to "Interface font", "mono" to "Monospace"))
                settingChoice(body, "Playback button size", "transport_size", "standard",
                    listOf("standard" to "Standard", "large" to "Large"))
                settingToggle(body, "Artist cards", "Show artist information beneath the controls.", "player_artists", true)
                settingToggle(body, "Mini-player artwork", "Show the album cover on the mini-player.", "mini_art", true)
                settingToggle(body, "Follow synced lyrics", "Scroll to the current line as the track plays.",
                    "lyrics_follow", true)
                settingChoice(body, "Lyrics text size", "lyrics_size", "22",
                    listOf("19" to "Compact", "22" to "Standard", "27" to "Large"))
                settingToggle(body, "Playback messages", "Show loading and listening messages under the transport controls.",
                    "player_moment", true)
            }
            "Appearance" -> {
                settingChoice(body, "Colour theme", "theme", "dark", listOf("dark" to "Charcoal", "oled" to "OLED Black", "midnight" to "Midnight Blue",
                        "forest" to "Forest", "plum" to "Plum", "light" to "Parchment", "mist" to "Glacier", "system" to "Follow system"))
                settingChoice(body, "Display typography", "type", "instrument",
                    listOf("instrument" to "Instrument Serif", "fraunces" to "Fraunces", "manrope" to "Manrope",
                        "geist" to "Geist", "system" to "Android Sans", "condensed" to "Android Condensed"))
                settingChoice(body, "Interface font", "interface_font", "geist",
                    listOf("geist" to "Geist", "manrope" to "Manrope", "system" to "Android Sans",
                        "condensed" to "Android Condensed", "serif" to "Android Serif", "mono" to "Monospace"))
                settingChoice(body, "Text size", "font_scale", "1.15",
                    listOf("0.9" to "Small", "1.0" to "Standard", "1.15" to "Large"))
                settingChoice(body, "Shelf cover size", "shelf_size", "standard",
                    listOf("compact" to "Compact", "standard" to "Standard", "large" to "Large"))
                settingToggle(body, "Navigation labels", "Show labels next to navigation icons.", "nav_labels", true)
                settingChoice(body, "Accent colour", "accent", "lavender",
                    listOf("copper" to "Copper", "ice" to "Ice blue", "olive" to "Olive", "rose" to "Rose",
                        "lavender" to "Lavender", "mint" to "Mint", "gold" to "Gold"))
                settingToggle(body, "Artwork colours", "Tint Now Playing with colours from the cover.", "art_colours", true)
                settingChoice(body, "Cover corners", "cover_corners", "round", listOf("round" to "Rounded", "soft" to "Soft", "square" to "Square"))
                settingToggle(body, "Mini-player progress", "Show a thin progress bar above the navigation tabs.", "mini_progress", true)
            }
            "Personalisation" -> {
                option(body, "Listening profile", "Edit your name, music styles and artists") { openProfile() }
                settingToggle(body, "Learn from listening", "Use play, skip and replay data to rank music. History stays on this device.",
                    "personalized", true) { loadFeed(); aiChanged() }
                settingChoice(body, "Discovery balance", "exploration", "0.3",
                    listOf("0.1" to "More familiar", "0.3" to "Balanced", "0.8" to "More discovery"))
                option(body, "Hidden songs", "${library.hidden.size} tracks") { openSetting("Hidden songs") }
                option(body, "Clear listening history", "Remove plays, likes and hidden-song preferences") {
                    confirm("Clear listening history?", "This resets your taste profile, liked songs, and hidden tracks.") {
                        Work.ordered({ repository.reset() }) { result ->
                            if (!isDestroyed && result.isSuccess) {
                                showMessage("Listening history cleared.")
                                library = library.copy(recent = emptyList(), liked = emptyList(), hidden = emptyList())
                                render(true)
                                loadFeed(refresh = true)
                                commandIfReady("refresh")
                            } else if (!isDestroyed) showMessage("Could not clear listening history.")
                        }
                    }
                }
            }
            "Hidden songs" -> {
                if (library.hidden.isEmpty()) body.addView(design.text("No hidden songs.", 14, palette.muted))
                library.hidden.forEach { trackRow(body, it) { vote(it, 0) } }
            }
            "Playback and audio" -> {
                option(body, "Audio studio", "Equalizer, bass, volume, speed and sleep timer", "settings") {
                    openSound("Settings")
                }
                settingToggle(body, "Autoplay", "Choose a fresh track when your queue ends.", "autoplay", true) { commandIfReady("refresh") }
                body.addView(design.text("Streaming engine", 15, palette.ink, true))
                body.addView(design.text("Wave Streamer · Best available audio", 13, palette.muted))
                body.addView(design.gap(12))
                settingChoice(body, "Prepare upcoming songs", "wave_prefetch", "auto",
                    listOf("auto" to "Full queue on unmetered networks", "next" to "Next song intro only", "off" to "Off"))
                body.addView(design.text("Wave caches up to 192 MB. On metered networks, it prepares only the first 512 KB of the next song. Data Saver pauses preloading on metered networks.", 13, palette.muted))
                body.addView(design.gap(12))
                option(body, "Clear audio cache", "Keep downloads, likes and listening history.", "settings") {
                    confirm("Clear audio cache?", "Upcoming songs may need to load again.") {
                        Work.run({ WaveBuffer.clear(applicationContext) }) {
                            if (!isDestroyed) showMessage(if (it.isSuccess) "Audio cache cleared." else "Audio cache unavailable.")
                        }
                    }
                }
                option(body, "Starter tracks", "Six bundled tracks for offline playback", "play") {
                    showDetail(Detail("Starter tracks", "art/ember.jpg", repository.starter))
                }
                option(body, "Import audio files", "Choose music from your device", "plus") { chooseFiles() }
            }
            "Display and screen" -> {
                settingToggle(body, "High refresh rate", "Request up to 120 Hz on supported displays.", "smooth", true, ::refreshDisplay)
                settingToggle(body, "Reduce motion", "Skip the animated intro and keep loading indicators still.", "reduced", false, ::setDesign)
                settingToggle(body, "Keep screen on", "Keep the display awake while Now Playing is open.", "awake", false)
            }
            "About Ferrous" -> {
                val brand = ImageView(this).apply {
                    setImageResource(R.drawable.brand)
                    background = design.shape(palette.panel2, 19)
                    clipToOutline = true
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                body.addView(brand, LinearLayout.LayoutParams(dp(91), dp(91)))
                body.addView(design.gap(17))
                body.addView(design.text("Ferrous ${CloudContract.version}", 27, headline = true))
                body.addView(design.gap(7))
                body.addView(design.text("Developed by Sujal Wagholikar", 15, palette.muted))
                body.addView(design.gap(13))
                option(body, "Instagram", "@sujalwagholikar", "link") { external("https://www.instagram.com/sujalwagholikar/") }
                option(body, "GitHub", "sujalwagholikar", "link") { external("https://github.com/sujalwagholikar") }
                option(body, "Credits", "Artwork, fonts and data providers") { openSetting("Credits") }
            }
            "Credits" -> {
                body.addView(design.text("Starter photography by Unsplash contributors. Ferrous bundles original starter audio and the supplied logo and launch animation.", 15, palette.muted))
                body.addView(design.gap(15))
                body.addView(design.text("Geist, Manrope, Fraunces and Instrument Serif are distributed under the SIL Open Font License.", 15, palette.muted))
                body.addView(design.gap(15))
                body.addView(design.text("SpotifyScraper supplies catalog metadata and artwork. YouTube Music provides lyrics and fills catalog gaps. Wave Streamer prepares and buffers audio on your device.", 15, palette.muted))
            }
        }
    }

    // Python package management
    private fun openSetting(page: String) {
        subPage = page
        render()
    }

    private fun option(body: LinearLayout, title: String, description: String,
                       ending: String = "chevron", action: () -> Unit) {
        val row = design.row()
        design.pad(row, 13, 12)
        val info = design.column()
        info.addView(design.text(title, 15, weight = true))
        if (description.isNotBlank()) {
            info.addView(design.gap(4))
            info.addView(design.text(description, 12, palette.muted))
        }
        row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (ending in listOf("On", "Off")) {
            val on = ending == "On"
            row.addView(design.text(ending, 12, if (on) palette.accent else palette.muted, true).apply {
                background = design.shape(palette.panel2, 15)
                design.pad(this, 10, 6)
            })
        } else row.addView(Glyph(this, ending, palette.muted), LinearLayout.LayoutParams(dp(18), dp(18)))
        row.background = design.shape(palette.panel, 12)
        design.tap(row, 12, action)
        body.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        body.addView(design.gap(7))
    }

    private fun settingToggle(body: LinearLayout, title: String, description: String,
                              key: String, fallback: Boolean, changed: () -> Unit = {}) {
        val value = preferences.enabled(key, fallback)
        option(body, title, description, if (value) "On" else "Off") {
            preferences.set(key, !value)
            changed()
            render(true)
        }
    }

    private fun settingChoice(body: LinearLayout, title: String, key: String, fallback: String,
                              choices: List<Pair<String, String>>) {
        val current = preferences.value(key, fallback)
        val label = choices.firstOrNull { it.first == current }?.second.orEmpty()
        option(body, title, label) {
            actionDialog(title, choices.map { it.second }) { index ->
                preferences.set(key, choices[index].first)
                if (key in listOf("theme", "type", "accent", "interface_font", "font_scale")) setDesign()
                if (key == "wave_prefetch") commandIfReady("refresh")
                if (key == "exploration") {
                    loadFeed()
                    commandIfReady("refresh")
                }
                render(true)
            }
        }
    }

    private fun commandIfReady(action: String) {
        if (controller?.isConnected == true) command(action)
    }

    private fun edit(hintText: String, initial: String = "") = EditText(this).apply {
        hint = hintText
        setText(initial)
        setTextColor(palette.ink)
        setHintTextColor(palette.muted)
        textSize = 15 * (preferences.value("font_scale", "1.15").toFloatOrNull()?.coerceIn(.9f, 1.15f) ?: 1.15f)
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(0, 0, 0, 0)
        inputType = InputType.TYPE_CLASS_TEXT
        typeface = design.typeface(preferences.value("interface_font", "geist"))
        setSelectAllOnFocus(false)
    }

    private fun dialog(title: String): Pair<AlertDialog, LinearLayout> {
        val content = design.column().apply {
            design.pad(this, 18, 16)
            background = design.shape(palette.panel, 20)
            addView(design.text(title, 34, headline = true))
            addView(design.gap(13))
        }
        val alert = AlertDialog.Builder(this).setView(content).create()
        alert.setOnShowListener {
            alert.window?.setBackgroundDrawableResource(android.R.color.transparent)
        }
        return alert to content
    }

    private fun actionDialog(title: String, actions: List<String>, choose: (Int) -> Unit) {
        val (alert, content) = dialog(title)
        val choices = design.column()
        actions.forEachIndexed { index, label ->
            option(choices, label, "") { alert.dismiss(); choose(index) }
        }
        if (actions.size >= 6) {
            content.addView(ScrollView(this).apply { addView(choices) },
                LinearLayout.LayoutParams(MATCH, dp((resources.configuration.screenHeightDp * .54f).toInt())))
        } else content.addView(choices)
        alert.show()
    }

    private fun inputDialog(title: String, placeholder: String, initial: String = "", submit: (String) -> Unit) {
        val (alert, content) = dialog(title)
        val field = edit(placeholder, initial).apply {
            setSingleLine(true)
            design.pad(this, 10, 7)
            background = design.shape(palette.bg, 10, palette.line)
        }
        content.addView(field, LinearLayout.LayoutParams(MATCH, dp(49)))
        content.addView(design.gap(12))
        val row = design.row().apply { gravity = Gravity.END }
        row.addView(design.button("Cancel") { alert.dismiss() })
        row.addView(design.gap(7))
        row.addView(design.button("Continue", true) {
            val value = field.text.toString().trim()
            if (value.isNotEmpty()) {
                alert.dismiss()
                submit(value)
            }
        })
        content.addView(row)
        alert.show()
    }

    private fun confirm(title: String, message: String, action: () -> Unit) {
        val (alert, content) = dialog(title)
        content.addView(design.text(message, 14, palette.muted))
        content.addView(design.gap(14))
        val row = design.row().apply { gravity = Gravity.END }
        row.addView(design.button("Cancel") { alert.dismiss() })
        row.addView(design.gap(8))
        row.addView(design.button("Confirm", true) { alert.dismiss(); action() })
        content.addView(row)
        alert.show()
    }

    private fun showMessage(text: String) {
        if (!isDestroyed) Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun external(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { showMessage("No app could open this link.") }
    }

    companion object {
        private const val IMPORT_COPY = 204
        private const val IMPORT_AUDIO = 201
        private const val IMPORT_OFFLINE = 203
        private const val IMPORT_LYRICS = 202
    }
}
