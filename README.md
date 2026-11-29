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
