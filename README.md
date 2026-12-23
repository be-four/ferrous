<p align="center">
  <a href="https://ferrous-music.vercel.app/#download"><img src="docs/media/ferrous.svg" alt="Ferrous — visit the website to download the Android music player" width="100%"></a>
</p>
<h2 align="center"><a href="https://ferrous-music.vercel.app/#download">Visit Ferrous &amp; download for Android ↗</a></h2>
<p align="center">
  <a href="https://pub-b4e24f88af5a4beea6c636971c684724.r2.dev/Ferrous-1.32.7-arm64.apk"><img alt="Download ARM64 APK 1.32.7" src="https://img.shields.io/badge/ARM64_APK-1.32.7-cbb4f6?style=for-the-badge&amp;logo=android&amp;logoColor=3DDC84"></a>
  <a href="https://github.com/be-four/ferrous/releases/tag/v1.32.7"><img alt="Ferrous 1.32.7 GitHub release" src="https://img.shields.io/badge/GitHub-1.32.7-ffd1b1?style=for-the-badge&amp;logo=github"></a>
  <a href="https://github.com/be-four/ferrous/actions/workflows/build-apk.yml"><img alt="Android build status" src="https://github.com/be-four/ferrous/actions/workflows/build-apk.yml/badge.svg?branch=main"></a>
</p>
<p align="center"><a href="https://ferrous-music.vercel.app/#listen">Try the web player</a> · <a href="#tour">Screens</a> · <a href="#playback">Playback</a> · <a href="#build">Build</a> · <a href="support.md">Help</a> · <a href="https://github.com/be-four/ferrous/issues">Issues</a></p>

**Ferrous is an independent Android music player.** Start a mix around a favourite artist, follow the lyrics as a song plays, or take a collection offline. Your library brings downloaded tracks, on-device audio, playlists and listening history together.

> **Which version should I use?** The website serves the developer-supplied **1.32.7 ARM64 APK** (Member Passes and playback restoration release). It is a separately signed build; Android may require a fresh install if you have an earlier differently signed app. The screenshots below show 1.30.0. The source on `main` builds from **1.25.0** with subsequent changes, including local Wrapped. The 1.30.0 tag records distribution of a prebuilt APK. Building that tag will produce a different app. The [1.32.7 restoration source and reconstruction scripts](release-source/1.32.7/BUILD.md) are published separately from the historical Gradle tree.

## Tour

### Find a starting point

<p align="center">
<a href="docs/media/home.webp"><img src="docs/media/home.webp" width="31%" alt="Home with listening recaps, a saved session and Daily Mixes"></a>
<a href="docs/media/albums.webp"><img src="docs/media/albums.webp" width="31%" alt="Albums, artist picks and After hours"></a>
<a href="docs/media/discover.webp"><img src="docs/media/discover.webp" width="31%" alt="Discover with Late Night, Focus, Energy and Ambient"></a>
</p>

**Home** picks up a saved session where you left it. Scroll down for albums and artist picks. In **Discover**, choose a mood such as Focus or Late Night, then pick a track from *Your next listen*. Tap any screenshot to inspect it at a larger size.

### From a search to an offline collection

<p align="center">
<a href="docs/media/search.webp"><img src="docs/media/search.webp" width="31%" alt="Search for Laavan by song, album or artist"></a>
<a href="docs/media/daily-mix.webp"><img src="docs/media/daily-mix.webp" width="31%" alt="Daily Mix 2 with Play and Download all actions"></a>
<a href="docs/media/library.webp"><img src="docs/media/library.webp" width="31%" alt="Library with downloads, playlists, likes and local audio"></a>
</p>

1. Search by **song, album or artist**. A Spotify link can help identify a recording. An audio link supplies a playable source directly.
2. Open a mix to see its track list. Play it in order, add a song to the queue or choose **Download all** for music you have permission to save.
3. Check **Library → Downloads** before going offline. **On device** lists local audio separately. A track that played recently may only be in temporary cache.

**Wrapped** is available from Home and Library. In this source tree, the recap uses the phone’s calendar for today, the previous Monday–Sunday week and the previous month. It counts up to 3,000 recent local events, leaving out skips, hidden songs and listens under two seconds. Open *Most played* to play those songs again.

### Assistant and listening controls

<p align="center">
<a href="docs/media/assistant.webp"><img src="docs/media/assistant.webp" width="39%" alt="Ferrous Assistant with playlist, soundtrack and sound prompts"></a>
<a href="docs/media/settings.webp"><img src="docs/media/settings.webp" width="39%" alt="Settings for the assistant, cloud, lyrics, themes and private listening"></a>
</p>

Try **“Make a playlist of KK and Shreya Ghoshal”**. Inspect the suggestions, tap a cover to play a result and review proposed changes before applying them. Use the Fe button to return to the assistant.

| Control | What changes |
| --- | --- |
| Ferrous Assistant | Select a model and decide whether to include listening context. Messages go to the selected service. |
| Private listening | Pauses new history, session saving, cloud listening analytics and automatic AI requests. Manual online actions can still send data. |
| Now Playing | Adjust lyric size and auto-scroll. Synchronized lyrics depend on available timing data. |
| Appearance | Choose a theme and typography. The screenshots use black surfaces with lavender controls. |
| Ferrous Cloud | Review device settings, announcements and analytics separately from assistant preferences. |

## Playback

![Playback routes from the queue through a saved file or the Wave Python relay to Media3 and audio output](docs/media/playback.svg)

