# Architecture and data flow

## Modules

- `app` owns Android lifecycle, permissions, SAF folder grants, MediaStore fallback, playback service, notification/session, persistence, widgets, Android Auto, and JNI integration.
- `shared` contains cross-platform models and reusable Kotlin/JVM code. Its Android and JVM source sets share selected implementations.
- `sharedUi` contains the Compose player and common UI surfaces. `PlayerHost` and `PlayerPlatform` bridge shared UI to platform operations.
- `native` contains any shared native audio code. `app/src/main/cpp` contains DSD and bit-perfect Android output implementations; there is no track-analysis or loop-mix native pipeline.

## Local library path

The Android phone build checks for `READ_MEDIA_AUDIO` on Android 13+ or `READ_EXTERNAL_STORAGE` on older Android, then queries `MediaStore.Audio.Media` on `Dispatchers.IO`. A selected folder URI is converted to a filesystem path and filters MediaStore rows; this source does not recursively enumerate that SAF tree. Android's media index therefore determines which local files are discoverable. The initial cached snapshot is nullable: `null` means query MediaStore, while an empty list means a real cached empty result. Keep that distinction when adding cache persistence. A granted folder can filter results but does not independently make unindexed provider files appear.

## Playback and queue

`MainActivity`/`MainViewModel` coordinate visible state; `PlayerConnection` binds to `PlaybackService`; queue editing/planning and playback state are in `app/src/main/java/com/mus/io/playback/`. Shared player UI is in `sharedUi/.../ui/player/`. Avoid moving file IO, metadata reads, artwork decoding, or queue-wide preparation onto the UI/audio thread.

The queue uses a small preparation window and incremental batched additions. Follow `05-performance-and-queue.md` before changing window sizes or queue persistence.

## Lyrics, stats, and export

Embedded tags are read from local files by the app's lyrics adapter; online lyric providers and translation/romanization are also present and may use network access. Last.fm sign-in/scrobbling and its retry outbox are under `app/src/main/java/com/mus/io/data/scrobbling/`. Listening stats are stored locally and feed Replay. M3U export is implemented in `app/src/main/java/com/mus/io/data/M3uExporter.kt` and surfaced from settings.

## Settings and migrations

`AppSettings` is the central Android settings registry and SharedPreferences migration boundary. When removing a setting, remove its UI/state/writer/reader and migrate or clear stale persisted keys so old installs do not resurrect removed behavior. Avoid deleting user data that is unrelated to the removed setting.

For exact build/permission details, see `01-repository-build-and-release.md` and `06-offline-media-and-privacy.md`.

## Crossfade and removed Automix

Playback keeps ordinary crossfade in `app/src/main/java/com/mus/io/playback/CrossfadeController.kt`. Check this source ZIP's player and native directories before removing or documenting Automix-related files; the latest source has additional player/visual components beyond the earlier offline-only codebase.

The Android media session publishes the track's normal metadata. Do not publish lyric lines through `MediaMetadata.subtitle`; lyric display remains an in-app surface.
