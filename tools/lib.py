#!/usr/bin/env python3
"""
lib.py - index a music folder for the juni app (runs in Termux or any Python 3).

    python lib.py MUSIC_DIR                 # writes ./juni_out
    python lib.py MUSIC_DIR -o /sdcard/juni_out
    python lib.py MUSIC_DIR --no-thumbs     # skip thumbnails (no Pillow needed)

Setup in Termux (once):
    termux-setup-storage              # lets Termux read /sdcard
    pkg install python python-pillow
    pip install mutagen

Walks MUSIC_DIR recursively and, for every audio file, reads ALL text tags
(title, artist, album artist, album, year, track, disc, genre, composer,
comment, lyrics, ReplayGain and every other tag found), the audio properties
(duration, bitrate, sample rate, bit depth, channels), and the embedded cover.

Output folder:
    library.json      one entry per song (this is what the app downloads)
    covers/           the ORIGINAL embedded image, byte-for-byte, de-duplicated
    thumbs/           small JPEG for lists (needs Pillow; app falls back to covers/)
    lyrics/           embedded or sidecar (.lrc) lyrics, one file per song
    unprocessed.txt   files mutagen could not read, or read without any tags
    dsd_skipped.txt   .dsf / .dff / .dsd files (skipped on purpose)

Some clouds (Supabase) reject file names in other scripts or with symbols such as [ # or a curly
quote. Those files get an English-letter name in the cloud only. Your files are not renamed, and
titles, artists and albums stay in their own language. Use --keep-names to turn this off.

Upload everything with the generated script (it needs rclone):
    sh juni_out/upload.sh remote:BUCKET
"""
import argparse
import base64
import hashlib
import io
import json
import os
import re
import shlex
import sys
import time
import unicodedata
from datetime import datetime, timezone

try:
    import mutagen
    from mutagen.id3 import ID3
    from mutagen.mp4 import MP4Tags
    from mutagen.flac import FLAC, Picture
except ImportError:
    sys.exit("mutagen is missing. Install it with:  pip install mutagen")

try:
    from PIL import Image
    RESAMPLE = getattr(getattr(Image, "Resampling", Image), "LANCZOS")
except ImportError:  # thumbnails are optional
    Image = None
    RESAMPLE = None

AUDIO_EXT = {".mp3", ".flac", ".m4a", ".m4b", ".mp4", ".aac", ".ogg", ".oga",
             ".opus", ".wav", ".aif", ".aiff"}
DSD_EXT = {".dsf", ".dff", ".dsd"}
# audio the app cannot play, listed so nothing disappears silently
OTHER_AUDIO_EXT = {".wma", ".ape", ".wv", ".mka", ".mpc", ".tta", ".ac3",
                   ".dts", ".amr", ".mid", ".midi", ".webm", ".3ga", ".m4p"}
FOLDER_COVER_NAMES = ("cover", "folder", "front", "albumart", "album", "art")
IMAGE_EXT = (".jpg", ".jpeg", ".png", ".webp")
SKIP_BIN_FRAMES = {"APIC", "GEOB", "PRIV", "UFID", "MCDI", "SYLT", "ETCO",
                   "RVA2", "RVAD", "EQU2", "POPM", "PCNT", "OWNE", "COMR",
                   "ASPI", "SEEK", "AENC", "ENCR", "GRID", "LINK", "POSS",
                   "RBUF", "RVRB", "SYTC", "CRM", "CHAP", "CTOC"}
RE_LRC = re.compile(r"\[\d{1,3}:\d{2}")
# characters every supported cloud accepts in a file or folder name
RE_SAFE = re.compile(r"[A-Za-z0-9_!\-.*'() &$@=;:+,]+")


