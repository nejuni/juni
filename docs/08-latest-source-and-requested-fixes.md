# Latest source baseline and fixes

The starting point for this update is the user-provided `juni-modified-updated.zip`. It is treated as the authoritative source, including its added and removed features; do not restore deleted files from an older checkout without a deliberate comparison.

## What was changed

- **First Local Music load:** `LocalMediaRepository.cachedLocalMusic()` returns `null` because this source has no persisted snapshot. `MainViewModel` interprets `null` as “perform the initial scan” and an empty list as “the scan found nothing.” Returning an empty list for both cases prevented the first scan.
- **Indexed audio results:** the MediaStore query no longer relies on `IS_MUSIC` as a gate. Android/vendor indexing can leave this advisory flag unset for valid audio. When “Filter non-music audio” is enabled, the repository applies its own duration, extension, and path checks. The phone library still depends on MediaStore indexing; selecting a folder filters those indexed results and is not a recursive SAF scan.
- **Last.fm login:** the login dialog now uses the app's liquid-glass backdrop, translucent surface, rounded border, and transparent text fields.
- **Scrobbling screen caption:** removed the explanatory ListenBrainz/Last.fm footer beneath the scrobbling controls from the screen and its translated string resources. This is a presentation change; it does not remove the Last.fm implementation.
- **Bottom navigation:** the dock remains expanded while scrolling by default. Settings > Appearance > “Collapse bottom dock while scrolling” turns the previous collapse behavior on or off. Its persisted preference is in `AppSettings`; `MainActivity` consumes it.
- **CI APK artifacts:** `.github/workflows/android.yml` uploads the arm64-v8a, armeabi-v7a, and universal APK files as three distinct artifacts. `archive: false` keeps each downloadable artifact as the `.apk` file, rather than wrapping it in a ZIP. Tagged Releases attach the same APKs.

## Verification notes

The Android build verifies Kotlin/resources and packages variants; it cannot verify that a particular device's media provider indexed a file or that an Android vendor exposes its `MediaStore` row. If Local Music stays empty after this fix, check Android's audio permission, the actual MediaStore visibility of a test track, and whether “Filter non-music audio” excludes its extension/path. For files only visible through a virtual document provider, a true recursive SAF implementation would be a separate feature.

When editing these areas, update this page, the matching architecture/build/privacy guides, and `CODEBASE_GUIDE.md` together. Source ZIPs delivered to the user must omit `.cxx` directories.


## December 9 follow-up: playback tile, lyrics, and share branding

- Quick Settings playback binds to the media session, then waits up to five seconds for the asynchronous persisted queue restore before sending Play/Pause. The broadcast remains alive while the service begins playback.
- The multi-select queue toolbar keeps Add to playlist and Remove; Download is removed because the queue contains local library songs. Other download functionality is unaffected.
- Lyrics now use the embedded audio-file lyrics path only. The provider chooser, provider-state enum, provider-source model, empty host plumbing, and provider/source strings have been removed. The “Lyrics saved with this download” caption is no longer shown for embedded lyrics. Translation and romanization controls remain separate features.
- Lyrics share/video output uses the Juni wordmark and existing Juni wave logo. Exported videos are named `juni-lyrics-…mp4` and saved to `Movies/Juni`.
- Rebuild the Android app after changing provider resource keys or the playback receiver; a source ZIP shared with the user must exclude `.cxx`.
