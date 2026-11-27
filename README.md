# Offline Music Pro

Premium AMOLED offline music player for Android 10+ (Kotlin, Jetpack Compose, Material 3, Media3 ExoPlayer, Room, DataStore).
Fully offline: **no INTERNET permission**, no ads, no analytics, no accounts, no online lyrics.

## Honest status

All 12 stages are written as source, but **the project has never been compiled or run**: the environment it was written in
had no Android SDK and could not reach Google's SDK/Maven servers. Expect a handful of compile errors on the first
Gradle sync (typical: a missing import or a Compose/Media3 API signature). Nothing has been tested on a device,
and no APK has been built. Build it with Android Studio or the included GitHub Actions workflow (below), then send
back any errors to fix.

## Build the debug APK

Requirements: Android Studio Ladybug+ (or just JDK 17 + Android SDK 35).

- **Android Studio:** open this folder, let Gradle sync, press Run. APK: `app/build/outputs/apk/debug/app-debug.apk`
- **Terminal:** `./gradlew assembleDebug`
- **No local setup:** push this folder to a GitHub repo; *Actions → Build debug APK → Run workflow* produces the APK as an artifact.

## Signed release APK

```
keytool -genkey -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias offlinemusic
```
Create `keystore.properties` in the project root (git-ignored):
```
storeFile=release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=offlinemusic
keyPassword=YOUR_KEY_PASSWORD
```
Then `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.

## Navigation

Exactly one bottom tab: **SONGS**. Everything else is layered on top of it and reached from the ⋮ menu, the mini-player,
the Now Playing screen or Settings: Now Playing, Equalizer, Visualizer, Audio trimmer, Duplicates, Settings.
Playlists appear as chips on the Songs screen.

## Feature map

| Area | Where | Notes |
|---|---|---|
| Scanning | `data/scanner`, `data/repository` | MediaStore index (no file parsing), re-synced only on OS change notifications; deleted files are removed from the library |
| Songs screen | `features/songs` | search, sort, Favorites / Recently added / Recently played, playlists, multi-select, ⋮ menu, mini-player |
| Playback | `playback/` | one ExoPlayer, gapless, `MediaSessionService` (notification, lock screen, Bluetooth/headset buttons), pauses on headphone unplug, skips unreadable/deleted files, resumes last queue and position |
| Crossfade | `CrossfadeManager` | **sequential** fade-out/fade-in at track boundaries (Settings → Crossfade). A true overlapping crossfade needs two decoders and is not implemented |
| Now Playing | `features/player` | blurred animated artwork backdrop, swipe artwork left/right for next/previous, swipe down to close, shuffle, repeat off/all/one, speed 0.5–2x, queue (reorder/remove), lyrics |
| Equalizer | `playback/AudioEffectsController`, `features/equalizer` | real `android.media.audiofx` Equalizer, BassBoost, Virtualizer bound to the player's audio session. Band count is whatever the device exposes (usually 5, sometimes 10); the UI adapts and says so. Treble = extra gain on bands ≥ 4 kHz. Presets: Flat, Rock, Pop, Classical, Jazz (resampled to the device's bands) plus custom presets |
| Visualizer | `features/visualizer` | spectrum bars, waveform, circular. Runs only while the screen is visible and audio plays. Android requires RECORD_AUDIO for the Visualizer API; no audio is recorded |
| Lyrics | `features/lyrics` | chosen `.lrc` file → sibling `.lrc` → embedded (ID3 USLT / Vorbis). Synced highlight + tap-to-seek. Never online |
| Sleep timer | Now Playing → moon icon | presets, custom minutes, after current song, 20 s volume fade, cancel |
| Trimmer | `features/trimmer` | lossless MediaExtractor + MediaMuxer, range slider, preview, save dialog picks folder and name. **Supported: AAC/M4A, OGG Opus/Vorbis, AMR. MP3, FLAC and WAV are reported as unsupported** (the muxer can't hold them without re-encoding) |
| Backup / restore | `features/backup` | JSON via Storage Access Framework: favorites, playlists, history, EQ presets, settings. Songs are matched by title/artist/duration so a backup survives re-indexing |
| Extras | Settings | duplicate finder (report only), folder exclusion, accent colour themes, shake-to-skip, history clear |

## Known limitations

- Not yet compiled or tested (see above).
- Equalizer/visualizer behaviour depends on the device's audio effects support.
- Album art for notification/lock screen uses the MediaStore album-art URI, which some devices don't provide.
- Duplicate finder only reports; delete files with a file manager.
- No automated tests yet.