def safe_name(name, is_file):
    """Keep a plain name as it is; otherwise build an English-letter one that stays unique."""
    if RE_SAFE.fullmatch(name):
        return name
    stem, ext = os.path.splitext(name) if is_file else (name, "")
    # NFKD turns accented letters (e.g. Spanish) into plain letter + accent, which is then dropped
    plain = unicodedata.normalize("NFKD", stem).encode("ascii", "ignore").decode("ascii")
    plain = re.sub(r"[^A-Za-z0-9 _-]+", "", plain).strip(" -_")[:80] or ("song" if is_file else "folder")
    tag = hashlib.sha1(name.encode("utf-8", "surrogateescape")).hexdigest()[:8]
    return "%s_%s%s" % (plain, tag, ext.lower() if RE_SAFE.fullmatch(ext or "x") else "")


def safe_path(rel):
    parts = rel.split("/")
    return "/".join(safe_name(p, i == len(parts) - 1) for i, p in enumerate(parts))


def write_upload_script(out_dir, root, prefix, uploads):
    """upload.sh: files keep their place on the phone; only the name in the cloud may differ."""
    same = [rel for rel, cloud in uploads if cloud == rel]
    renamed = [(rel, cloud) for rel, cloud in uploads if cloud != rel]
    listing = os.path.join(out_dir, "same_names.txt")
    with open(listing, "w", encoding="utf-8", errors="surrogateescape") as fh:
        fh.write("".join(rel + "\n" for rel in same))
    q = shlex.quote
    lines = [
        "#!/bin/sh",
        "# usage: sh upload.sh remote:BUCKET",
        'DEST="${1%/}"',
        '[ -n "$DEST" ] || { echo "usage: sh upload.sh remote:BUCKET"; exit 1; }',
        "FAIL=0",
        # one recursive listing: fewer requests, and avoids DBByte's folder warnings
        "export RCLONE_FAST_LIST=true",
    ]
    base = '"$DEST"/' + q(prefix) if prefix else '"$DEST"'
    if same:
        lines.append("rclone copy %s %s --files-from-raw %s --progress || FAIL=1"
                     % (q(root), base, q(listing)))
    for i, (rel, cloud) in enumerate(renamed, 1):
        lines.append("echo %s" % q("renamed file %d of %d" % (i, len(renamed))))
        target = (prefix + "/" + cloud) if prefix else cloud
        lines.append('rclone copyto %s "$DEST"/%s || FAIL=1' % (q(os.path.join(root, rel)), q(target)))
    lines.append('rclone copy %s "$DEST" --exclude "*.txt" --exclude "*.sh" --exclude "lyrics/**" --progress || FAIL=1'
                 % q(out_dir))
    # .lrc has no known type; some clouds (DBByte) refuse it unless it is sent as text
    lrc = q(os.path.join(out_dir, "lyrics"))
    lines.append('[ ! -d %s ] || rclone copy %s "$DEST"/lyrics --header-upload "Content-Type: text/plain" '
                 '--progress || FAIL=1' % (lrc, lrc))
    lines.append('[ "$FAIL" = 0 ] && echo "Upload finished" || echo "Some uploads failed: run again"')
    with open(os.path.join(out_dir, "upload.sh"), "w", encoding="utf-8", errors="surrogateescape") as fh:
        fh.write("\n".join(lines) + "\n")
    return len(renamed)


def clean(s):
    """Make any string safe for JSON/UTF-8 (bad filename bytes, lone surrogates)."""
    if s is None:
        return ""
    if not isinstance(s, str):
        s = str(s)
    return s.encode("utf-8", "replace").decode("utf-8").replace("\x00", "").strip()


def first_int(s):
    m = re.match(r"\s*(\d+)", str(s)) if s is not None else None
    return int(m.group(1)) if m else 0


def split_pair(s):
    """'3/12' -> (3, 12); '3' -> (3, 0)."""
    if s is None:
        return 0, 0
    parts = str(s).split("/", 1)
    return first_int(parts[0]), (first_int(parts[1]) if len(parts) > 1 else 0)


def year_of(s):
    m = re.search(r"(1[0-9]{3}|2[0-9]{3})", str(s or ""))
    return int(m.group(1)) if m else 0


