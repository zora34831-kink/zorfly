# ZORFLY

ZORFLY is an Android music player built with Kotlin, Jetpack Compose and AndroidX Media3.

## Current app features
- Scan and play audio files stored on the device
- Play direct audio stream URLs supplied by the user
- Background playback through MediaSessionService
- Android media notification and lock-screen transport controls
- Dark, iOS-inspired interface
- GitHub Actions Debug APK build

## Build
Use JDK 17 and Gradle 8.11.1:

```bash
gradle :app:assembleDebug
```

The **ZORFLY Android APK** GitHub Actions workflow builds the debug APK on pushes to `main` and uploads it as the `ZORFLY-APK` artifact.

## Dynamic Island
- Animated in-app mini player with track title, artist, play/pause and next controls.
- Android MediaSession integration provides the system media notification and lock-screen controls; whether it appears in a device-specific built-in Dynamic Island depends on the phone OS.

## Lyrics and launcher customization
- Timed LRC lyrics viewer that highlights and auto-scrolls with the current playback position.
- LRC text is saved locally in app preferences.
- Three selectable launcher icon variants (Default, Aurora, Mono), switchable from the Style screen without reinstalling.
- Android lock-screen media controls continue to use MediaSession metadata. Android/XOS controls which metadata fields are shown; arbitrary full-screen scrolling lyrics cannot be forced into every system lock screen.
