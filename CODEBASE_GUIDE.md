# Juni codebase guide

This is the current map for future maintenance. Update this file and the relevant `docs/` page whenever a change alters the architecture, build, feature behavior, or troubleshooting steps. Do not leave the guide describing removed features as current behavior.

## Current project shape

- `app/`: Android application, platform integration, local library scanning, settings, playback service, widgets, Android Auto, and native JNI bridge.
- `shared/`: Kotlin/JVM shared models and utilities. Review callers before removing a shared dependency because Android and JVM source sets both use this module.
- `sharedUi/`: Compose player and shared screens/resources.
- `native/`: C/C++ DSP, audio, DSD, analyzer, and loop-mix implementations and their build scripts.
- `build-support/composeResources/`: plain-file source mirror used by CI to materialize Compose resources before Gradle.
- `.github/workflows/android.yml`: version resolution, signing setup, release APK build, artifact upload, and tag-triggered GitHub release.
- `docs/`: practical guides for building, architecture, feature work, debugging, queue performance, and offline/privacy boundaries.

## Important current behavior

- Images are switched off outside Settings: Coil, coil-svg and androidx.palette are removed (no image loader exists), artwork boxes are removed from lists, mini players, headers and Replay, animated cover art is disabled, and media metadata carries no artwork URI. Vector UI icons remain.
- App label: Juni. Production application ID: `com.nejuni.juni`; dev variant uses `com.nejuni.juni.dev`.
- The manifest requests `INTERNET` for optional Last.fm scrobbling and lyric translation/romanization. Lyrics are read from the audio file; remote lyric-provider selection and lookup have been removed. Local playback and embedded metadata remain on-device. The phone library scan queries Android MediaStore after checking `READ_MEDIA_AUDIO` (Android 13+) or `READ_EXTERNAL_STORAGE` (older versions); the selected local folder filters those indexed rows rather than recursively reading a SAF tree.
- The queue uses bounded preparation and batched edits to avoid eagerly creating work for every queued item.
- Settings can export the library as an M3U playlist. M3U entries may contain device-specific URIs/paths; portability depends on the player receiving the same storage access.
- Last.fm sign-in/scrobbling, lyric translation/romanization, and remote Replay enrichment are present in this source and can use the network. The player displays embedded lyrics and has no lyric-provider chooser or “saved with this download” source label. The ordinary crossfade is retained; review the actual player/settings sources before assuming Automix-related files are absent, because the current ZIP includes additional player visuals. The player progress bar's behavior is owned by the player UI. `PlaybackService.SessionPlayer` publishes queue-item metadata to Android system controls and ignores extractor-updated aggregate metadata so embedded lyric tags cannot become an OEM lyrics panel; in-app lyrics are still read directly from the audio URI.
- Bulk queue selection offers playlist and remove actions; it does not offer download for local songs. Lyrics video exports use Juni branding and save under Movies/Juni. The bottom navigation dock stays expanded while scrolling by default. `AppSettings.collapseBottomDockOnScroll` controls the optional collapse behavior; update its preference, `MainActivity`, settings row, and migration docs together if changing it.
- The local library's absent cached snapshot is represented as `null`, distinct from a cached empty list, so the first visit proceeds to MediaStore. See [latest source and requested fixes](docs/08-latest-source-and-requested-fixes.md).
- Settings > Miscellaneous > Share startup trace exports launch/playback milestones and the last uncaught exception stack trace. `StartupTrace` retains the crash report across process restarts and includes it in the next export, which helps diagnose playback-start failures even though a crashed process cannot open Settings.
- CI release tags use `vMAJOR.MINOR.PATCH`; the workflow derives the Settings version and Android version code. It uploads arm64-v8a, armeabi-v7a, and universal APKs as three separate unzipped artifacts. The Quick Settings playback tile waits for asynchronous saved-queue restoration before sending its transport command. See `docs/01-repository-build-and-release.md` before changing this logic.

## Build and package

Use JDK 17, Android SDK Platform 37, and the NDK/CMake versions requested by Gradle. On Windows, Android Gradle Plugin 8.10.1 currently warns that SDK 37 is newer than its tested SDK 36 range. Confirm current build status in the change notes before relying on a previous build result. On Windows:

```powershell
$env:ANDROID_HOME = 'C:\Android\Sdk' # replace with the local SDK directory
.\gradlew.bat assembleDebug
.\gradlew.bat assembleProdRelease
```

Debug builds both dev and prod flavors. Release artifacts land under `app/build/outputs/apk/prod/release/`; ABI splits are controlled with `-PapkAbis=arm64-v8a,armeabi-v7a`. A clean checkout may use the debug signing key for local release builds. CI publishing requires the four `RELEASE_*` signing secrets. Source ZIPs shared with the user must always exclude `.cxx`, `.git`, `.gradle`, `.idea`, and generated `build` directories. See the workflow and build guide for the exact names and tag behavior.

## Change discipline

1. Trace the feature from UI entry point through state, persistence, service/repository, and platform/native boundary.
2. Search all call sites and tests before removing a class or dependency. Remove dead UI, state, migration code, dependencies, manifest permissions, CI secrets, and documentation as one change where relevant.
3. Preserve local media URI permissions and playback behavior when changing the scanner or database.
4. For large collections/queues, avoid main-thread scans, eager full-queue preparation, and unbounded retained artwork/decoder state.
5. Build the affected Android variants. Do not claim device behavior from compilation alone.
6. Update this map and the relevant `docs/*.md` page with each substantive feature or architecture change.

## Guide index

- [Repository build and release](docs/01-repository-build-and-release.md)
- [Architecture and data flow](docs/02-architecture-and-data-flow.md)
- [Feature change checklist](docs/03-feature-change-checklist.md)
- [Bug hunting and verification](docs/04-bug-hunting-and-verification.md)
- [Performance and queue](docs/05-performance-and-queue.md)
- [Offline media and privacy](docs/06-offline-media-and-privacy.md)
- [Automix removal and crossfade](docs/07-automix-removal.md)
- [Latest source and requested fixes](docs/08-latest-source-and-requested-fixes.md)
