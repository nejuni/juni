# Offline media and privacy

Local playback, library scanning, embedded metadata/lyrics/artwork, local listening statistics/Replay, and local M3U export work offline. The app requests `android.permission.INTERNET` for optional private Backblaze B2 streaming and optional Last.fm scrobbling. Remote lyric search, lyric translation/romanization, and remote Replay enrichment are not included.

## Storage access

Folder scanning uses Android's Storage Access Framework (SAF), which gives the app access only to selected document trees. Persisted grants are device/provider-specific and can be revoked by the user, provider, or uninstall. Files may be visible in a file manager but inaccessible to Juni until the relevant folder tree is granted to the app. For distributed libraries, grant each storage root or a common parent available from the document provider.

Scans should use document IDs/content URIs and stream metadata/artwork rather than assuming filesystem paths. A MediaStore query may be used as a last-resort fallback where the provider or user flow calls for it; SAF is the direct source of truth for an explicitly granted tree.

## Export and stored data

M3U is a playlist reference format, not a copy of audio files. Entries may be absolute paths or content URIs and can be device-specific; another app may not have permission to resolve them. Local listening history, settings, scanner metadata, and thumbnail cache remain on-device unless the user explicitly exports data through an app feature.

Network data is limited to user-configured B2 API calls/audio streams and Last.fm track metadata for scrobbling. No local audio is uploaded. B2 keys and Last.fm session keys are encrypted at rest. See [private cloud and Last.fm](08-private-cloud-and-lastfm.md) for data flow and maintenance notes. Update this document and `CODEBASE_GUIDE.md` whenever those boundaries change.
