# VideoWall-Mobile

A Live wallpaper app for Android that plays videos as your wallpaper.

## Features

- Pick one or more videos and set them as the live wallpaper
- Playlist: videos play one after another and loop
- Pauses playback when the screen is off or the wallpaper is covered, to save battery
- Mute toggle
- Fill (crop edges) or stretch scaling

## Tech

- Kotlin, Android SDK only (no AndroidX dependencies)
- `WallpaperService` + `MediaPlayer`
- minSdk 26, targetSdk 34

## Build

The APK is built by GitHub Actions on every push (see `.github/workflows/build.yml`).
Download it from the workflow run's **Artifacts** section (`VideoWall-debug-apk`).

To build locally: `gradle :app:assembleDebug`
