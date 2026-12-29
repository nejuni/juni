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
   - Tigris: access key ID, secret access key, bucket name (keep the bucket private and use a
     read-only key for that bucket).
   - Storj: create "S3 Credentials" (not an Access Grant), read-only for your bucket, then enter
     access key, secret key and bucket name.
   - Cloudflare: your domain + the Worker token (see `worker.js`).

## Uploading to Tigris

Create the remote once (replace the two keys):

    rclone config create tigris s3 provider=Other access_key_id=tid_xxx secret_access_key=tsec_xxx \
        endpoint=https://t3.storage.dev region=auto force_path_style=false

Uploading needs a key with write access. Then use the two `rclone copy` commands above with
`tigris:BUCKET`. To copy what is already on B2 (your B2 remote is called `b2` here):

    rclone copy b2:B2BUCKET tigris:BUCKET --progress

## Uploading to Storj

    rclone config create storj s3 provider=Storj access_key_id=xxx secret_access_key=xxx \
        endpoint=gateway.storjshare.io

Then use the two `rclone copy` commands above with `storj:BUCKET` (needs a key with write access).

## Several accounts

Add as many accounts as you like (Settings > Music source > Cloud > Add account). Split the music into
folders, run `lib.py` once per folder with its own output folder, and upload each part to its own
bucket. The app merges every `library.json` into one library.

    python lib.py ~/storage/shared/cloud/part1 -o ~/storage/shared/out1
    rclone copy ~/storage/shared/cloud/part1 account1:BUCKET/music --progress
    rclone copy ~/storage/shared/out1 account1:BUCKET --progress --exclude "*.txt"

Re-run `lib.py` and the two rclone commands after adding songs, then use Settings > Rescan library.
The key is stored only in the app's private storage and is left out of juni backups.

## Encrypted full backup
Settings > BACKUP & DATA > Export everything (encrypted) saves one `.junibak` file with your settings,
playlists, favourites, queue, listening history, every cloud account (keys, tokens) and the Last.fm login.
It asks for a passphrase (8+ characters) twice. Import everything (encrypted) asks for it once and
restores all of it on a new install; the library then loads from your cloud accounts again.
The folder permission for a local library cannot be moved between installs, so pick the folder again there.
There is no way to recover the file without the passphrase. The plain `.json` backup still leaves secrets out.


## Dropbox, Google Drive and pCloud

Upload the same layout (`music/`, `covers/`, `thumbs/`, `lyrics/`, `library.json`) into a folder such
as `juni`, and type that folder name in the app. Sign in once with rclone, then paste the token.

* Dropbox: create an app at dropbox.com/developers/apps (Full Dropbox; permissions
  files.metadata.read, files.content.read, files.content.write; redirect URI
  `http://localhost:53682/`).
  `rclone config create dbx dropbox client_id=APPKEY client_secret=APPSECRET`
* Google Drive: create a Google Cloud project, enable the Drive API, create a "Desktop app" OAuth
  client, and set publishing status to "In production" (in "Testing" the sign-in ends after 7 days).
  `rclone config create gdrive drive client_id=ID client_secret=SECRET scope=drive`
* pCloud: `rclone config create pcl pcloud`

`rclone config show NAME` prints the token (and the pCloud host). Then:

    rclone copy ~/storage/shared/cloud/002 NAME:juni --progress --exclude "*.txt"

## Supabase (private bucket)

Storage > S3: turn on the S3 connection, create an access key, and note the endpoint and region.
The free plan allows 1 GB, 50 MB per file, ASCII file names, and pauses an idle project.

    rclone config create supa s3 provider=Other access_key_id=KEY secret_access_key=SECRET \
        endpoint=https://REF.storage.supabase.co/storage/v1/s3 region=ap-south-1

Upload with the two `rclone copy` commands above using `supa:BUCKET`. In the app choose Supabase.
The keys can read, write and delete every bucket in the project, so keep them private.