def sniff(data):
    """Return the file extension of an image from its first bytes, or None."""
    if data[:3] == b"\xff\xd8\xff":
        return "jpg"
    if data[:8] == b"\x89PNG\r\n\x1a\n":
        return "png"
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "webp"
    if data[:4] == b"GIF8":
        return "gif"
    if data[:2] == b"BM":
        return "bmp"
    return None


# --------------------------------------------------------------------- tags

def read_id3(tags):
    """ID3 (mp3, wav, aiff). Returns (fields, raw, lyrics, picture_bytes)."""
    f, raw, lyrics, pics = {}, {}, "", []
    for key, frame in tags.items():
        fid = getattr(frame, "FrameID", key)[:4]
        if fid == "APIC":
            pics.append((getattr(frame, "type", 0), bytes(frame.data)))
            continue
        if fid == "USLT":
            if not lyrics:
                lyrics = clean("\n".join(frame.text) if isinstance(frame.text, list) else frame.text)
            continue
        if fid in SKIP_BIN_FRAMES or not hasattr(frame, "text"):
            continue
        if fid == "TCON":
            text = ", ".join(getattr(frame, "genres", []) or [str(frame)])
        else:
            text = " / ".join(clean(t) for t in frame.text)
        raw[clean(key)] = clean(text)
    g = lambda k: raw.get(k, "")
    f["title"], f["artist"], f["albumartist"] = g("TIT2"), g("TPE1"), g("TPE2")
    f["album"], f["genre"], f["composer"] = g("TALB"), g("TCON"), g("TCOM")
    f["year"] = year_of(g("TDRC") or g("TYER") or g("TDOR") or g("TORY"))
    f["track"], f["tracktotal"] = split_pair(g("TRCK"))
    f["disc"], f["disctotal"] = split_pair(g("TPOS"))
    comment = next((v for k, v in raw.items() if k.startswith("COMM")), "")
    f["comment"] = comment
    f["replaygain_track_gain"] = next(
        (v for k, v in raw.items() if k.upper() == "TXXX:REPLAYGAIN_TRACK_GAIN"), "")
    f["replaygain_album_gain"] = next(
        (v for k, v in raw.items() if k.upper() == "TXXX:REPLAYGAIN_ALBUM_GAIN"), "")
    return f, raw, lyrics, pics


def read_mp4(tags):
    f, raw, lyrics, pics = {}, {}, "", []
    for key, val in tags.items():
        if key == "covr":
            for c in val:
                pics.append((3, bytes(c)))
            continue
        if key == "\xa9lyr":
            lyrics = clean("\n".join(str(v) for v in val))
            continue
        items = val if isinstance(val, list) else [val]
        out = []
        for v in items:
            if isinstance(v, tuple):
                out.append("/".join(str(x) for x in v if x))
            elif isinstance(v, bytes):
                out.append(v.decode("utf-8", "replace"))
            elif isinstance(v, (str, int)):
                out.append(str(v))
        raw[clean(key)] = clean(" / ".join(out))

    def pick(*keys):
        for k in keys:
            if raw.get(k):
                return raw[k]
        return ""

    f["title"], f["artist"] = pick("\xa9nam"), pick("\xa9ART")
    f["albumartist"], f["album"] = pick("aART"), pick("\xa9alb")
    f["genre"], f["composer"] = pick("\xa9gen"), pick("\xa9wrt")
    f["comment"] = pick("\xa9cmt")
    f["year"] = year_of(pick("\xa9day"))
    f["track"], f["tracktotal"] = split_pair(pick("trkn"))
    f["disc"], f["disctotal"] = split_pair(pick("disk"))
    f["replaygain_track_gain"] = next(
        (v for k, v in raw.items() if k.lower().endswith("replaygain_track_gain")), "")
    f["replaygain_album_gain"] = next(
        (v for k, v in raw.items() if k.lower().endswith("replaygain_album_gain")), "")
    return f, raw, lyrics, pics


