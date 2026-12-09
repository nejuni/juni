# Offline media and privacy

Local playback, embedded metadata/lyrics/artwork, listening statistics, and M3U export work on-device. This build also requests `INTERNET` for optional features including Last.fm scrobbling, online lyric lookup, translation/romanization, and remote enrichment. Music files are played locally; the existence of the permission does not mean the library is uploaded. Review the individual feature and provider code before making privacy claims or changing permissions.

## Storage access

The phone's Local Music page uses Android MediaStore after checking the relevant audio/storage permission. A selected SAF folder URI is currently used to filter indexed MediaStore paths; it is not recursively scanned as an independent source. Files shown in a file manager can be absent if they have not entered MediaStore, if the provider uses a virtual document URI, or if the app's grant/permission does not expose the matching row. The `cachedLocalMusic()` result is nullable to ensure an absent cache triggers the first MediaStore scan instead of showing a false empty library.

For broader provider support, a future scanner should use document IDs/content URIs and stream metadata/artwork rather than assuming filesystem paths. That would be a deliberate scanner redesign; the current MediaStore path filter is not equivalent to recursively scanning a granted tree.

## Export and stored data

M3U is a playlist reference format, not a copy of audio files. Entries may be absolute paths or content URIs and can be device-specific; another app may not have permission to resolve them. Local listening history, settings, scanner metadata, and thumbnail cache remain on-device unless the user explicitly exports data through an app feature.

When changing an online provider, update the manifest, privacy explanation, README, feature docs, and review its network-capable dependencies and user-visible controls together. Update this document and `CODEBASE_GUIDE.md` when permissions or storage behavior changes.
