> Archived build notes through 1.22.0. For current downloads and build instructions, see the [main README](../README.md).

# Ferrous 1.21.0 • Wave Streamer

This ARM64 test APK updates Ferrous 1.20.0 (com.ferrous.music.studio, version code 35). The Ferrous catalog, listening profile and ranking algorithms are retained. The Wave 1.2.0 engine uses yt-dlp 2026.12.12 inside Python 3.12 and the ytmstream loopback relay. One Python session handles extraction and media requests per recording. Retry invalidates cached stream details. The player offers an external YouTube Music link for service denials. Resolution, HTTP headers and the remote audio request stay in Python. Media3 receives a loopback address and a representation-specific opaque cache key.

## Playback and audio

The default setting prepares the first 512 KiB of the next three queued songs, then fills the queue in order on unmetered networks. A single worker advances through a rolling window of up to 10 tracks or 144 MiB. A song with no reported length only gets an opening segment. On metered networks only one opening segment is scheduled. Restricted Data Saver mode pauses metered prefetch. The next recommendation is eligible when there is no explicit queue. Shuffle reuses its predicted selection. Play next overrides shuffle.

The foreground player buffers the current track progressively, up to eight minutes or a target of 12 MiB on unmetered connections. It falls back to a shorter forward buffer on metered connections. Streaming starts as soon as the player has enough data. The 350 ms setting is a buffer threshold, not a startup time guarantee. Pause, buffering, changing the queue or switching tracks can interrupt the prefetch worker. Matching and resolution can share in-flight work. Foreground playback can proceed without waiting for a full prefetch.

The audio cache uses a 192 MiB least-recently-used limit inside the app cache directory. Signed URLs stay in memory. The key incorporates the recording ID, format, size and media revision. The cache is temporary and does not provide offline listening. Settings > Playback and audio lets you choose the full queue, next intro only or no advance preparation, and clear cached audio independently of downloads.

## Building and tests

Use JDK 17, Android SDK 35 and Python 3.12. Run ./gradlew -PferrousArm64Only assembleDebug testDebugUnitTest. The provided APK uses cached Android wheels for the existing Ferrous catalog packages. A local rebuild uses a new debug signing key unless configured otherwise. No private signing material is included.

Run PYTHONPATH=app/src/main/python python -m unittest discover -s tests with the catalog dependencies installed. The tests include full-file and ranged transfers of the included ember.mp3 through the local HTTP relay with a simulated origin. Live host tests resolved both Z3Q8oUjKNm4 and QWomgoULLr4. Both audio requests returned HTTP 403 Site Unavailable. Live playback on the phone remains unverified. The app does not bypass sign-in requirements.

## Settings → Update packages

Check for updates queries the latest release of each supported distribution on PyPI. Update all repeats the check and installs available compatible pure Python wheels in private storage. The installer uses the embedded interpreter directly. It has no shell, pip command prompt, custom indexes or source builds. The six APK-managed entries include the installer dependency packaging, NumPy, pandas and the native runtime libraries. Android, Python and Media3 themselves require new builds.

Each downloaded wheel must pass HTTPS origin, SHA-256, path, size, metadata, Python compatibility and package dependency checks. PyPI supplies both the files and the expected hashes. This detects corruption but cannot guarantee publisher trust or future API compatibility. Unavailable packages remain unchanged. A dependency conflict blocks the batch. No listening data or account credentials are sent to PyPI.

After an update, use Open app info, force stop Ferrous and reopen it. Startup verifies stored files and imports before activating the batch. On failure the app falls back to bundled packages. Restore bundled packages schedules a reset on the next cold launch. Old files are cleaned during the next check. When changing the bundled wheels, refresh bundle_versions.py from the exact distribution metadata and change the private package directory version in MusicData.kt.

## Ferrous 1.18.0

Lyrics use one chosen size throughout the song. The active line uses colour and stays centred when following is enabled. The full player omits bracketed From credits. The Search album and artist tabs show covers, with matching artist portraits loaded for visible rows where available.

Long-press your Android home screen and open Widgets → Ferrous. Choose Mini player, Now playing, Up next, Album sleeve, Playback controls or Quick access. Controls use the active Ferrous session. With no session, open Ferrous to start listening. The widgets use playback events without periodic polling.

Settings → Battery saver switches to OLED black while preserving the selected theme, requests 60 Hz, reduces progress updates and motion, disables the automatic screen wake lock and stops speculative queue buffering. Manually requested downloads remain enabled.