def read_vorbis(tags, flac_pictures=None):
    """FLAC / Ogg Vorbis / Opus: key -> [values]."""
    f, raw, lyrics, pics = {}, {}, "", []
    for key in tags.keys():
        k = key.lower()
        vals = tags.get(key)
        if k == "metadata_block_picture":
            for b64 in vals:
                try:
                    p = Picture(base64.b64decode(b64))
                    pics.append((p.type, bytes(p.data)))
                except Exception:
                    pass
            continue
        if k in ("lyrics", "unsyncedlyrics") and not lyrics:
            lyrics = clean("\n".join(vals))
            continue
        raw[clean(k)] = clean(" / ".join(clean(v) for v in vals))
    for p in flac_pictures or []:
        pics.append((p.type, bytes(p.data)))
    g = lambda *ks: next((raw[k] for k in ks if raw.get(k)), "")
    f["title"], f["artist"] = g("title"), g("artist")
    f["albumartist"] = g("albumartist", "album artist")
    f["album"], f["genre"] = g("album"), g("genre")
    f["composer"], f["comment"] = g("composer"), g("comment", "description")
    f["year"] = year_of(g("date", "year", "originaldate"))
    f["track"], f["tracktotal"] = split_pair(g("tracknumber", "track"))
    if not f["tracktotal"]:
        f["tracktotal"] = first_int(g("tracktotal", "totaltracks"))
    f["disc"], f["disctotal"] = split_pair(g("discnumber", "disc"))
    if not f["disctotal"]:
        f["disctotal"] = first_int(g("disctotal", "totaldiscs"))
    f["replaygain_track_gain"] = g("replaygain_track_gain")
    f["replaygain_album_gain"] = g("replaygain_album_gain")
    return f, raw, lyrics, pics


def best_picture(pics):
    """Prefer the front cover (type 3), else the largest image."""
    if not pics:
        return b""
    front = [d for t, d in pics if t == 3 and d]
    pool = front or [d for _, d in pics if d]
    return max(pool, key=len) if pool else b""


def folder_cover(folder):
    try:
        names = os.listdir(folder)
    except OSError:
        return b""
    low = {n.lower(): n for n in names}
    for base in FOLDER_COVER_NAMES:
        for ext in IMAGE_EXT:
            if base + ext in low:
                try:
                    with open(os.path.join(folder, low[base + ext]), "rb") as fh:
                        return fh.read()
                except OSError:
                    pass
    return b""


# ------------------------------------------------------------------- output

class Out:
    def __init__(self, root, thumb_px, thumbs):
        self.root = root
        self.thumb_px = thumb_px
        self.thumbs = thumbs and Image is not None
        for d in ("covers", "thumbs", "lyrics"):
            os.makedirs(os.path.join(root, d), exist_ok=True)
        self.seen = {}  # sha -> (cover_rel, thumb_rel, w, h)

    def cover(self, data):
        """Write the original image once. Returns (cover, thumb, w, h)."""
        if not data:
            return "", "", 0, 0
        ext = sniff(data)
        if not ext:
            return "", "", 0, 0
        sha = hashlib.sha1(data).hexdigest()[:16]
        if sha in self.seen:
            return self.seen[sha]
        cover_rel = "covers/%s.%s" % (sha, ext)
        with open(os.path.join(self.root, cover_rel), "wb") as fh:
            fh.write(data)
        thumb_rel, w, h = "", 0, 0
        if Image is not None:
            try:
                img = Image.open(io.BytesIO(data))
                w, h = img.size
                if self.thumbs:
                    thumb_rel = "thumbs/%s.jpg" % sha
                    t = img
                    if t.mode not in ("RGB", "L"):
                        t = t.convert("RGB")
                    short = min(w, h)
                    if short > self.thumb_px:
                        s = self.thumb_px / float(short)
                        t = t.resize((max(1, round(w * s)), max(1, round(h * s))), RESAMPLE)
                    t.convert("RGB").save(os.path.join(self.root, thumb_rel), "JPEG",
                                          quality=88, optimize=True)
            except Exception:
                thumb_rel = ""
        self.seen[sha] = (cover_rel, thumb_rel, w, h)
        return self.seen[sha]

    def lyrics(self, sid, text):
        if not text.strip():
            return ""
        rel = "lyrics/%s.%s" % (sid, "lrc" if RE_LRC.search(text) else "txt")
        with open(os.path.join(self.root, rel), "w", encoding="utf-8") as fh:
            fh.write(text)
        return rel


