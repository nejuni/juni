
# Juni

Juni is a music player for Android. It plays local music and can optionally stream audio from your private Backblaze B2 buckets. Song details, cover art and lyrics saved in local files are read on-device.

It is a community fork of BitChord, which means it is built on top of that project. The original authors keep the credit for their code. Sharavan Kumar maintains the changes and additions made in Juni.

## What you can do with it

- Browse and play your music, playlists and queue
- See lyrics and album art
- Export your music library as an M3U playlist
- Look back at your listening stats with Replay
- Share lyric cards and Replay cards
- Use Android Auto and home screen widgets
- Use USB audio, bit-perfect output, DSD and audio effects, if your device supports them

## Local playback and optional network features

Local playback, library scanning, embedded lyrics, and local listening history work without internet. Network access is used only when you connect a B2 bucket for remote streaming or sign in to Last.fm for scrobbling.

Juni does not search lyrics online, translate or romanize lyrics, or download B2 audio into the phone's library. B2 tracks are indexed by path and streamed when played. Last.fm is optional.

## Private Backblaze B2

Add a bucket-scoped, read-only B2 application key with `listFiles` and `readFiles` capabilities. Juni stores the credentials encrypted using Android Keystore, indexes file paths and metadata in a private SQLite database, and streams audio from B2. Multiple buckets remain separate and nested folders are browsable. B2 account export/import is encrypted with a password chosen by the user; that password is not recoverable.

## Last.fm build configuration

Set the GitHub Actions repository secrets `LASTFM_API_KEY` and `LASTFM_SECRET` to enable Last.fm sign-in in release builds. For local builds, put the same properties in the ignored `local.properties` file. User session keys are encrypted on-device.

## App details

| Item | Detail |
| --- | --- |
| App name | Juni |
| Application ID | `com.nejuni.juni` |
| Works on | Android 8.0 (API 26) and newer |
| Maintainer | [Sharavan Kumar](https://github.com/nejuni) |
| Email | <ume@aster.cx> |

## Moving from an older version

Juni has a new application ID, so Android installs it as a separate app. It will not update your older app, and your data will not move over by itself.

If you want to keep your data, export it from the old app and then import it into Juni.

## Building the app

This part is for developers.

### What you need

- JDK 17
- Android SDK with Platform 37, plus the Android 36 platform and build tools that the project needs
- Android NDK and CMake, in the versions picked by the project's Gradle and CMake settings

