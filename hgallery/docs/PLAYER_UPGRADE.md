# HGallery Video Player Upgrade

## Purpose

Replace the existing video player with a production-ready Media3/ExoPlayer implementation.
The player keeps the existing visual design. No unrelated screens change.

## Scope

Module: `hgallery/app` (video player only)
Module: `hgallery/core` (player policy rules)
Files changed:

- `app/src/main/kotlin/dev/hgallery/app/ui/video/VideoPlayer.kt`
- `app/src/main/kotlin/dev/hgallery/app/ui/video/VideoChrome.kt`
- `app/src/main/kotlin/dev/hgallery/app/data/PlayerController.kt`
- `core/src/main/kotlin/dev/hgallery/core/PlayerPolicy.kt`
- `app/src/main/kotlin/dev/hgallery/app/ui/icons/HgIcons.kt`
- `app/src/main/kotlin/dev/hgallery/app/ui/components/TestTags.kt`
- `app/src/main/res/values/strings.xml`
- `core/src/test/kotlin/dev/hgallery/core/PlayerPolicyTest.kt`
- `app/src/androidTest/kotlin/dev/hgallery/app/VideoPlayerInteractionTest.kt`

Files added:

- `app/src/androidTest/kotlin/dev/hgallery/app/VideoPlayerInteractionTest.kt`
- `docs/PLAYER_UPGRADE.md`

## Design rules

1. Short sentences. One idea per sentence.
2. No ambiguous words.
3. No passive voice where active is possible.
4. No more than 25 words per sentence.

## Architecture

### Three layers

The player splits into three layers. Each layer has one job.

#### Core layer (`hgallery/core`)

`PlayerPolicy` holds all rules. It is pure Kotlin. It has no Android types.
Unit tests cover every rule.

Rules include:

- Auto-hide of the chrome
- Scrub behaviour (pause during drag, resume on release)
- Timecode formatting
- Speed labels
- Aspect ratio labels
- Repeat modes
- Vertical drag (volume, brightness)
- Drag-to-seek clamping

#### Data layer (`hgallery/app/data`)

`PlayerController` owns the `ExoPlayer`. It exposes observable state.
It handles:

- Player creation and release
- Audio focus (media usage)
- Position poll (5 Hz)
- Settings persistence (DataStore)
- Audio track selection
- Subtitle track selection
- Picture-in-picture
- Frame capture
- Error handling and retry

#### UI layer (`hgallery/app/ui/video`)

`VideoPlayerScreen` composes the player. It is composition only.
It does not own the player. It wires gestures to the controller.

### State separation

Playback state lives in `PlayerController` (isPlaying, positionMs, durationMs,
speed, aspectRatioMode, repeatMode, gestureLock).

Presentation state lives in the composable (chromeVisible, chromePinned,
fillScreen).

`PlayerPolicy.chromeFor` merges both into a `PlayerChrome` value that the
chrome renders.

## Bugs fixed

### 1. Controller not recreated on URI change

The old code used `remember(uri)` but the controller was created inside a
`DisposableEffect`. When the URI changed, the old controller stayed alive.
The new `rememberPlayerController(uri)` keys the controller on `uri`.
A different video always gets a fresh `ExoPlayer`.

### 2. Optimistic position update on skip

The old `skip()` set `positionMs` before the player moved. The thumb jumped.
The new `skip()` seeks the player and waits for `onPositionDiscontinuity`
or the poll to report the real position.

### 3. Playback started before UI ready

The old code set `playWhenReady = true` in the constructor. Playback started
before the surface existed. The new code sets `playWhenReady = false`.
The UI calls `play()` when ready.

### 4. Position poll never cancelled

The old poll ran in an infinite loop with no cancellation. The new poll runs
in a coroutine job. `DisposableEffect` cancels it on disposal.

### 5. Drag and double-tap gesture conflict

The old code used two `pointerInput` modifiers on different layers. They
could conflict. The new code chains all gesture detectors on one modifier.
Double-tap, horizontal drag, vertical drag, and long press all work together.

### 6. No seek preview during drag