def scan_file(path, rel, root_name, out, prefix):
    """Returns (song_dict, note) where note is a string if the file is worth listing."""
    st = os.stat(path)
    sid = hashlib.sha1(rel.encode("utf-8", "replace")).hexdigest()[:10]
    ext = os.path.splitext(path)[1].lower()
    folder_dir = os.path.dirname(path)
    parent = os.path.basename(folder_dir) or root_name
    stem = os.path.splitext(os.path.basename(path))[0]

    song = {
        "id": sid, "path": clean(prefix + "/" + rel), "ext": ext.lstrip("."),
        "size": st.st_size, "mtime": int(st.st_mtime * 1000),
        "folder": clean(parent), "title": clean(stem), "artist": "", "albumartist": "",
        "album": "", "year": 0, "track": 0, "tracktotal": 0, "disc": 0, "disctotal": 0,
        "genre": "", "composer": "", "comment": "",
        "replaygain_track_gain": "", "replaygain_album_gain": "",
        "duration_ms": 0, "bitrate": 0, "sample_rate": 0, "bit_depth": 0, "channels": 0,
        "cover": "", "thumb": "", "cover_w": 0, "cover_h": 0, "lyrics": "", "tags": {},
    }
    note = None
    try:
        f = mutagen.File(path)
    except Exception as e:
        return None, "mutagen error: %s" % clean(e)
    if f is None:
        return None, "format not recognised by mutagen"

    info = f.info
    song["duration_ms"] = int(round(getattr(info, "length", 0) * 1000))
    song["bitrate"] = int(getattr(info, "bitrate", 0) or 0)
    song["sample_rate"] = int(getattr(info, "sample_rate", 0) or 0)
    song["bit_depth"] = int(getattr(info, "bits_per_sample", 0) or 0)
    song["channels"] = int(getattr(info, "channels", 0) or 0)

    tags = f.tags
    fields, raw, lyrics, pics = {}, {}, "", []
    if tags is None:
        note = "no tags (filename used as title)"
    elif isinstance(tags, ID3):
        fields, raw, lyrics, pics = read_id3(tags)
    elif isinstance(tags, MP4Tags):
        fields, raw, lyrics, pics = read_mp4(tags)
    elif hasattr(tags, "keys"):
        fields, raw, lyrics, pics = read_vorbis(
            tags, f.pictures if isinstance(f, FLAC) else None)
    else:
        note = "unknown tag type %s" % type(tags).__name__

    for k, v in fields.items():
        if v not in ("", 0, None):
            song[k] = v
    song["tags"] = raw
    if tags is not None and not fields.get("title"):
        note = (note + "; " if note else "") + "no title tag (filename used)"

    cover = best_picture(pics) or folder_cover(folder_dir)
    song["cover"], song["thumb"], song["cover_w"], song["cover_h"] = out.cover(cover)

    sidecar = os.path.splitext(path)[0] + ".lrc"
    if os.path.isfile(sidecar):
        try:
            with open(sidecar, "rb") as fh:
                lyrics = clean(fh.read().decode("utf-8-sig", "replace")) or lyrics
        except OSError:
            pass
    song["lyrics"] = out.lyrics(sid, lyrics)
    return song, note


