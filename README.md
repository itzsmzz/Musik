# Musik

An Android music player built with Kotlin, Jetpack Compose, and AndroidX Media3.


## v0.5.0

- Added timestamp-aware LRC parsing and a live lyrics view that follows playback position.
- The lyrics panel shows the current line and upcoming lines; plain lyrics remain supported as a fallback.
- Added clearer playback-error feedback in the app.
- Playback position is sampled while the activity is alive; background playback remains owned by the Media3 service.

## Current implementation

- Scans the device's local audio library through MediaStore.
- Plays local audio with Media3 ExoPlayer.
- Background playback through a Media3 `MediaSessionService`, with Android system media controls.
- Searches YouTube Music for tracks and resolves playable direct audio URLs when the service provides them.
- Fetches plain or LRC-format lyrics from LRCLIB for local and streamed tracks.
- Dark Material 3 interface and a GitHub Actions debug-build workflow.

## Important streaming limitations

The online provider uses an undocumented YouTube Music Innertube interface, not an official or guaranteed public streaming API. Upstream changes, regional availability, account restrictions, and protected stream formats can prevent playback. This initial implementation supports direct audio URLs returned by the player response; it does not decipher protected signature-cipher URLs. Stream URLs are temporary and are resolved again when a track is selected.

Use online playback in accordance with YouTube's applicable terms and rights in the content. Musik does not host or re-upload audio.

Lyrics availability and accuracy depend on LRCLIB's catalogue. LRC timestamps are currently stripped for readable display; live line-by-line lyric synchronisation is not implemented yet.

## Build

Open this repository in Android Studio and sync the Gradle project. The Android app module is `app`.

The online search, playback, and lyrics code has been committed, but this exact revision has not yet been verified by a successful Android build or device test. Do not treat it as a tested APK.

## Source reuse

The online provider is an independent integration based on the YouTube Music request patterns used by the original MUSIZZZ/ViTune-derived project. Any source code directly adapted from that project must retain its GPL-3.0 licensing and attribution, and this repository must remain license-compatible.
