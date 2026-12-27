# Local Player

A local-first Android music player: Kotlin, Jetpack Compose, Material 3 and Media3. It has no internet permission, so it cannot send anything anywhere.

The app name and package (`app.localplayer`) are placeholders.

## Build

Needs JDK 21 and an Android SDK with platform 37.2. Open the folder in Android Studio, or:

```bash
./gradlew :app:installDebug
```

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug
```

Tests run on the JVM with Robolectric. They also write a picture of each screen to `app/build/screens`.
A release build is minified but unsigned; add your own signing config before distributing it.

## Structure

| Package | Responsibility | Start reading at |
|---|---|---|
| `data` | MediaStore scan, library state, saved queue and position | `LibraryRepository`, `MediaStoreScanner`, `PlaybackStateStore` |
| `playback` | Media session service, queue, restoration, the UI's connection to it | `PlaybackService`, `PlaybackEngine`, `PlayerConnection` |
| `lyrics` | LRC parsing, embedded tags, sidecar files | `LrcParser`, `LyricsRepository`, `SidecarLocator` |
| `artwork` | Downsampled covers, palette extraction, readable colours | `ArtworkLoader`, `ArtworkPalette` |
| `ui` | Theme, library, player, lyrics and queue | `AppNavigation`, `SeekBarState`, `Theme` |

`AppContainer` wires everything together by hand. Versions are in `gradle/libs.versions.toml`.

## Design notes

- **Queue:** the UI sends one track id and the service builds the queue, so large libraries never cross the session boundary. Other apps can only request tracks by id, not by uri.
- **Shuffle:** always starts from the current track, so a shuffled queue plays everything. The order itself isn't saved.
- **Unreadable files:** skipped with a message. After five in a row, playback stops with an error.
- **Sidecar lyrics:** the audio permission doesn't cover `.lrc` files, so the lyrics panel offers a one-time folder picker. Lyrics come from the sidecar, then embedded synced, then embedded plain text. ID3 `SYLT` frames aren't read.
- **Colours:** two are taken from the cover, then adjusted until all text reaches 4.5:1 contrast.

## Device checklist

Automated tests can't cover real audio hardware or system behaviour. Check these on a phone:

**Background playback**
- [ ] Play, lock the screen, wait 10 minutes: music continues through track changes.
- [ ] Notification and lock screen: play/pause, previous, next and seeking work and show the cover.
- [ ] Swiping the app away keeps playing music alive, and closes the player if it was paused.
- [ ] Unplugging headphones pauses. A phone call pauses, then resumes.
- [ ] Pause mid-song, then run `adb shell am kill app.localplayer` with the app in the background. Reopening shows the same queue, track and position, paused.
- [ ] After that, a headset play button resumes without opening the app.
- [ ] Android 17: repeat the first two after `adb shell cmd audio set-enable-hardening enable`.

**Artwork palette**
- [ ] Changing album crossfades the player's colours once. Staying in an album doesn't change them.
- [ ] Very light, very dark, greyscale and missing covers stay readable in light and dark theme.
- [ ] With "Remove animations" on, colours change instantly.

**Lyrics**
- [ ] Put `song.lrc` next to `song.mp3`, open Lyrics, and choose the music folder: lines appear and follow the audio.
- [ ] The line is right immediately after seeking, pausing, resuming and returning to the app.
- [ ] Tapping a line seeks to it. Scrolling by hand pauses auto-scroll for about three seconds.
- [ ] `[offset:+2000]` shows lines two seconds earlier, `[offset:-2000]` two seconds later.
- [ ] A damaged `.lrc` shows its valid lines, plain text, or "No lyrics".
