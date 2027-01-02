# juni — Minimal Music Library & Player

Dependency-free Android music player (pure Java, zero external libraries) engineered for ultra-low RAM usage, instant startup, long reading comfort, and full local playback control.

## App Details

| Item | Detail |
| --- | --- |
| App name | **juni** |
| Application ID | `com.juni.nejuni` |
| Minimum Android | Android 8.0 (API 26) |
| Target Android | Android 16 (API 36) |
| Architecture | Pure Java 17 + Android SDK (zero third-party runtime dependencies) |

## Features

### Library & Browsing
- **Folders, Songs, Albums, Artists & Playlists**: Fast SQLite cursor-backed browsing with instant sorting (`Name A–Z`, `Year`, `Track number`, `Duration`, `Date added`, etc.) and `H:MM:SS` total hours display across folders, albums, artists, and playlists.
- **SAF Folder Scanner**: Non-blocking background library indexer reading ID3v1/ID3v2, FLAC/OGG/Opus Vorbis comments, MP4/M4A atoms, WAV chunks, and Matroska metadata, plus `.lrc` sidecar files.
- **Multi-Select Batch Actions**: Select multiple songs/albums/folders to Play, Queue, Favourite, or Add to playlist.
- **Playlists & M3U Support**: Create, rename, drag-to-reorder, import, and export `.m3u` playlists, plus built-in **Favourites**.
- **Contextual Popup Search**: Floating search button across Library, Queue, and Settings with highlighted matching terms and jump-to-row.
- **Finger-Following Horizontal Swipes**: Swipe smoothly between `Queue <-> Player <-> Folders <-> Songs <-> Albums <-> Artists <-> Playlists`.

### Playback & Audio Engine
- **Gapless Playback**: Pre-prepares consecutive tracks via `MediaPlayer.setNextMediaPlayer()` for seamless transitions without audio gaps (toggleable in Settings).
- **Loudness Normalization**: Balances volume across older/newer recordings using Android `LoudnessEnhancer` and embedded `REPLAYGAIN_TRACK_GAIN` metadata (toggleable in Settings).
- **Built-in Equalizer & Bass Boost**: Live 5-band Equalizer with system presets, custom levels, and Bass Boost.
- **Queue Management**: Drag-to-reorder rows, track progress counter (`1 / 59 · H:MM:SS`), **Select** mode (`Add to playlist` / `Remove from queue`), **Clear** (`Clear upcoming` / `Clear played history`), and single-tap undo banner.
- **Persistent Queue**: Remembers your queue, shuffle/repeat mode, and exact track position across Stop, background eviction, or swiping from Recents (configurable in Settings).
- **Bluetooth & Headset Multi-Click Controls**: Single click = Play/Pause, Double click = Next, Triple click = Previous (`KEYCODE_HEADSETHOOK` / `KEYCODE_MEDIA_PLAY_PAUSE`), plus dedicated media key and auto-pause-on-unplug support.
- **Sleep Timer**: Timer presets with optional gradual **30-second fade-out** or stop-after-current-track mode.

### Lyrics & Long-Reading Comfort
- **Offline Karaoke & Syllable Lyrics**: Supports standard LRC, Enhanced A2 (`<mm:ss.xx>`), inline timestamps, BetterLyrics paired closing stamps (`<t1><t2>`), `[bg:...]` backing vocals, duets (`{align:end}`, `v1:`/`v2:`), RTL alignment, instrumental gap indicators, feathered wavefront sweep, word lift, and held-word letter bloom.
- **Smart Gesture Controls**: Dedicated full-screen Lyrics mode where **swipe up** smoothly reveals transport controls (auto-hides after 3s) and **swipe down** hides them immediately — keeping scrolling and taps distraction-free.
- **Keep Screen Awake on Lyrics**: Automatically prevents screen sleep while actively playing lyrics (toggleable in Settings).
- **Online Lyrics Finder & Tag Embedder**: Search online lyric providers (`LRCLIB`, `SimpMusic`, etc.), preview synced/plain type, edit or **Paste lyrics**, and embed lyrics directly into audio file tags (`TagEditor`).
- **Scientifically Tuned Eye-Strain Themes**: Includes **Classic**, **AMOLED Black**, and **7 low-eye-strain themes** designed around controlled contrast ratios (7:1–12:1), reduced halation, and warm/desaturated spectra (**OLED Reading**, **Solarized Dark**, **Gruvbox Warm**, **Nord Soft**, **Amber Night**, **Everforest Dark**, **Rose Pine Moon**), plus a **Pure AMOLED `#000000`** override toggle and custom **Accent Color** swatches + hex picker.

### History, Backup & System Integration
- **Listening History & Replay Stats**: On-device SQLite tracking (`History & Replay` icon in top-right header and Settings) showing **Total Listened**, **Biggest Day**, **Top Artist**, **Top Album**, **Top Song**, **Recently Played**, and **Most Played** lists.
- **Encrypted Full Backup**: **Export / Import everything (encrypted)** saves settings, playlists, favourites, queue, EQ, listening history, cloud accounts with their keys and tokens, and the Last.fm login in one `.junibak` file locked with a passphrase (AES-256-GCM, PBKDF2-SHA256 600,000 rounds). Export asks for the passphrase twice, import once.
- **Single-File JSON Backup & Restore**: Export and import playlists, favourites, saved queue, settings, EQ curves, and listening history from **Settings -> BACKUP & DATA** (compatible with legacy backups).
- **Last.fm & Libre.fm Scrobbling**: Session auth, Now Playing updates, configurable duration/delay thresholds, primary-artist stripping, and persistent offline outbox retry queue.
- **Home-Screen Widgets & Quick Settings Tile**: **juni Bar (4×1/4×2)** and **juni Compact (2×2)** home widgets plus a **Quick Settings Tile** to resume/pause your last queue without opening the app.
- **"Open With" Audio Support**: Tap any local audio file in a file manager to play immediately in **juni** (`ACTION_VIEW` / `CATEGORY_APP_MUSIC`), paired with high-resolution cover art on Lock Screen & Live Notifications.

## GitHub Actions & Release Signing

Push to `main`/`master` builds `juni.apk` as an artifact; pushing a `v*` tag (e.g. `v1.4.0`) or dispatching with a tag publishes a signed GitHub Release.

Configure these repository secrets in **Settings -> Secrets and variables -> Actions**:
- `RELEASE_KEYSTORE_BASE64` (or `KEYSTORE_BASE64`)
- `RELEASE_STORE_PASSWORD` (or `KEYSTORE_PASSWORD`)
- `RELEASE_KEY_ALIAS` (or `KEY_ALIAS`)
- `RELEASE_KEY_PASSWORD` (or `KEY_PASSWORD`)
- `LASTFM_API_KEY` *(optional, enables bundled Last.fm scrobbling)*
- `LASTFM_SECRET` *(optional)*

## Cloud mode (Backblaze B2 / Tigris / Storj / Cloudflare)

On first launch juni asks whether your music is on this phone or in the cloud. For the cloud, index
the folder with `tools/lib.py` (Termux), upload it with rclone, and connect with a Backblaze B2 key, Tigris or Storj access keys or a
Cloudflare Worker (`tools/worker.js`). Details are in `tools/CLOUD.md`. Thumbnails are now 256 px
(JPEG q88, 8-bit colour); the first launch after updating re-reads covers once to rebuild them.
