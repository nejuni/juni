# Automix removal and playback boundary

This page records removal of Automix's analysis and model-driven mixing pipeline from an earlier source baseline. The user-provided current ZIP has since reintroduced visual transition components named `AutoMix*` under `shared` and `sharedUi`; their presence means this page must not be read as saying every file or visual transition is gone. This build still retains the ordinary crossfade independently.

## Removed

- The analysis/model-driven Automix controls and pipeline are not present in this current source set.
- Some visual cover-transition components and historical localized strings remain. They do not imply that the ONNX analysis engine or loop-mix renderer is included.
- Track analysis scheduling and persistence, beat/downbeat tracking, vocal tracking, and analysis JNI.
- ONNX Runtime, the Beat This and vocal separation models, and model keep rules.
- LoopMix planning/session/renderer code, its native JNI/CMake target, and the Signalsmith-only vendor sources.
- Automix-only tests and persisted analysis/performance settings.

## Retained

- The regular crossfade duration setting and two-player handoff in `CrossfadeController`.
- Equalizer, spatial audio, loudness normalization, queue handling, local lyrics, and the rest of playback.
- Check the player code before describing current transition markers or labels; source revisions may reintroduce visual-only elements separately from audio analysis.

## System media controls

`PlaybackService.SessionPlayer` publishes metadata attached to the current queue item rather than ExoPlayer's aggregate metadata, which can merge tags parsed from the audio container. It sanitizes current/queued `MediaItem`s and sends the clean queue-item metadata for `onMediaMetadataChanged`; this prevents OEM media panels from exposing embedded lyrics. Embedded lyrics remain available in the app's lyrics view, which reads them directly from the local audio URI. Keep lyric text out of notification/lock-screen metadata unless that behavior is explicitly reintroduced.

## Future maintenance

For feature work, update this page, `CODEBASE_GUIDE.md`, and the relevant guide under `docs/`. Search all source sets, generated resource mirrors, Gradle dependencies, CMake targets, model assets, and translated strings before declaring a feature fully removed.
