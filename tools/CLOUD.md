# Cloud mode

1. Index your music on the phone (Termux):

       termux-setup-storage
       pkg install python python-pillow rclone
       pip install mutagen
       python lib.py /sdcard/Music -o /sdcard/juni_out

   Check `juni_out/unprocessed.txt` (files that could not be read) and `dsd_skipped.txt`.

2. Upload with rclone (`rclone config` once: type "b2" or "s3" for Cloudflare R2). Keep this layout:

       rclone copy /sdcard/Music  remote:BUCKET/music --progress
       rclone copy /sdcard/juni_out remote:BUCKET --progress --exclude "*.txt"

   The bucket then holds `music/`, `covers/`, `thumbs/`, `lyrics/` and `library.json`.

3. In the app, first launch asks "On this phone" or "Cloud".
   - Backblaze B2: Key ID, application key, bucket name (keep the bucket private; a key limited to
     that bucket with read access is enough, and it needs the `shareFiles` capability).
   - Cloudflare: your domain + the Worker token (see `worker.js`).

Re-run `lib.py` and the two rclone commands after adding songs, then use Settings > Rescan library.
The key is stored only in the app's private storage and is left out of juni backups.