Tap Download on a song or collection to queue a private offline copy in Library → Downloads. Wave audio uses the existing Python relay. Ferrous checks the audio header, size and complete response length before saving. Downloads require accessible audio and free storage. Keep Ferrous running until the item appears. Offline files survive audio cache clearing. Removing app data or uninstalling Ferrous removes them.

## Ferrous 1.19.0

Library now has a permanent Downloads card above the category tabs. The app reads committed track.json and audio pairs in private storage on a worker thread, including songs saved with 1.18.0. Downloads appear newest first. Play all, Shuffle and selecting a downloaded song build a queue of downloaded items. Keep the previous installation and install the update over it to retain downloaded songs. The temporary streaming cache is separate.

### Optional AI ranking

In Settings → AI recommendations select a provider and add your own API key. Select a preset, fetch models if the service offers GET /models, or enter the provider's exact model ID. Test connection checks a real chat completion with fictional song names. Turn on Use AI ranking to start automatic requests. Tests and ranking can incur charges. Check the provider's spending limits and data policy. The app never includes shared provider credentials.

Google Gemini, Groq, OpenRouter, OpenAI, Anthropic Claude, DeepSeek, Mistral, xAI Grok, Together AI, Cerebras, NVIDIA NIM and Fireworks AI have presets. Model names and plan access can change. The custom option expects an HTTPS base URL such as https://example.org/v1 and a Bearer token. It appends /chat/completions and expects choices[0].message.content. Use only trusted endpoints. Redirects are disabled. Keys are encrypted at rest using Android Keystore and associated with their base URL. Use Remove API key for each provider to erase its saved key. Provider or model changes turn automatic ranking off.

Home and Discover share the Made for you list. Play Next applies to automatic suggestions. Both controls are independent. Ferrous first ranks locally and keeps that result while AI runs in the background. AI receives public catalog song titles and artists for up to 16 candidates, the current catalog song, up to 6 likes and 5 recent songs. It returns indices. Missing picks retain their relative order. Malformed, repeated and out-of-range answers are rejected. Manual queues and album order are preserved. Battery saver or disabling personalisation pauses automatic AI requests. Matching results are cached in memory for ten minutes. A failed request triggers a one-minute cooldown.

## 1.20.0
Home offers manual continuation from a saved checkpoint. Checkpoints include the current track, position, queue and listening mode. Settings includes private listening, streaming diagnostics and AI weighting and request limits. Short-term preferences use confirmed listening and skip events, era, artist, tags and time of day. Downloads persist in private storage, with a foreground notification. On reopening the app interrupted items restart from the beginning. Pause and cancellation operate on the pending batch. Private listening does not anonymize playback network requests or remove previously stored history.

## 1.21.0
Includes 1.20.0. Use Library > Playlists > Your listening for statistics from retained events. Use Settings > Backup and restore to merge catalog playlists, retained listening events and catalog feedback. Keep the password safe. Local file references, direct sources, downloaded audio, keys, settings and queue are excluded. Existing named playlists take priority. Lyrics > Timing stores a per-song adjustment.

1.21 also adds a Wi-Fi start restriction for network downloads, best-effort artwork for newly saved songs and lyric caching when opening lyrics on a saved song. AI playlist creation sends a prompt and up to 16 catalog choices to the selected provider when explicitly requested. It saves up to 12 validated results. The provider may charge for this request.

## Phase 2 — 1.22.0 (based on 1.21.0)

The Android package ID is unchanged; version code is 36. Public bootstrap comes from `https://ferrous-backend-liard.vercel.app/api/v1/bootstrap?app_version=1.22.0`. The launch animation is retained; a native launch notice displays active promotions, news, maintenance and update information, with a bounded wait and cached offline fallback. No sign-in or automatic enrollment is needed. The server does not support cloud preference backup or campaign interaction tracking; preferences and dismissals are local. Cloud analytics are opt-in and use a Keystore-encrypted installation credential; existing legacy consent and queued events are not migrated. The update link opens only the official GitHub release page and never installs silently. Playback is independent of Cloud. This client sends public catalog playback start/completion/pause/skip events and presence; incremental progress, full background WorkManager delivery, and end-to-end live device verification are not included. The server's aggregate counters are not deleted by the installation deletion endpoint.

GitHub Actions builds a debug-signed ARM64 APK and runs JVM tests. A GitHub-hosted runner's debug signing key is not guaranteed to match a previous APK. For an in-place update use the original signing key through a secure signing process; never commit it.

Security packaging note: the unrelated Shahid video extractor in the vendored yt-dlp bundle is disabled because GitHub push protection detected embedded AWS credential-like values in the original. No push-protection override is used. YouTube Music extraction and the Wave engine are unchanged.