The old `moveScrub` updated state only. It did not seek the player.
The new `moveScrub` calls `player.seekTo()` during drag. The user sees the
frame move with the finger.

### 7. No error retry

The old code showed an error with no retry. The new code shows a retry button.
Retry clears the error, prepares the player, and starts playback.

### 8. No resume position

The old code always started at position 0. The new code persists the position
in DataStore and resumes from the saved position.

## Features

### Playback controls

- Play / pause
- Replay (at end)
- Previous / next (placeholders)
- Seek back / forward 10 s (double-tap)
- Drag to seek (horizontal drag on surface)
- Progress bar scrub (tap or drag)

### Playback speed

- Menu with 7 speeds: 0.25x, 0.5x, 0.75x, 1x, 1.25x, 1.5x, 2x
- Speed persists across sessions

### Aspect ratio

- Modes: Fit, Fill, Stretch, Original
- Mode persists across sessions

### Repeat

- Modes: Off, One, All
- Mode persists across sessions

### Gestures

- Tap: toggle chrome
- Double-tap left/right: seek 10 s
- Double-tap middle: play/pause
- Horizontal drag: seek
- Vertical drag right: volume
- Vertical drag left: brightness
- Long press: toggle gesture lock

### Gesture lock

- Locked: all surface gestures ignored
- Unlocked: all gestures work
- State persists across sessions

### Error handling

- Error overlay shows when playback fails
- Retry button clears error and restarts playback

### Picture-in-picture

- Available on Android 7.0+ with PiP feature
- Enters PiP mode from the overflow menu

### Frame capture

- Captures the current video frame as a bitmap
- Requires Android 10+

### Audio and subtitle tracks

- Audio track selection from available tracks
- Subtitle track selection from available tracks

### Sleep timer

- Placeholder menu item (not implemented)

## Build

```bash
cd hgallery
./gradlew :app:assembleDebug
```

Requirements:

- JDK 17
- Android SDK 35
- Network access for Gradle dependencies

## Tests

### Unit tests

```bash
./gradlew :core:testDebugUnitTest
```

Tests cover: timecode, speed label, chrome state, auto-hide, scrub, seek,
gesture lock, aspect ratio labels, repeat labels, repeat modes, vertical
adjustment.

### Instrumented tests

```bash
./gradlew :app:connectedAndroidTest
```

Tests cover: play/pause, double-tap seek, single-tap chrome toggle, speed
menu, aspect menu, repeat menu, gesture lock, overflow menu, progress scrub,
timecode, centre button, top bar.

## Known limitations

1. ExoPlayer cannot decode in the instrumented test environment. Tests assert
   on UI state, not on decode position.

2. Picture-in-picture requires Android 7.0 (API 24) or later. It also requires
   the device to report `FEATURE_PICTURE_IN_PICTURE`.

3. Frame capture requires Android 10 (API 29) or later.

4. The sleep timer menu item is a placeholder. It does not start a timer.

5. Previous and next are placeholders. They require playlist support.

6. Audio and subtitle track selection passes track index 0. A track picker UI
   is not implemented.

7. The brightness gesture writes `window.attributes.screenBrightness`. On some
   devices this requires the `WRITE_SETTINGS` permission. The app does not
   request this permission. On those devices the brightness gesture may fail
   silently.

8. DataStore adds approximately 100 KB to the APK.

## Download

### Source ZIP

https://github.com/mrsad2615-creator/vodiwalker_panel/releases/download/hgallery-source-77d066c/hgallery-complete-source.zip

SHA256: `dd18a1d867f6d5ef9c54004bb560f71ade6cb4cd359fc00fda180638ca3eee61`
Size: 984,306 bytes

### Debug APK

https://github.com/mrsad2615-creator/vodiwalker_panel/releases/download/hgallery-debug-8111104-v2/app-debug.apk

SHA256: `e1c345c7d7f1ee2a003e2e8b2b831ea4487f54216a9aa6e186bc12ba5a5a3050`
Size: 22,675,109 bytes

The APK is a debug build. It is not a release build.

## Privacy

The app works offline. It needs no account. It uses no cloud service.
It requests minimum permissions. It stores settings in DataStore on the
device only. It does not send data to any server.
