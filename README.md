# Musik

An Android music player built with Kotlin, Jetpack Compose, and AndroidX Media3.

## Current implementation

- Scans the device's local audio library through MediaStore.
- Plays local audio with Media3 ExoPlayer.
- Uses a Media3 `MediaSessionService` so playback can continue outside the activity.
- Exposes a media session for Android system media controls and lock-screen integration.
- Dark Material 3 interface and GitHub Actions debug-build workflow.

## Build

Open this repository in Android Studio and sync the Gradle project. The Android app module is `app`.

The latest background-playback changes have been committed, but the GitHub Actions build has not yet reported a run for that commit. Treat this implementation as unverified until it builds and is tested on a device.

## Planned

- Port the supporting YouTube Music stream provider from the original MUSIZZZ/ViTune-derived codebase.
- Queue, playlists, lyrics, artwork, and further player controls.

YouTube Music stream resolution depends on upstream service behavior and applicable terms; it is not an official or guaranteed hosting API.

## Source reuse

Any code adapted from the ViTune-derived MUSIZZZ project retains its applicable GPL-3.0 licensing and attribution. Keep this repository's licensing compatible with reused code.
