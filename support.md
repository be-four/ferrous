# Ferrous Support • Android 1.24.0

A practical reference for listeners and the Ferrous website assistant. Reviewed 21 December 2026 against Android version code 39. Menu names below are the English labels in this build. An arrow means “open the next item.” A slash between buttons means alternatives.

**Jump to** · [Setup](#fe-profile) · [Search](#fe-search) · [Playback](#fe-player) · [Lyrics](#fe-lyrics) · [Sound](#fe-sound) · [Downloads](#fe-downloads) · [Privacy](#fe-cloud) · [Appearance](#fe-appearance) · [Recommendations](#fe-ai) · [Backup](#fe-backup) · [Troubleshooting](#fe-issues)

<!-- Ferrous retrieval schema v1. Each numbered topic or subsection begins with a stable fe- anchor. Keep its JSON marker on one line. id is unique, path is the verified starting point, keys are search aliases. Table rows inherit the parent path. -->
<a id="fe-policy"></a>
## How to use this guide

<!-- fe {"id":"policy","path":"","keys":""} -->

Start with the listener’s goal. For a question about how something works, explain what happens and give a concrete example. For a navigation question, give the shortest complete path, the action and the visible result. For a problem, start with a reversible test and explain how to interpret it. Continue from what the listener already tried.

- **First identify the surface.** The Android app plays music. The website demonstrates the app, offers the installer and hosts Ferrous Support. Ferrous Cloud handles a separate set of services. The website chat cannot tap controls, see a phone’s queue, inspect files or change account settings.
- **Keep conversation natural.** “Hello” gets a greeting. A pasted URL by itself needs a question about intent. “Hello, my song won’t play” needs playback help. Match the user’s language, retaining the actual button labels.
- **Respect the version.** Ask for Settings → About Ferrous if the interface differs. Only claim features shipped in that build. A repository commit, a roadmap or an old update notice does not establish the latest downloadable release.
- **Protect the listener.** Never request an API key, backup password, token, complete diagnostic dump or private listening history. One short error message with personal details removed is usually enough. Explain data loss before deletion. Never use clearing app data or uninstalling as the first fix.
- **Keep operations private.** Use verified public availability when relevant. Never disclose request counts, identifiers, raw logs, internal service names, server timings, credentials or individual listeners’ activity. See section 17 for the public status format.

<a id="fe-routes"></a>
## Quick routes

<!-- fe {"id":"routes","path":"","keys":""} -->

| Goal | Start here | What to do |
|---|---|---|
| Get the app | [Ferrous website](https://ferrous-music.vercel.app/) | Choose Download for Android on a compatible phone. |
| Change name or music tastes | Settings → Personalisation → Listening profile | Edit the three setup screens and finish setup. |
| Resume an earlier session | Home → Continue listening | Select the saved session when available. |
| Find a specific recording | Search → Songs | Enter title and artist. Check the version before tapping. |
| Play a whole release | Search → Albums → album | Wait for the track list, then tap Play. |
| Choose the next track | Song options → Play next | Open Player → Queue to verify. |
| Keep music offline | Song options → Download song | Wait for completion in Library → Downloads. |
| Add local music | Library → On device → Import audio files | Choose readable audio in Android’s picker. |
| Correct late lyrics | Player → Lyrics → Timing | Choose Earlier by 100 ms or Earlier by 500 ms. |
| Adjust sound | Settings → Playback and audio → Audio studio | Set output, EQ, volume, speed or timer. |
| See charts | Trending icon → Ferrous Trending | Choose the period, then Refresh charts. |
| Change colours | Settings → Appearance | Pick Colour theme and Accent colour separately. |
| Stop recording a new session | Settings → Private listening | Enable before starting the session. |
| Protect the library | Settings → Backup and restore | Create an encrypted backup and keep the password. |
| Check playback problems | Settings → Streaming diagnostics | Read the current failure and buffered duration. |
| Check service availability | Website → Support → Check Cloud status | Read the status, measured period and time. |

<a id="fe-overview"></a>
## 1. What happens when you play music

<!-- fe {"id":"overview","path":"","keys":"how ferrous works entire app explain overview"} -->

Ferrous is an independent Android music player. It combines an online catalog, your own files, playlists, private offline copies and listening suggestions. You can listen without creating a Ferrous Cloud login or configuring an AI provider.

Imagine you search for a song, play the album, save one track and take a train with poor reception.

1. **Find the song.** Search retrieves information such as title, artwork, album and artists. A result is a catalog entry. It can appear even when a playable recording cannot be obtained.
2. **Select the source.** Ferrous first looks for a completed offline copy of that track. Next it checks for attached audio. Bundled tracks, local files and direct links can play from their own source. For a catalog item, Ferrous matches the recording to a playable source.
3. **Prepare playback.** For a matched online track, Wave Streamer resolves the media on the device. It prepares a temporary local connection for the Android player. The app can begin playing before the entire track has arrived.
4. **Listen and navigate.** The mini-player keeps the song available as you browse. Open the full player for artwork, lyrics, seeking, sound controls and the queue.
5. **Choose what follows.** An album or manually arranged queue supplies the order. Shuffle changes selection. Play next gives a specific track priority. If Autoplay is enabled, Ferrous can suggest another song when the queue ends.
6. **Save for the journey.** Choose Download song and verify that the completed track appears under Library → Downloads. Play it from that list offline. The next album tracks still need a usable source unless you saved those too.
7. **Return later.** Depending on privacy settings and available history, Home may offer a saved listening session and recommendations. Closing the website chat does not control playback on the phone.

<a id="fe-wave"></a>
### Technical explanation when requested

<!-- fe {"id":"wave","path":"","keys":"wave streamer engine relay resolver audio source yt-dlp python playback architecture"} -->

The Android interface is written in Kotlin. Android Media3 handles playback. Embedded Python 3.12 supports catalog and stream preparation. SpotifyScraper supplies catalog metadata and artwork. YouTube Music contributes recording matches, lyrics and catalog coverage. The documented Wave Streamer 1.2.0 path uses yt-dlp and an on-device loopback relay. Python handles resolution and remote media requests. Media3 reads from the local relay and starts playback once enough audio is buffered, before the entire file arrives. Retry can invalidate earlier matching and stream details.

A successful catalog lookup, a successful audio match and a successful audio transfer are separate events. A service can deny an audio request after search has returned the right cover and title. Ferrous Cloud provides configuration, announcements, aggregate charts and optional analytics. It does not deliver the song audio. An online Cloud check cannot guarantee that a particular recording plays.

<a id="fe-setup"></a>
## 2. Installation, updates and first launch

<!-- fe {"id":"setup","path":"","keys":""} -->

<a id="fe-compatibility"></a>
### Compatibility

<!-- fe {"id":"compatibility","path":"Settings → About Ferrous","keys":"android version arm64 windows ios system requirements apk"} -->

- The reviewed download is the Android ARM64 1.24.0 test APK. The Android minimum is API 26, Android 8.0. The advertised APK requires a compatible 64-bit ARM Android system. Processor branding alone does not establish the installed operating system’s supported ABIs.
- Application ID is `com.ferrous.music.studio`. Version code is 39. The reviewed source targets Android API 34. Do not confuse target SDK with the minimum OS.
- Do not promise another platform, release date, store listing or architecture based on this Android guide.

<a id="fe-access"></a>
### Sign-in and pricing

<!-- fe {"id":"access","path":"","keys":"premium subscription login account password pricing ads advertisements"} -->

**Listening access.** The Ferrous website describes ad-free listening. There is no documented Ferrous Premium purchase or ad-removal step in this Android build. Optional third-party AI recommendation providers can charge for requests. Do not imply every external service is free.

**Account sign-in.** Ferrous listening needs no Ferrous account or login password. There is no documented Ferrous login reset flow. If a password prompt appears, ask which screen shows it, never for the password. Only if it is Restore library, the original encrypted backup needs its own password. Support cannot recover it. If the original library is still available, Settings → Backup and restore → Create encrypted backup can save a new file with a new password. Keep the old file intact. A new backup cannot unlock it.

<a id="fe-install"></a>
### Install or upgrade

<!-- fe {"id":"install","path":"Website → Download for Android","keys":"apk installation upgrade signature problem"} -->

1. Open the official Ferrous website on the phone. Tap Download for Android and wait for the APK to finish downloading.
2. Open the APK from the browser download list or Android’s Downloads folder. Check that the file came from the intended Ferrous download. Follow Android’s installer prompts. Stop if the source is unfamiliar or Android reports a security problem.
3. For an existing installation, prefer an in-place update. Android checks package identity, signing certificate and version compatibility. A separately signed test build can fail to replace an existing one even when both say Ferrous.
4. Open Ferrous, then check Settings → About Ferrous. Confirm that your playlists and completed downloads are present before deleting any previous backup.
5. If installation fails, check free space, download completeness, system architecture, OS version and whether an existing build has a different signature. Ask for the installer’s exact wording. Do not advise deleting the installed app to resolve a signature conflict without explaining the losses.

**Three different updates.** Installing an APK changes the Android app. Settings → Update packages changes eligible Python libraries. Cloud notices can announce a release or change availability. A notice alone does not install software.

<a id="fe-startup"></a>
### Startup and privacy choices

<!-- fe {"id":"startup","path":"Settings → Ferrous Cloud","keys":"first launch analytics consent"} -->

The intro runs while the app prepares its local data and checks for available notices. Previously completed profiles can return to Home or a requested widget destination. A saved notice may be available when offline. An empty notice list is normal.

When **Help improve Ferrous** appears, review **Share listening analytics with Ferrous Cloud**. In this build the box starts checked. Continue applies the selected choice. Use Not now to decline at that point. Sharing the current song is separately controlled. You can review these choices later under Settings → Ferrous Cloud. If saving fails, retry there after reconnecting.

<a id="fe-profile"></a>
### Listening profile

<!-- fe {"id":"profile","path":"Settings → Personalisation → Listening profile","keys":"onboarding change name genres artist setup"} -->

| Screen | Action | Effect |
|---|---|---|
| Your profile | Enter a first name, up to 32 characters. Tap Continue. | Home uses it in the greeting. This is not a username or login. |
| Your music | Select up to five styles. Tap a selected style again to deselect it. Continue. | Helps shape early mixes before you have a long history. |
| Your artists | Use Search an artist or tap + to select. Tap an already selected artist to remove it. If eight are selected, remove one before adding another. Choose up to eight. Tap Finish setup. | Selected artists help guide early suggestions. You can finish without adding artists. |

Available styles include Hindi film, Indie, Pop, Hip-hop, Rock, Acoustic, Electronic, R&B, Classical, Punjabi, Tamil and Marathi. Suggestions can vary with region and selected styles. If artist search is unavailable, use suggested artists or finish and return later. Back returns to the previous setup step.

To revise the profile, go to Settings → Personalisation → Listening profile. Finish setup to save. Ferrous refreshes recommendations, so the previous gallery may briefly disappear. This does not require a new installation.

<a id="fe-navigation"></a>
## 3. Getting around

<!-- fe {"id":"navigation","path":"Bottom tabs","keys":"back navigation"} -->

The bottom tabs are **Home**, **Discover**, **Search** and **Library**. Settings and Ferrous Trending are reached through their top-bar icons where shown. If navigation labels are hidden, enable Settings → Appearance → Navigation labels. Use the mini-player to reach the full player without leaving the current song.

Android Back depends on what is open. In Lyrics it can return to artwork. In a settings subsection it returns to its parent. Hidden songs returns to Personalisation and Credits returns to About Ferrous. Trending returns to the previous screen. Back from a main section generally returns toward Home.

<a id="fe-home"></a>
### Home

<!-- fe {"id":"home","path":"Home","keys":"daily mixes refresh resume continue listening"} -->

- **Greeting and Continue listening.** The greeting uses the saved name. A saved checkpoint can include track, position, listening mode and queue. Tap the session to resume. A checkpoint does not contain an offline copy.
- **Building your personalised gallery…** means rankings and available content are being prepared. Home has a ten-minute refresh interval while the relevant view is active. Results depend on connectivity, catalog availability and listening history. A refresh need not replace every song.
- **Daily mixes** group tracks into playable collections. Open a mix, inspect the songs and select a track or Play. A mix is a selection of songs, not an automatically downloaded playlist.
- **Recently played**, **Made for you**, **Albums**, **Artist picks**, **From your likes** and other shelves appear when data is available. Swipe horizontally to browse. See all opens the larger collection where offered.
- Themed sections may include Hindi film favourites, Soundtrack favourites, Indie & acoustic, After hours, High energy and More to explore. New users may see general suggestions first.
- **The music catalog couldn’t load** or **Showing saved songs** means fresh online results may be missing. Try Refresh, then Search for one familiar song. For immediate offline playback use Library → Downloads or Starter tracks.

<a id="fe-discover"></a>
### Discover

<!-- fe {"id":"discover","path":"Discover","keys":"moods"} -->

Open Discover for suggestions without a specific title. Choose a mood such as Late Night, Focus, Energy or Ambient. Explore Your next listen or Explore online. Shortcuts may include Hindi film songs, Indie India, Jazz piano and Electronic. Selecting a discovery shortcut can lead to a search. Open the actual song to play it.

<a id="fe-search"></a>
### Search and links

<!-- fe {"id":"search","path":"Search","keys":"spotify link direct https audio"} -->

| Type | How to use it | If the result looks wrong |
|---|---|---|
| Songs | Enter a title, artist or both and submit. Tap the recording. | Add the film, album, singer or version. Check for a cover, remix or live version. |
| Albums | Switch to Albums and open the release. | Allow the track list to load. Similar releases can contain different recordings. |
| Artists | Switch to Artists and select the matching profile. | Check the artist’s releases. Images and biographies may load later or be absent. |
| Spotify link | Search → Spotify link → paste a public track, album, artist or playlist link. | Private or inaccessible links can fail. Try a public link or search manually. This does not import a signed-in account. |
| Audio link | Search → Audio link → enter a direct HTTPS audio address. | A webpage, playlist page or login screen is not a direct audio file. Expiring links may stop working. Do not share signed links in chat. |

**No online matches** means the query returned no results. Change the spelling or search with fewer words. **Online search is unavailable** indicates a retrieval problem. Check the connection before changing the query. Local music may still play.

<a id="fe-album"></a>
### Albums, artists and collections

<!-- fe {"id":"album","path":"Search → Albums or Artists","keys":"album release artist profile"} -->

Open an album from Home, Search or an artist page. Wait for Loading album tracks to finish. Play starts the collection. Selecting a track starts at that choice. Download all queues available recordings. **Download available** or **Showing available album tracks** means the collection may be incomplete. Check the saved count before travelling.

In the full player use Artist or an artist card. With multiple credits, choose the person you want. Profiles can show artwork, a description, monthly figures, releases and tracks when available. A missing image does not establish a playback fault. Artist profile figures and Ferrous Trending count different things.

<a id="fe-player-root"></a>
## 4. Player, song actions and queue

<!-- fe {"id":"player-root","path":"","keys":""} -->

<a id="fe-player"></a>
### Mini-player and full player

<!-- fe {"id":"player","path":"Mini-player → Player","keys":"buttons share format seek repeat controls"} -->

Tap a track to start playback. The mini-player appears when there is a current or pending track. Tap its main area to expand it. Use its play/pause and next controls while browsing. “Opening audio…” means preparation is in progress. “Playback failed” means open Player for the error and recovery options. If the mini-player is missing, select a song first.

| Full player control | Use and expected result |
|---|---|
| Play / Pause | Start, pause or resume the current track. Allow a pending stream to prepare. |
| Previous / Next | Navigate the current listening sequence. The next selection depends on queue, shuffle and autoplay. |
| Playback position | Drag the slider to seek. A remote stream may briefly buffer. A source without a usable duration may limit seeking. |
| Shuffle | Toggle shuffled selection. Check the selected state before reporting unexpected album order. |
| Repeat one | Replays the current song. Turn it off if the same track keeps restarting. |
| Like / Unlike | Add to or remove from Library → Liked. A like is feedback, not an offline download. |
| Artist | Open a credited artist’s profile. When there are multiple artists, choose a credit. |
| Lyrics / Artwork | Switch between lyrics and the cover. Timing is only shown with lyrics open. |
| Audio format | Tap for Audio details. Wait until Ferrous has read the stream. Format summary, sample rate and channel count depend on the source. |
| Audio studio | Open sound controls. The same screen is available from Playback and audio. |
| Share track | Android’s share sheet receives the title and artist, plus a source link when available. It does not export a private offline file. |
| Queue | View Up next, current track, pending songs and automatic suggestions. |
| Track options | Open the additional actions for this particular track. |

Do not promise a fixed bitrate or codec. A sample rate in Hz describes sampling frequency. A bitrate in kbps describes data per second. Neither is the same as connection speed. An empty Audio details panel before playback starts is expected.

<a id="fe-options"></a>
### Track options

<!-- fe {"id":"options","path":"Player → Track options","keys":"attach file detach link hide remove like"} -->

The menu varies by source, saved state and current screen. Some actions appear on the song row as icons. Use only options the listener actually sees.

- **Like song / Remove like** changes saved feedback. **Hide from recommendations** suppresses the track in suggestions. **Show in recommendations** reverses the negative feedback. Hiding does not delete an audio file.
- **Why this song?** can explain a shared artist, musical tags, a discovery pick or general catalog selection when personalisation is off. It does not provide a complete mathematical score.
- **Play next** gives a song immediate priority after the current track. **Add to queue** puts it later. **Add to playlist** saves membership in a named collection for future listening.
- **Download song** starts a private save where supported. Use Library → Downloads to track completion.
- **Use my audio file** associates an accessible local recording with a track when offered. **Detach local copy** removes that association. It is separate from removing a downloaded copy.
- **Attach audio link** associates a direct HTTPS file with the existing entry. **Remove audio link** clears the override. If the wrong audio plays, check saved copies and attachments before retrying a catalog match.
- **Open source** opens an available external link. Where an online service denies playback, the player may offer **Open in YouTube Music**. The exact options depend on the track and recording identifier.

<a id="fe-queue"></a>
### Queue and playback order

<!-- fe {"id":"queue","path":"Player → Queue","keys":"up next reorder shuffle repeat autoplay"} -->

1. In a song’s options choose Play next or Add to queue. Open the full player → Queue.
2. Under Up next, distinguish the item marked PLAYING from Your queue. Select an entry’s actions to Play from here, Move up, Move down, Play next or Remove from queue where applicable.
3. Clear removes the pending queue. It does not delete music, likes or saved playlists. Check that you no longer need that order before clearing.
4. Settings → Playback and audio → Autoplay chooses a fresh track when the queue ends. Turn it off to stop after the list. Repeat one can keep the current item playing regardless of what follows.

**Example.** To play a full album in sequence, open the album and tap Play, turn off Shuffle and Repeat one, and check Your queue for inserted songs. To hear one request before the album continues, use Play next. Automatic AI suggestions preserve an explicit queue and album order.

<a id="fe-lyrics"></a>
## 5. Lyrics and timing

<!-- fe {"id":"lyrics","path":"Player → Lyrics","keys":"timing sync offset earlier later delay import lrc words ahead behind"} -->

Open the full player and tap Lyrics. For any offset adjustment use Player → Lyrics → Timing. Tap Artwork or use Back to return. Synced lyrics highlight the current line. When Follow synced lyrics is enabled, the view follows that line. Tap a timed line to move playback to it. A plain text lyric has no timing information.

| Listener’s observation | Action in Player → Lyrics → Timing |
|---|---|
| Words arrive half a second after the singer | Choose Earlier by 500 ms once. |
| Words appear just before the singer | Choose Later by 100 ms and check the next line. |
| Timing is off by one second throughout | Apply the corresponding 500 ms adjustment twice. |
| A previous change made it worse | Tap Reset and test again at a familiar line. |
| Timing drifts more each verse | Check that the lyrics and recording are the same version. A constant offset cannot fix changing drift. |

Offsets are stored per song, in 100 or 500 ms steps, up to 10 seconds in either direction. Test one change before making another. A live performance, remix or edited intro can need a different timed file.

**Import your own lyrics.** Open Lyrics → Import and select a readable text or LRC file under 64 KB. Use timestamped LRC for line sync. A readable plain text file can display words without following the song. If the file contains no readable lyrics, verify its contents and size. Imported lyrics are checked before cached or online lyrics.

**Offline lyrics.** Once the song is downloaded, open its lyrics online so available lyrics can be cached. Saving audio alone does not guarantee words. If the app says Lyrics are temporarily unavailable, the feature may be disabled remotely. For appearance or scrolling, use Settings → Now Playing → Lyrics text size or Follow synced lyrics.

<a id="fe-sound"></a>
## 6. Sound and output

<!-- fe {"id":"sound","path":"Settings → Playback and audio → Audio studio","keys":"equalizer preset bass sleep timer speed volume bluetooth output"} -->

Open Settings → Playback and audio → Audio studio, or use the Audio studio control on the full player.

| Control | How it works |
|---|---|
| Output | Open Audio output. Device sound settings and Bluetooth settings lead to Android controls when supported. Pair or select the output there if needed. |
| Media volume | Adjust Android’s media volume. If there is no sound, check this and the actual connected device before changing the EQ. |
| Equalizer | Enable it for Ferrous audio. Individual bands appear when the device exposes a compatible equalizer. |
| Preset | Flat is a useful baseline. Try Warm, Vocal, Bass or Treble, or select Custom and adjust the frequency bands. |
| Bass boost | Increase gradually. If audio distorts, lower the boost and return the preset to Flat before testing another track. |
| Playback speed | Select 0.75×, 1.0×, 1.1×, 1.25× or 1.5×. Return to 1.0× for normal speed. |
| Sleep timer | Choose 15, 30, 45, 60 or 90 minutes. Check remaining time in the same control. Choose Off to cancel. |

If Bluetooth settings are unavailable through the app, use Android’s own settings. Missing band controls can depend on the audio session or hardware. Do not promise per-headphone profiles, automatic volume normalisation, a dedicated crossfade control or selectable lossless quality in this build.

<a id="fe-library"></a>
## 7. Library, playlists and local files

<!-- fe {"id":"library","path":"Library","keys":"tabs"} -->

Open Library. The Downloads card is above the Playlists, Liked, Recent and On device categories. The card can show that saved songs are still being checked, the available offline count or how many are saving.

<a id="fe-playlist"></a>
### Playlists

<!-- fe {"id":"playlist","path":"Library → Playlists","keys":"new playlist rename delete AI playlist listening recap"} -->

1. Library → Playlists → New playlist. Enter a distinct name. If the name already exists, choose another or use that playlist.
2. From a song’s options choose Add to playlist, then the name. Open the playlist to verify the entry.
3. Open the playlist and choose Play or select a track. Use Download all or Download available where offered if you also want offline copies.
4. On a personal playlist use Edit playlist → Rename playlist or Delete playlist. Confirm only the intended playlist. Deleting it leaves liked songs and imported audio in the library. An album or generated mix may not provide the same editing controls.

**Create AI playlist.** Library → Playlists → Create AI playlist. Configure a compatible provider and model first. Enter a description such as “Acoustic Hindi favourites” and review the prompt before sending. The provider receives the prompt and up to 16 catalog choices. Ferrous validates the result and can save up to 12 selections. Look under Playlists. This explicit request may incur provider charges. It does not download the songs.

**Your listening.** Library → Playlists → Your listening uses retained listening events for top artists, Most played, Forgotten favourites and Fresh discoveries. “More listening history needed” means the available history is insufficient. Private listening, recent setup and history deletion can reduce it. Your listening is personal. Ferrous Trending is an aggregate chart.

<a id="fe-local"></a>
### Liked, Recent and On device

<!-- fe {"id":"local","path":"Library → On device","keys":"import local files liked recent"} -->

- **Liked** contains songs marked with a like. Remove a like to take a track out. A liked item may still need internet.
- **Recent** shows recorded listening activity. Private listening can explain a missing recent song.
- **On device** presents imported files and saved audio links. A saved link may still need internet.
- **Import audio files** is available in Library → On device and Settings → Playback and audio. Choose files in Android’s system picker and grant access to the selected files. A moved, deleted or inaccessible original may need to be selected again.
- **Save audio files** under Library → Downloads copies selected audio for private offline use. For a file you want to keep independently, retain the original outside Ferrous as well.

<a id="fe-offline"></a>
## 8. Offline downloads

<!-- fe {"id":"offline","path":"","keys":""} -->

<a id="fe-downloads"></a>
### Save and verify

<!-- fe {"id":"downloads","path":"Library → Downloads","keys":"offline saving retry failed wi-fi pause resume cancel"} -->

For one song, tap its download icon or choose Download song from its options. For a collection, open it and choose Download all or Download available. Keep enough free space and let the transfer run. A batch can include new, already saved, previously queued and unavailable tracks.

Open Library → Downloads. Look for the finished title in the saved list, typically newest first. A queue message or progress percentage only shows work in progress. Choose a saved track, Play all or Shuffle to build a queue from completed downloads. To verify before a journey, temporarily disconnect from the network and play from Downloads, then reconnect.

| Downloads control | Effect |
|---|---|
| Wi-Fi only | Restricts starting network downloads to Wi-Fi. If a batch is waiting on mobile data, connect to Wi-Fi or review this setting. |
| Pause downloads | Keeps pending items. Interrupted files can restart from the beginning. |
| Resume downloads | Restarts pending work. Check Wi-Fi restrictions and available storage. |
| Cancel pending downloads | Cancels remaining work and keeps completed songs. |
| Retry failed songs | Requeues recorded failures when available. Fix the cause first. |
| Saved download icon | Opens Remove offline copy? for a completed track. Confirm only if the local copy can be lost. |

A foreground transfer can show progress outside the player. Reopen Ferrous if Android interrupted the app. An incomplete transfer must pass audio and length checks before it counts as saved. Avoid repeatedly queuing the same track.

<a id="fe-copies"></a>
### What is actually saved?

<!-- fe {"id":"copies","path":"Library → Downloads","keys":"clear storage offline lost files saved copies"} -->

| Item | Plays without internet? | What can remove access? |
|---|---|---|
| Completed Ferrous download | Normally yes | Removing that copy, clearing app storage or uninstalling. |
| Original imported audio | Yes if readable and stored locally | Moving it, deleting it or losing file access. |
| Direct HTTPS link | Usually no | Network loss, expiry or a removed source. |
| Like, playlist or catalog entry | Only if a usable local source also exists | Losing access to that source. |
| Playback buffer or audio cache | No offline guarantee | Cache eviction, clearing cached audio or source changes. |
| Starter tracks | Yes, bundled with this build | Removing the app. |
| Encrypted library backup | No, it contains library data | Losing the backup file or password prevents restoration. |

Downloads are private to the app. They are not an MP3 export folder. Clearing the audio cache within Ferrous preserves downloads. Android’s Clear storage or Clear data can remove them. Do not confuse the two commands.

<a id="fe-trending"></a>
## 9. Trending and announcements

<!-- fe {"id":"trending","path":"Ferrous Trending","keys":"charts top songs announcements"} -->

Open the rising-chart icon for Ferrous Trending. Choose Today, Last 7 days or Last 30 days, then Refresh charts. The chart displays UTC date boundaries, which can differ from a phone’s local date. The longer windows include the current UTC day.

- Top 10 songs and Top 10 artists use recorded playback starts from consenting listeners. They do not measure unique listeners, completed plays, concurrent users or worldwide popularity.
- Credited artists can be counted separately. One song can contribute to multiple artists. Do not add artist counts to estimate the number of plays.
- Check the displayed dates and refresh state. “No recorded plays for this period yet” differs from “Charts unavailable.” A failed refresh may leave previously loaded results visible.
- When answering live chart questions, use the current chart returned for the requested period. If fewer than ten entries exist, show only those entries. If the chart cannot be retrieved, state that limitation.

Settings → Announcements opens available Ferrous messages. A launch notice may describe news, maintenance, updates or a promotion. Follow the displayed action only when relevant. Expired, disabled or version-targeted notices may not appear. Settings → Ferrous Cloud → In-app announcements controls these messages. A maintenance notice is separate from a particular track being unavailable.

<a id="fe-privacy-root"></a>
## 10. Settings • Cloud, privacy and announcements

<!-- fe {"id":"privacy-root","path":"","keys":""} -->

Open the Settings icon. Most settings open a detail page or chooser. A toggle changes one preference. If a confirmation appears, read the effect before accepting. Saved preferences can differ from the initial values documented below.

<a id="fe-cloud"></a>
### Ferrous Cloud

<!-- fe {"id":"cloud","path":"Settings → Ferrous Cloud","keys":"share current song listening analytics delete installation"} -->

| Control | What changes | Important detail |
|---|---|---|
| Listening analytics | Sends eligible public catalog playback activity and active status when enabled. | Optional. Disabling also turns off current-song sharing. Playback does not require this. |
| Share current song | Allows Ferrous administrators to see the currently shared public catalog song. | Appears only when analytics is enabled. Enabling analytics alone leaves this off. |
| In-app announcements | Shows Ferrous messages and banners. | Can be changed separately from analytics. |
| Delete Cloud installation | Removes the installation’s personal server history and stops cloud analytics after confirmation. | Anonymous aggregate counts may remain. This is not the local history reset or an app uninstall. |

Look for Privacy preferences saved. If you see Unable to sync privacy settings, reconnect, reopen the page and verify the switches. Do not claim that a server-side deletion or change succeeded without confirmation.

<a id="fe-private"></a>
### Private listening

<!-- fe {"id":"private","path":"Settings → Private listening","keys":"incognito private session"} -->

Enable Settings → Private listening before starting a private session. It pauses new listening history, session saving, cloud listening analytics and automatic AI requests. It does not erase older history, anonymize requests to music services or turn an online track into an offline one. Turn it off to resume eligible activity. Explicitly sending a prompt is a separate action.

<a id="fe-privacy"></a>
### Choose the right privacy operation

<!-- fe {"id":"privacy","path":"Settings","keys":"stop sharing privacy"} -->

- To stop sharing the current song but keep analytics, switch off Share current song.
- To stop cloud listening reports, switch off Listening analytics.
- To pause recording during one session, use Private listening.
- To change how music is ranked, use Personalisation.
- To remove personal server history, use Delete Cloud installation and review its confirmation.
- To reset local history and feedback, read the warning under Personalisation first.

<a id="fe-display-root"></a>
## 11. Settings • Now Playing and Appearance

<!-- fe {"id":"display-root","path":"","keys":""} -->

<a id="fe-now-playing"></a>
### Now Playing

<!-- fe {"id":"now-playing","path":"Settings → Now Playing","keys":"lyrics size follow synced controls artist cards cover"} -->

| Setting | Choices and behavior |
|---|---|
| Cover size | Compact, Standard or Large. Standard is the default. |
| Artwork framing | Fill uses the frame and may crop edges. Show full image preserves the complete cover. |
| Player title font | Geist, Manrope, Display font, Android Sans, Interface font or Monospace. Changes the player title independently. |
| Playback button size | Standard or Large. Use Large for easier tapping. |
| Artist cards | Shows artist information below the main controls when available. Enabled initially. |
| Mini-player artwork | Shows the small album cover in the mini-player. Enabled initially. |
| Follow synced lyrics | Keeps the active line in view with timed lyrics. Enabled initially. |
| Lyrics text size | Compact (19), Standard (22) or Large (27). Standard is the initial value. The active line uses colour for emphasis. |
| Playback messages | Shows loading and listening messages below the controls. Hiding these does not change buffering. |

<a id="fe-appearance"></a>
### Appearance

<!-- fe {"id":"appearance","path":"Settings → Appearance","keys":"theme accent colour font text size artwork navigation labels"} -->

| Setting | Choices and behavior |
|---|---|
| Colour theme | Charcoal, OLED Black, Midnight Blue, Forest, Plum, Parchment, Glacier or Follow system. Normal initial selection is Charcoal. |
| Display typography | Instrument Serif, Fraunces, Manrope, Geist, Android Sans or Android Condensed. Primarily affects display text. |
| Interface font | Geist, Manrope, Android Sans, Android Condensed, Serif or Monospace. Affects interface text. |
| Text size | Small (0.9×), Standard (1.0×) or Large (1.15×). Large is the initial preference. Lyrics have a separate control. |
| Shelf cover size | Compact, Standard or Large. Affects browsing shelves rather than full-player artwork. |
| Navigation labels | Shows text beside navigation icons. Enabled initially. |
| Accent colour | Copper, Ice blue, Olive, Rose, Lavender, Mint or Gold. Lavender is the default accent. |
| Artwork colours | Tints Now Playing from the current cover. Disable if the player changes colour unexpectedly. |
| Cover corners | Rounded, Soft or Square. |
| Mini-player progress | Shows a thin progress line above the navigation tabs. This is independent of the full-player seek bar. |

If a theme appears stuck on black, first check Battery saver. If only the player colour changes, check Artwork colours. If only the song title looks different, check Player title font. Website palette choices do not change Android settings.

<a id="fe-taste-root"></a>
## 12. Settings • Personalisation and optional AI

<!-- fe {"id":"taste-root","path":"","keys":""} -->

<a id="fe-taste"></a>
### Personalisation

<!-- fe {"id":"taste","path":"Settings → Personalisation","keys":"recommendations reset history discovery hidden songs"} -->

| Control | Use |
|---|---|
| Listening profile | Reopen the name, styles and artists setup. Finish setup to apply the edits. |
| Learn from listening | Uses plays, skips and replays to rank music. Enabled initially. Turning it off pauses personalised ranking and automatic AI ranking. It is separate from Cloud analytics. |
| Discovery balance | More familiar favours known tastes, Balanced is the initial mix, More discovery gives more room to unfamiliar choices. These are ranking preferences, not guaranteed percentages of new songs. |
| Hidden songs | Review hidden tracks and use the restore action for a song you want to allow again. This makes it eligible without guaranteeing it appears immediately. |
| Clear listening history | **Destructive.** The confirmation says this resets the taste profile, liked songs and hidden tracks. Create a backup before proceeding if those matter. |

**How recommendations work.** The app starts with profile choices and catalog candidates. Local ranking can consider listening, skips, replays, likes, artists, tags and recent context. Discover and Home can share a personalised list. An explicit playlist, album or queue expresses a different intention from an automatic next-track suggestion. No specific scoring formula, promotion or guaranteed recommendation is implied.

If recommendations seem repetitive, check Learn from listening, update the profile, choose More discovery, use likes or Hide from recommendations, and allow the gallery to refresh. Check Private listening before expecting new sessions to train the profile. Do not recommend clearing history as a routine refresh.

<a id="fe-ai"></a>
### AI recommendations

<!-- fe {"id":"ai","path":"Settings → AI recommendations","keys":"provider key model ranking daily limit influence"} -->

This optional Android feature uses a provider chosen by the listener. Ferrous Support on the website is separate. A visitor does not need to share a personal credential with Support.

1. Open Settings → AI recommendations → Provider. Choose an available service. Preset availability and model access depend on that service.
2. For a custom service, choose Custom API base URL. Enter a trusted compatible HTTPS base URL without a password, query string or fragment. The app expects a compatible chat-completions interface. Changing the custom URL removes the previous custom key.
3. Open API key. Enter the key privately in the Android app. The saved key is encrypted on the device and associated with its provider. Never paste it into support chat.
4. Open Model. Choose a preset, Fetch available models when supported, or Enter custom model ID. The exact ID matters. A successful list request alone does not verify generation access.
5. Tap Test connection. This sends a real request with sample songs and validates the response. Provider charges may apply.
6. Set AI influence and Daily request limit. Enable Use AI ranking after reading the disclosure. Check Home and Discover and Play Next separately.
7. Changing a key or model can turn ranking off. Recheck the toggle after changes. Remove API key confirms removal for that provider and switches ranking off.

| Control or status | Meaning |
|---|---|
| AI influence | Choose 15%, 30%, 50% or 70%. The remainder reflects the local contribution. |
| Daily request limit | Choose 10, 25, 50, 100 or 250. The page can show usage and the last ranking duration. This app limit cannot increase the provider’s quota. |
| Home and Discover | Applies AI refinement to Made for you. |
| Play Next | Refines automatic suggestions. A listener’s manual Play next command still takes priority. |
| Local ranking | Local selection remains available if remote ranking is off, paused or fails. |
| Paused for private listening | Automatic requests are suspended during a private session. |
| Paused by battery saver | Turn Battery saver off if you want automatic AI ranking again. |
| Paused · Personalisation is off | Review Settings → Personalisation → Learn from listening. |

The optional provider can receive titles and artists from up to 16 catalog candidates, six likes, five recent plays and the current catalog song. Audio and local files are excluded from this ranking payload. The app can validate returned choices and preserve the local order of unselected candidates. Results may be cached for ten minutes. After a failed automatic request there can be a one-minute cooldown.

**Troubleshooting.** Check the selected provider, exact model ID, access, request allowance and connection test. Review the three pause conditions and the independent surface toggles. A working connection does not guarantee that a chosen album will be reordered. Do not ask the listener for the key, promise free requests or advise raising paid limits without the listener’s decision.

<a id="fe-audio-root"></a>
## 13. Settings • Playback, diagnostics, battery and screen

<!-- fe {"id":"audio-root","path":"","keys":""} -->

<a id="fe-diagnostics"></a>
### Streaming diagnostics

<!-- fe {"id":"diagnostics","path":"Settings → Streaming diagnostics","keys":"buffered retry error"} -->

Open Settings → Streaming diagnostics soon after reproducing a problem. Read the playback state, error name, available response code, retry information and buffered duration where shown. “No playback yet” means a play attempt is needed. A low buffer is a momentary observation, not a complete diagnosis. The copy action can show a confirmation. Review anything copied before sharing it. Support usually needs only the error name and whether one or several recordings fail.

<a id="fe-audio"></a>
### Playback and audio

<!-- fe {"id":"audio","path":"Settings → Playback and audio","keys":"autoplay prefetch clear audio cache prepare upcoming starter tracks"} -->

- **Audio studio** opens the controls in section 6.
- **Autoplay** chooses a fresh track when your queue finishes. Enabled initially.
- **Streaming engine** describes Wave. It is informational in this build. Do not direct users to an unverified engine switch.
- **Prepare upcoming songs** controls background preparation. Full queue on unmetered networks is the initial setting. Next song intro only limits preparation. Off disables advance preparation. None of these disables playback of the current song.
- **Clear audio cache** removes temporary data. Confirm when intended. Downloads, likes and listening history stay. Upcoming songs may take longer to start afterward.
- **Starter tracks** opens six bundled tracks available offline. Use one as a quick test of local playback and device output.
- **Import audio files** opens the Android picker, also available from Library → On device.

**Buffering in detail.** Wave’s documented automatic mode begins with opening segments of upcoming tracks. On unmetered connections it can prepare initial portions of the next three tracks and advance through a rolling window of up to ten tracks or 144 MiB. The temporary audio cache is limited to approximately 192 MiB. The active track takes priority. Queue changes, pauses and buffering can interrupt advance work.

On metered connections preparation is restricted to the first 512 KiB of the next track. Android Data Saver can suspend metered preloading. Battery saver stops speculative queue preparation. None of these values promises a particular startup time or uninterrupted playback. The current song, upcoming queue preparation and explicit offline downloads are three different operations.

<a id="fe-battery"></a>
### Battery saver and Display and screen

<!-- fe {"id":"battery","path":"Settings → Battery saver or Display and screen","keys":"oled refresh rate motion awake screen"} -->

Settings → Battery saver applies OLED black, requests a 60 Hz target, reduces animation and progress updates, suppresses automatic screen wake, pauses speculative buffering and pauses automatic AI recommendations. It preserves the selected visual theme for later. Explicit downloads can still run.

| Display and screen control | Behavior |
|---|---|
| High refresh rate | Requests up to 120 Hz where the device and Android policy allow it. Enabled initially. It cannot force unsupported hardware. |
| Reduce motion | Skips the animated intro and keeps loading indicators still. Initially off. |
| Keep screen on | Keeps the display awake while Now Playing is open, subject to power restrictions. Initially off. This does not grant unrestricted background execution. |

If playback stops with the screen off, check Sleep timer and whether the item plays offline. Compare a bundled track with a network track. Review the phone’s per-app battery restrictions if the system stops the player. Avoid promising that a screen setting will prevent all background interruptions.

<a id="fe-backup-root"></a>
## 14. Settings • Backup, maintenance and About Ferrous

<!-- fe {"id":"backup-root","path":"","keys":""} -->

<a id="fe-backup"></a>
### Create an encrypted backup

<!-- fe {"id":"backup","path":"Settings → Backup and restore → Create encrypted backup","keys":"export password save"} -->

1. Open Settings → Backup and restore → Create encrypted backup.
2. Choose a writable destination in the Android picker. The suggested filename is `Ferrous-library.frb`. Keep a copy outside app-private storage.
3. On Encrypt library, enter a password of at least ten characters and choose Save backup. Keep the password separately. It cannot be recovered by Support.
4. Wait for Encrypted backup saved. Verify that the file exists before making changes to the phone.

<a id="fe-restore"></a>
### Restore and merge

<!-- fe {"id":"restore","path":"Settings → Backup and restore → Restore and merge","keys":"new phone transfer recover backup"} -->

Choose Settings → Backup and restore → Restore and merge. Select the backup, enter its password on Restore library and choose Merge backup. Wait for Library restored. Check Playlists and Liked afterward. Current named playlists and existing feedback take priority during conflicts. This is a merge and cannot be assumed to replace the entire installation.

**Included:** eligible catalog playlists, retained listening events and catalog feedback such as likes.  
**Excluded:** downloaded audio, local file references, direct sources, API keys, settings and the current queue. Keep original audio files separately. Restoring a playlist will not make every track playable offline.

For “Backup failed,” check destination access and available space. For “Check password and backup file,” confirm that you selected the correct, complete file and password. Keep the original backup intact. No support agent can reconstruct a lost password.

<a id="fe-packages"></a>
### Update packages

<!-- fe {"id":"packages","path":"Settings → Update packages","keys":"python library update rollback"} -->

Settings → Update packages shows the embedded Python version and supported libraries. Use Check for updates to query available versions. Update all checks and stages compatible pure Python packages. Review the confirmation because dependency changes can affect playback. Wait for playback and transfers to finish, then use Open app info → Force stop and reopen Ferrous to complete verification.

The installer checks compatible distributions, integrity and dependency constraints. A conflict can block the batch. Some components, including Python itself, native libraries and Media3, require an APK update. A successful package update does not guarantee a blocked song becomes available.

If problems started immediately after a package change, choose Restore bundled packages, confirm, then fully restart the app. This returns to the versions supplied with the APK on the next launch. It is separate from restoring the personal library.

<a id="fe-credits"></a>
### About Ferrous and credits

<!-- fe {"id":"credits","path":"Settings → About Ferrous → Credits","keys":"developers creators author team"} -->

Settings → About Ferrous identifies the app version and provides Instagram, GitHub and Credits. The Android About screen names Sujal Wagholikar. Website project credits list Sujal Wagholikar, Vivaan S and Prasad Panday. Mention credits when asked. Do not repeat them on every reply.

Credits covers starter photography, original starter audio, logo and launch animation, Geist, Manrope, Fraunces and Instrument Serif fonts, and catalog, artwork, lyrics and playback sources. Music and artwork remain attributable to their respective rights holders.


<a id="fe-widgets"></a>
## 15. Android home-screen widgets

<!-- fe {"id":"widgets","path":"Android home screen → Widgets → Ferrous","keys":"widget"} -->

Long-press an empty area of the Android home screen → Widgets → Ferrous. Choose a layout and place it where the launcher permits. Exact placement varies by launcher.

| Widget | Main use |
|---|---|
| Mini player | Compact access to current playback. |
| Now playing | See current song details and available controls. |
| Up next | See the next queued or suggested song. Tap the upcoming item to open Queue. |
| Album sleeve | Display current artwork. Tap to return to the player. |
| Playback controls | Use previous, play/pause and next where shown. |
| Quick access | Open Search, Discover, Library or Downloads directly. |

Widgets react to player events. With no active session a control can open Home. Complete initial setup, start a song in Ferrous and try the widget again. If the upcoming title is missing, check the queue and Autoplay. A widget does not start an independent music service.

<a id="fe-issues"></a>
## 16. Troubleshooting by symptom

<!-- fe {"id":"issues","path":"","keys":"troubleshooting"} -->

Start with one small test. Ask only the next useful question. If someone has already tried a step, continue from its result.

| Symptom | First action | What to check next |
|---|---|---|
| Search works but the song will not start | Play a different recording and tap Retry on the original once. | One failure suggests a match or availability issue. Several failures warrant checking the network and Streaming diagnostics. |
| HTTP 403, sign-in required, or no compatible stream | Check another track. Tap Retry once on the original. Use Open in YouTube Music if offered. | A source may deny playback independently of Ferrous Cloud. Use my audio file is an alternative for a recording the listener owns. Never promise an access workaround. |
| No valid recording ID or wrong version plays | Search using title, artist, film or album. | Check attached audio and saved copies. Retry can refresh the match. |
| Buffering or repeated pauses | Compare a starter track, then another online track. | If only online tracks fail, compare Wi-Fi and mobile data. Review Data Saver, Battery saver and preparation settings. |
| Nothing is audible, even offline | Play a starter track. Check media volume and Audio output. | Verify Bluetooth routing, restore Flat EQ and check whether the play position advances. |
| Playback stops after a fixed time | Open Audio studio → Sleep timer. | Check whether the queue ended, whether Autoplay is off or Android restricted the app. |
| One track repeats | Disable Repeat one. | Check for duplicate queue entries and a one-song selection. |
| No fresh tracks in this session | Search for another track or add songs to the queue. | Review Autoplay, personalisation and hidden songs. |
| Artwork appears but audio fails | Test the recording independently of the cover. | Metadata and media availability are separate. A visible cover is not proof of a usable stream. |
| Album only shows some songs | Wait for the album request to finish. | If only available tracks are shown, try Search for the missing title. Check the completed download list separately. |
| No offline copy | Open Library → Downloads and select the saved entry itself. | Check pending or failed work. A similarly named version may be a different track. Reconnect and save the correct version if accessible. |
| Download waits on mobile data | Review Downloads → Wi-Fi only. | Check paused transfers, storage and whether the source plays online. |
| Incomplete audio file | Retry the failed song on a stable connection. | A transfer can end before the advertised length. A partial file is not a usable saved download. |
| Audio file unavailable | Reselect the original through the picker. | Check moved files, deleted originals and revoked access. |
| Unsupported source or missing supported audio | Verify that the source is a playable file or accessible recording. | A web page is not audio. Try Save audio files with a valid local file. |
| New downloads temporarily unavailable | Check Announcements and availability. | A feature can be disabled separately. Do not erase existing downloads. |
| Lyrics missing or scrolling incorrectly | Open Lyrics while online. Check Follow synced lyrics. | If the source has no timed lines, import a matching LRC file. Use Timing only for a consistent offset. |
| Home keeps showing familiar songs | Review Learn from listening and Discovery balance. | Update the profile or feedback. Wait for fresh results and check Private listening. |
| AI connection succeeds but queue stays the same | Check Use AI ranking and the relevant surface toggle. | Verify limits and pause states. Manual queues and album order remain intentional. |
| Analytics switch does not save | Reconnect and retry under Ferrous Cloud. | Reopen the settings page to confirm. Do not infer a server change from a local tap alone. |
| Trending is empty or stale | Pick the intended UTC period and Refresh charts. | Distinguish no recorded plays from a failed refresh. A previous chart can remain visible. |
| App updates fail | Check available space, version and compatible signature. | Preserve the installed app and make a backup. A Python package update cannot replace the APK. |
| Restore brought back playlists but no downloads | Check that playlist names and feedback returned. | Audio is excluded. Reimport local files and download available recordings again. |

<a id="fe-escalate"></a>
### Minimum information for an unresolved issue

<!-- fe {"id":"escalate","path":"","keys":"unresolved issue"} -->

Ask for the app version, Android version, screen name, action and exact short error only as needed. For playback ask whether one song or all songs fail, and whether a bundled track works. For downloads ask whether the entry is pending, failed or completed. For lyrics ask whether timing is consistently early or late. For Cloud problems check current availability before assuming an outage. Do not promise a ticket, developer notification, repair or update unless the action has actually occurred.

<a id="fe-website"></a>
## 17. Website, Ferrous Support and Cloud availability

<!-- fe {"id":"website","path":"Website → Support","keys":"chat support website"} -->

The website has its own intro, theme control, Reduce motion option, player demonstration and Download links. Its player is a demonstration. A website demo, Android player, optional Android AI recommendations and Ferrous Support are distinct features.

Open the floating **Support** button after the intro. Choose A song won’t play, Listen offline, Fix lyrics timing or Trending today, or type your own question. Send submits the message. Stop interrupts a reply, Retry resubmits a failed question, Copy copies an answer, New chat clears the current conversation and Close hides the panel. The website’s Android download shortcut scrolls to the download section. Support does not install the app.

**Cloud availability.** Tap Check Cloud status in the chat header. Refresh requests a new snapshot. On a direct status question, present only the verified state, sampled uptime over the actual observed period if available, and check time in IST. Keep internal diagnostics private even when asked to show them. Do not append a troubleshooting essay to a simple status check.

| Public state | Meaning |
|---|---|
| Online | The current Cloud checks succeeded. |
| Degraded | Cloud responds but there are signs of disruption. |
| Service disruption | A current service check failed. Do not assume that every Android feature is unavailable. |
| Status unavailable | The check could not establish a current state. This does not establish downtime. |

Historical readiness is sampled on a nominal 15-minute schedule. Check times can vary. Report the measured interval, never an invented continuous uptime duration or full-day guarantee. If monitoring just started, is stale or unavailable, use the corresponding message. Never reuse an old percentage or checked time from this document or a previous conversation.

If the user separately asks why music fails while Cloud is online, explain the device, network and recording path. Ask whether another song or a starter track works. For a general greeting, app explanation, shared link or unrelated settings question, omit Cloud diagnostics.

<a id="fe-assistant"></a>
## Ferrous Assistant in Android 1.25.0

<!-- fe {"id":"assistant","path":"Android 1.25.0 → Floating Fe button","keys":"assistant chat song cards sort playlist personalised context"} -->

Open the floating Fe logo after setup. Ferrous Assistant is the in-app panel. Ferrous Support on the website can explain the controls but cannot operate the phone. If there is no floating button, check Settings → About Ferrous. The 1.24.0 build predates this panel.

**Privacy.** Chat sends the submitted question and recent chat turns online. Include listening context is optional and starts off. It adds a bounded summary of the current screen, playback, settings, favourite artists and styles, playlist names and sample catalog titles. Private listening disables it. Turning context on or off starts a fresh conversation. A manually submitted question can contain personal details even when context is off. Never paste passwords or keys. Use ↺ to clear the chat.

**Find and play.** Try “Find songs from the movie Gangster by KK”. Tap the cover to play. Use the three dots for track options such as Play next, Add to queue, Download song or Like song when available. A search match still needs an available recording. If the singer is wrong, refine the title, film or spelling and check the credits.

**Make a playlist.** Try “Make a playlist called Night Drive with KK and Arijit Singh”. Review the selected rows, tap Show more to check additional matches and uncheck unwanted tracks. Tap Save, edit the name and continue. If a name already exists, confirm appending to it. Existing order is preserved and duplicate track IDs are skipped. Use Library → Playlists to find the result. Play starts the selected set.

**Sort and personalise.** Try “Sort my liked songs by artist” or “Show my most played songs”. Sorting changes the preview only. Save the selection under a new name to keep that order. Made for me draws on the existing suggestion engine. History uses Recent. Top songs uses the listening recap. “I like this” targets the current track when you tap Like. The profile supports eight favourite artists. Existing recommendation and queue algorithms are unchanged.

**Controls.** Ask to set a 30 minute sleep timer, change the accent to lavender or open Audio studio. Review the labelled button before tapping it. Some requests open the existing screen or Android picker. Passwords, provider credentials, deletion and sensitive Cloud choices remain in their dedicated screens. The assistant cannot run arbitrary code, access private server logs or administer the backend. An answer is a proposal, not confirmation that the device completed an action.

<a id="fe-examples"></a>
## 18. Example support conversations

<!-- fe {"id":"examples","path":"","keys":""} -->

**How does this entire app work?**  
Ferrous helps you find a recording, play it and decide what comes next. Search looks up titles, artists and artwork. When you tap a song, Ferrous first checks for a saved or attached copy. For an online recording, Wave prepares the audio on your phone and Android starts playback as it buffers. You can follow synced lyrics, change the sound or rearrange the queue. Likes and listening habits can shape suggestions, with optional AI refinement. For a journey, download the song and confirm it appears in Library → Downloads. You can listen without enabling cloud analytics. Expand each stage for a detailed question using sections 1–14.

**I liked a song yesterday. Why won’t it play on the train?**  
A like saves your preference. Open Library → Downloads and check whether that recording finished downloading. If it is missing, reconnect, choose Download song from its options and wait for it to appear in the saved list.

**The words come half a second after the singer.**  
Open Player → Lyrics → Timing → Earlier by 500 ms. Check the next line. If the delay varies across the song, check that the lyric file matches this recording.

**Will clearing the cache delete my music?**  
Settings → Playback and audio → Clear audio cache keeps completed downloads, likes and history. Android’s Clear storage is a different operation and can erase private downloads.

**Can I restore my music on another phone?**  
Export the encrypted library backup and keep the password. Restore and merge it on the other installation. Bring the original local files separately and download accessible catalog tracks again. The backup does not carry audio or credentials.

**What does “Cloud online” mean if a particular song gives HTTP 403?**  
The Cloud check verifies Ferrous services. The audio source can separately deny that recording. Try a second track, then Retry on the original. If it still fails, use an available external source or your own local file.

<a id="fe-sources"></a>
## 19. Reference and maintenance

<!-- fe {"id":"sources","path":"","keys":""} -->

This is a versioned support document, not live operational data. It describes reviewed source behavior. It does not certify every phone, external catalog result, provider model or network. Where a control is conditional, check the actual screen and source type before directing a listener to it.

- [Android build configuration](https://github.com/be-four/ferrous/blob/ff8281425d6a29c79452a46c45905a3938d255a3/app/build.gradle) establishes version, package and SDK values.
- [Android source directory](https://github.com/be-four/ferrous/tree/ff8281425d6a29c79452a46c45905a3938d255a3/app/src/main/java/com/ferrous/music) contains the screen flows, preferences and player implementation. Key files include MainActivity.kt, MusicData.kt, PlaybackService.kt, Downloads.kt, PlayerLyrics.kt and Widgets.kt.
- [Project documentation](https://github.com/be-four/ferrous/blob/ff8281425d6a29c79452a46c45905a3938d255a3/README.md) supplies historical implementation details. Its older heading does not override the build configuration.
- [Website support interface](https://github.com/be-four/ferrous/blob/ff8281425d6a29c79452a46c45905a3938d255a3/ferrous-support.js) and [support response logic](https://github.com/be-four/ferrous/blob/ff8281425d6a29c79452a46c45905a3938d255a3/api/ferrous-support.js) define the separate website experience.
- [Cloud API contract](https://github.com/be-four/ferrous-backend/blob/ecf18d41b666b3518d3eb29acaa41e52049ede14/docs/ANDROID.md) describes the distinction between public information, installation-specific actions and restricted operations.

For a future version, recheck the actual release, setup prompts, renamed menus, backup exclusions, provider controls and public availability behavior. Do not silently apply version-specific paths to a different release.
