
# Juni

Juni is an offline music player for Android. It plays the music that is already on your phone, and reads the song details, cover art and lyrics saved inside your files.

Juni does not ask for internet or network permissions.

It is a community fork of BitChord, which means it is built on top of that project. The original authors keep the credit for their code. Sharavan Kumar maintains the changes and additions made in Juni.

## What you can do with it

- Browse and play your music, playlists and queue
- See lyrics and album art
- Export your music library as an M3U playlist
- Look back at your listening stats with Replay
- Share lyric cards and Replay cards
- Use Android Auto and home screen widgets
- Use USB audio, bit-perfect output, DSD and audio effects, if your device supports them

## What works offline

Playing music, scanning your library, showing lyrics saved in your files and keeping your listening stats all work without internet.

The offline app does not include online streaming, online lyric search, translation or romanization (writing lyrics in English letters), Canvas or Last.fm.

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