**A song has two identities.** The library keeps the track and its metadata. A network stream has a separate, temporary address. Ferrous can resolve a fresh address without replacing the track in your playlist.

| Stage | Implementation in this repository |
| --- | --- |
| Select | [PlayQueue](app/src/main/java/com/ferrous/music/PlayQueue.kt) manages order. [MusicData](app/src/main/java/com/ferrous/music/MusicData.kt) connects Android screens to catalog and local data. |
| Resolve | [OfflineAudio](app/src/main/java/com/ferrous/music/OfflineAudio.kt) handles saved audio. For online tracks, [Wave](app/src/main/python/wave_adapter.py) and [ytmstream](app/src/main/python/ytmstream) handle resolution and the local HTTP relay. Availability depends on the source. |
| Play | [PlaybackService](app/src/main/java/com/ferrous/music/PlaybackService.kt) runs Media3. [PlayerLyrics](app/src/main/java/com/ferrous/music/PlayerLyrics.kt) handles the lyrics view. |
| Prepare | [WavePlan](app/src/main/java/com/ferrous/music/WavePlan.kt) schedules opening segments of up to 512 KiB. The larger queue plan covers up to ten tracks, with a 144 MiB window and 192 MiB cache limit. |
| Remember | [Listening history](app/src/main/python/listening.py) stores local events and feedback. [SessionStore](app/src/main/java/com/ferrous/music/SessionStore.kt) keeps resume state. |

### How a recommendation reaches the queue

```mermaid
flowchart TD
  A[Plays and feedback] --> B[Local listening profile]
  B --> C[Rank candidates]
  D[Catalog matches] --> C
  C --> E{AI ranking enabled?}
  E -->|Yes| F[Provider ranking]
  E -->|No| G[Local order]
  F --> H[Play Next suggestions]
  G --> H
  H --> I[Choose a track]
  I --> J[Playback queue]
```

The [ranking client](app/src/main/java/com/ferrous/music/AiRanking.kt) and [assistant actions](app/src/main/java/com/ferrous/music/AssistantPlan.kt) have different jobs. Ranking orders candidates. Assistant actions translate a request into controls the player understands. The [website support endpoint](api/ferrous-support.js) uses the [Ferrous guide](support.md).

## Build

<p>
<a href="https://developer.android.com/media/media3"><img alt="Android Media3" src="https://img.shields.io/badge/Media3-1.5.1-202126?logo=android&amp;logoColor=3DDC84"></a>
<a href="https://kotlinlang.org/"><img alt="Kotlin JVM 17" src="https://img.shields.io/badge/Kotlin-JVM_17-202126?logo=kotlin"></a>
<a href="https://chaquo.com/chaquopy/"><img alt="Chaquopy Python 3.12" src="https://img.shields.io/badge/Chaquopy-Python_3.12-202126?logo=python"></a>
<a href="https://www.sqlite.org/"><img alt="SQLite" src="https://img.shields.io/badge/SQLite-local-202126?logo=sqlite"></a>
<a href="https://gradle.org/"><img alt="Gradle wrapper" src="https://img.shields.io/badge/Gradle-wrapper-202126?logo=gradle"></a>
</p>

Install **JDK 17**, **Android SDK 35**, **Build Tools 35.0.0** and **Python 3.12**. Set `ANDROID_HOME` to your SDK directory. See [Gradle configuration](app/build.gradle) for the pinned Python dependencies, minimum API 26 and supported ABIs.

```bash
git clone https://github.com/be-four/ferrous.git
cd ferrous
export FERROUS_PYTHON="$(command -v python3.12)"
bash gradlew --no-daemon -PferrousArm64Only testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Omit `-PferrousArm64Only` to include x86_64 for an emulator. Android requires matching signing keys for in-place updates. Back up your library before switching builds.

<details>
<summary><strong>Test the recap, website and release download</strong></summary>

With NumPy and pandas installed in the Python environment, run the recap test from the repository root. Use Node.js for the website tests.

```bash
PYTHONPATH=app/src/main/python python3.12 -m unittest discover -s tests -p 'test_wrapped.py'
node --test tests/*.test.cjs
```

Download the [APK](https://pub-b4e24f88af5a4beea6c636971c684724.r2.dev/Ferrous-1.32.7-arm64.apk). Its SHA-256 is `d27b1371918b827a9f6d2aad8ade94742796297138fb89a6c8a946131e85027d`. Compare with `sha256sum Ferrous-1.32.7-arm64.apk` before installing.

</details>

### Contributing

Include your Android version, app version, source type and the steps that reproduce the problem in a [bug report](https://github.com/be-four/ferrous/issues/new). Remove API keys, signed media URLs and private listening data from logs. For implementation history, see the [earlier engineering notes](docs/history.md), [control app](control/README.md) and [third-party notices](licenses).

---

**Ferrous** · Sujal Wagholikar, Vivaan S and Prasad Panday  
[Visit the website ↗](https://ferrous-music.vercel.app/) · [Download for Android](https://ferrous-music.vercel.app/#download) · [Releases](https://github.com/be-four/ferrous/releases)

### Project policies

[License](LICENSE) · [Third-party notices](NOTICE.md) · [Contributing](CONTRIBUTING.md) · [Code of conduct](CODE_OF_CONDUCT.md) · [Security](SECURITY.md) · [Changelog](CHANGELOG.md) · [Credits](AUTHORS.md)
