# Private cloud playback and Last.fm

## First screen and navigation

`MainActivity.kt` launches into `JuniHomeScreen`. It no longer opens the local folder or requests media permission until the user chooses Local, a local tab, or a local-library shortcut. The persistent player/navigation dock remains the existing five-item Songs, Albums, Search, Artists, and Folders bar.

The Home screen's Cloud action opens Settings → Cloud. Settings categories are laid out as a two-column grid in `SettingsSheet.kt`; the Cloud card opens `B2CloudScreen`.

## B2 account security and storage

`B2CloudRepository` owns account operations, API calls, scanning, encrypted export/import, and the local index. It supports multiple bucket-scoped keys. Credentials are encrypted with AES-GCM using a key held by Android Keystore, in the app's no-backup private directory. Export files use PBKDF2-HMAC-SHA256 and AES-GCM with a user password; they contain credentials, so never remove the encryption or log the export contents.

Create B2 application keys scoped to one bucket and limited to `listFiles` and `readFiles`. B2 returns bucket details for an appropriately scoped key. The app must not request write or delete capabilities.

## Scanning and browsing

`startScan()` runs in an app-level coroutine scope (leaving the screen or playing a song does not stop it) and has two phases. **Listing:** it walks the B2 file-name API page by page (1000 names per call) and commits every page to the private SQLite `b2_library.db` immediately, so songs appear and are playable while listing continues; rows for files no longer in the bucket are removed at the end. **Metadata:** it then reads tracks strictly ONE AT A TIME. For each track it reads embedded lyrics and the cover/tags (title, artist, album, duration) through bounded HTTP Range requests (`RangeSource`, also used as the `MediaDataSource` for `MediaMetadataRetriever`, so there is no unbounded `setDataSource(url)` call). Every read has connect/read timeouts and each track has a 30 s hard deadline, so one slow file cannot stall the scan. Each result is saved the moment it finishes: lyrics and tags in SQLite, artwork under app-private `filesDir/b2-artwork/<account>/`. A `meta_scanned` flag marks tracks already tried (even when nothing was found), so a rescan resumes where it stopped and skips finished files; changed files (size/upload time) are re-read. Progress is exposed as `B2CloudRepository.scanState`, and `libraryVersion` ticks after every saved track so the list refreshes (throttled in the UI). Audio itself is never saved by this path. Playback does not cancel the scan; the per-track reads are small, single-connection range requests. If lyrics were not found during scanning and the track was never scanned, the lyrics view retries a bounded read.

B2 v3/v4 `b2_authorize_account` returns restricted-key buckets as `{id, name}` (not `bucketId`/`bucketName`); `authorize()` reads both shapes. Reading only the old names made bucket-scoped keys fall through to `b2_list_buckets`, which a read-only key (no `listBuckets`) cannot call, so adding the bucket failed.

Audio extensions currently indexed are listed in `B2CloudRepository.AUDIO_EXTENSIONS`. To support a format, confirm Media3/FFmpeg playback support as well as the scan extension list. Remote files need the same authenticated stream URL; don't treat an unknown extension as playable based only on its name.

## Last.fm

The Last.fm client, timer, and durable retry queue are under `data/scrobbling`. The app reads `LASTFM_API_KEY` and `LASTFM_SECRET` from either Gradle environment variables or local Gradle properties. GitHub Actions passes the repository secrets with those exact names into the release build. The user's session key and username are stored in a separate Android-Keystore-encrypted file. The Extras settings page opens sign-in, enable/disable, and sign-out controls.

`PlaybackService` feeds track changes and play/pause state to `ScrobbleManager`. Once a listen reaches the Last.fm threshold, `LastFmScrobbleQueue` commits its metadata to private SharedPreferences before attempting delivery. The stored account ID is a session-key fingerprint; the session key itself is not in the queue. A WorkManager job waits for a connected network, submits queued listens, and retries temporary failures with bounded exponential backoff. The queue is capped at 500 events and eight delivery attempts; sign-out clears it and cancels its worker. Now-playing updates remain best-effort and are not queued. Review Media3 transition behavior carefully: crossfade handoffs and source-quality replacements can represent the same song, and must not be double-scrobbled. Last.fm requires network connectivity; local playback does not.

The supplied patch adds this Last.fm offline outbox; it does not change the Last.fm API endpoint or authentication protocol. Patch 080 separately fixes ListenBrainz JSON escaping.

## Permission and privacy boundary

Internet permission is required for B2 and Last.fm. Local-only users may leave both features unconfigured. Do not upload local files, lyrics, or artwork as part of cloud playback or scrobbling. Last.fm receives only track metadata needed for `track.updateNowPlaying` and `track.scrobble`.

## Maintenance checklist

- Keep bucket account IDs attached to every indexed row and query.
- Keep API keys bucket-scoped and read-only.
- Never include `.cxx`, build outputs, or signing material in source ZIPs.
- Verify deep folder navigation, pagination across more than one B2 page, expired-token renewal, and HTTP playback using a real private bucket before release.
- Verify Last.fm login, sign-out, play/pause threshold timing, track skips, repeats, and service crossfades before release.

## CI APK downloads

The Android workflow uploads each ABI APK as an individual artifact with `actions/upload-artifact@v7` and `archive: false`. GitHub names each artifact after the APK filename and serves it as a standalone `.apk` download rather than wrapping it in a ZIP. Tagged releases also attach those same three APK files directly.