def main():
    ap = argparse.ArgumentParser(description="Index a music folder for the juni app.")
    ap.add_argument("music_dir")
    ap.add_argument("-o", "--out", default="juni_out", help="output folder (default: juni_out)")
    ap.add_argument("--prefix", default="music",
                    help="folder in the bucket where the audio will be uploaded (default: music)")
    ap.add_argument("--thumb", type=int, default=256, help="thumbnail short side in px (default 256)")
    ap.add_argument("--no-thumbs", action="store_true")
    ap.add_argument("--keep-names", action="store_true",
                    help="do not switch other-language file names to English letters in the cloud")
    a = ap.parse_args()

    root = os.path.abspath(os.path.expanduser(a.music_dir))
    if not os.path.isdir(root):
        sys.exit("Not a folder: %s" % root)
    if not a.no_thumbs and Image is None:
        print("Pillow not installed: thumbnails skipped (pkg install python-pillow).")
    out = Out(a.out, a.thumb, not a.no_thumbs)
    prefix = a.prefix.strip("/")
    root_name = os.path.basename(root.rstrip(os.sep)) or "Music"

    songs, unprocessed, dsd, uploads = [], [], [], []
    t0, n = time.time(), 0
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = sorted(d for d in dirnames if not d.startswith(".") and d != "Android")
        for name in sorted(filenames):
            if name.startswith("."):
                continue
            path = os.path.join(dirpath, name)
            rel = os.path.relpath(path, root).replace(os.sep, "/")
            ext = os.path.splitext(name)[1].lower()
            if ext in DSD_EXT:
                dsd.append(rel)
                continue
            if ext in OTHER_AUDIO_EXT:
                unprocessed.append("%s  |  unsupported audio format (%s)" % (rel, ext))
                continue
            if ext not in AUDIO_EXT:
                continue
            n += 1
            if n % 25 == 0:
                sys.stdout.write("\r%d files, %d songs ..." % (n, len(songs)))
                sys.stdout.flush()
            try:
                song, note = scan_file(path, rel, root_name, out, prefix)
            except Exception as e:  # never let one bad file stop the run
                unprocessed.append("%s  |  error: %s" % (rel, clean(e)))
                continue
            if song is None:
                unprocessed.append("%s  |  %s" % (rel, note))
                continue
            if note:
                unprocessed.append("%s  |  %s" % (rel, note))
            cloud = rel if a.keep_names else safe_path(rel)
            folder = prefix if a.keep_names else (safe_path(prefix + "/x")[:-2] if prefix else "")
            song["path"] = clean(folder + "/" + cloud) if folder else clean(cloud)
            uploads.append((rel, cloud))
            songs.append(song)

    renamed = write_upload_script(os.path.abspath(a.out), root,
                                  prefix if a.keep_names or not prefix else safe_path(prefix + "/x")[:-2],
                                  uploads)

    lib = {
        "version": 1,
        "generated": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "audio_prefix": prefix,
        "count": len(songs),
        "songs": songs,
    }
    with open(os.path.join(a.out, "library.json"), "w", encoding="utf-8") as fh:
        json.dump(lib, fh, ensure_ascii=False, separators=(",", ":"))
    with open(os.path.join(a.out, "unprocessed.txt"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(unprocessed) + ("\n" if unprocessed else ""))
    with open(os.path.join(a.out, "dsd_skipped.txt"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(dsd) + ("\n" if dsd else ""))

    no_cover = sum(1 for s in songs if not s["cover"])
    no_lyrics = sum(1 for s in songs if not s["lyrics"])
    low = [s for s in songs if s["cover"] and 0 < min(s["cover_w"], s["cover_h"]) < 500]
    low_albums = len({s["cover"] for s in low})
    print("\r%s" % (" " * 40))
    print("Done in %.0fs -> %s" % (time.time() - t0, os.path.abspath(a.out)))
    print("  songs indexed        : %d" % len(songs))
    print("  renamed in the cloud : %d  (your files are unchanged)" % renamed)
    print("  covers saved (orig)  : %d unique" % len(out.seen))
    print("  without any cover    : %d" % no_cover)
    print("  without lyrics       : %d" % no_lyrics)
    print("  covers under 500 px  : %d unique image(s) (will look soft on the player screen)" % low_albums)
    print("  DSD skipped          : %d  (dsd_skipped.txt)" % len(dsd))
    print("  not processed / notes: %d  (unprocessed.txt)" % len(unprocessed))
    print("  upload with          : sh %s remote:BUCKET" % shlex.quote(os.path.join(os.path.abspath(a.out), "upload.sh")))


if __name__ == "__main__":
    main()
