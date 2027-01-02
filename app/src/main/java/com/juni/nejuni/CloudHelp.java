package com.juni.nejuni;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Setup help for each cloud. In the text, "# " starts a heading, "$ " is a command and ``` surrounds a code block, both with Copy. */
final class CloudHelp {
    private CloudHelp() {
    }

    private static String limits(String prov) {
        switch (prov) {
            case "fb":
                return "# Free limits (checked 30 Dec 2026)\n- Storage: 5 GB, shared with IPFS\n- Download: 10 GB a month, shared with IPFS (changed late Dec 2026)\n- Buckets: 1\n- Speed limit: 500 requests a second\n- Over the limit: the account can become read-only\nLimits change: check the provider pricing page.\n# Do\n- Create an S3 object storage bucket, not an IPFS one\n- Keep the bucket private\n- Keep your own copy of the music\n# Don't\n- Do not pass 5 GB\n- Do not share the secret key\n";
            case "bb":
                return "# Free limits (checked Dec 2026)\n- Storage: 5 GB, no card\n- Bandwidth: 100 GB a month\n- Requests: 10,000 a month (uploads, covers and plays all count)\n- Buckets: 1\n- Signed links: up to 7 days\nLimits change: check the provider pricing page.\n# Do\n- Watch the request count in the dashboard\n- Keep the bucket private\n- Keep your own copy of the music\n# Don't\n- Do not pass 5 GB or 10,000 requests\n- Do not share the dbk_ API key\n";
            case "ip":
                return "# Free limits (checked Dec 2026)\n- Storage: 10 GB, listed as free forever, no card\n- Download/egress: no traffic fee for normal use\n- Requests: no per-request fee\n- Not found: what counts as normal use\nLimits change: check the provider page.\n# Do\n- Keep your own copy of the music\n- Keep the secret key private\n# Don't\n- Do not go over 10 GB\n- Do not share your keys; the main key can delete files\n";
            case "ic":
                return "# Free limits (checked Dec 2026)\n- Trial only: 30 days, 1 TB, no card\n- No egress or request fees; fair use expects monthly downloads within the amount you store\nLimits change: check the provider pricing page.\n# Do\n- Keep your own copy of the music\n- Note the day the trial ends\n- Keep the bucket private\n# Don't\n- Do not rely on it after the trial\n- Do not share the keys\n";
            case "b2":
                return "# Free limits (checked Dec 2026)\n- Storage: 10 GB\n- Download: free up to 3x your average storage a month, then $0.01/GB\n- Requests: standard API calls free\n- Card: not needed for private bucket\nLimits change: check the provider pricing page.\n# Do\n- Keep only the last file version\n- Use a read-only key in juni\n- Keep your own copy of the music\n# Don't\n- Do not go over 10 GB\n- Do not make the bucket public unless you accept open downloads\n";
            case "tg":
                return "# Free limits (checked Dec 2026)\n- Storage: 5 GB\n- Download/egress: no charge\n- Write requests: 10,000 a month\n- Read requests: 100,000 a month (each play may use several)\n- Card: not needed at the time of checking\nLimits change: check the provider pricing page.\n# Do\n- Keep files in Standard tier\n- Use a read-only key in juni\n- Keep your own copy of the music\n# Don't\n- Do not pass 5 GB or the request limits\n";
            case "sj":
                return "# Free limits (checked Dec 2026)\n- Trial only: 30 days\n- Storage in trial: 25 GB\n- Not found: trial download and request limits; see your Storj dashboard\nLimits change: check the provider pricing page.\n# Do\n- Keep another copy of your music\n- Check days left in the dashboard\n- Keep your own copy of the music\n# Don't\n- Do not rely on it after the trial\n- Do not lose the passphrase\n";
            case "cf":
                return "# Free limits (checked Dec 2026)\n- Storage: 10 GB (Standard class only)\n- Download/egress: no charge\n- Class A (write, list): 1 million a month\n- Class B (read): 10 million a month\n- Worker: 100,000 requests a day\n- Card: required; extra use is billed\nLimits change: check the provider pricing page.\n# Do\n- Watch usage in the dashboard\n- Keep the bucket private behind the Worker\n- Keep your own copy of the music\n# Don't\n- Do not use Infrequent Access\n- Do not share the TOKEN\n- No automatic spending stop: do not assume one\n";
            case "sb":
                return "# Free limits (checked Dec 2026)\n- Storage: 1 GB\n- Egress: 5 GB plus 5 GB cached a month\n- Largest file: 50 MB\n- Database: 500 MB (not used by juni)\n- Projects: 2 active; paused after 1 week idle\nLimits change: check the provider pricing page.\n# Do\n- Keep the bucket private\n- Unpause the project if songs stop loading\n- Keep your own copy of the music\n# Don't\n- Do not pass the egress limit: the project can be restricted\n- Do not share S3 keys; they can delete everything\n";
            case "db":
                return "# Free limits (checked Dec 2026)\n- Storage: 2 GB\n- Traffic: 20 GB a day on shared links; how this applies to app links was not confirmed\n- Not found: a fixed API request number; too many requests are slowed (429)\n- Temporary song links last 4 hours\nLimits change: check the provider pricing page.\n# Do\n- Use your own developer app\n- Use the refresh token\n- Keep your own copy of the music\n# Don't\n- Do not use Generated access token\n- Do not share app secret or token\n";
            case "gd":
                return "# Free limits (checked Dec 2026)\n- Storage: 15 GB shared with Gmail and Photos\n- Download: 5 TB a day is the general figure; per-file and API quotas can also apply\n- API quotas: see APIs & Services > Drive API > Quotas\n- Testing mode: sign-in ends after 7 days\nLimits change: check the provider pricing page.\n# Do\n- Publish the app (In production)\n- Use your own client ID\n- Keep your own copy of the music\n# Don't\n- Do not share client secret or token\n- Do not upload an app logo (it asks for verification)\n";
            default:
                return "# Free limits (checked Dec 2026)\n- Storage: 2 GB at signup, up to 10 GB with tasks\n- Link traffic: 50 GB a month\n- Not found: a fixed API request number\nLimits change: check the provider pricing page.\n# Do\n- Pick the right host (US or Europe)\n- Keep your own copy of the music\n# Don't\n- Do not share the access token; it does not expire\n";
        }
    }

    private static final String IC_START = "# Before you start (Termux, once)\nCopy lib.py (tools folder of juni) to Download.\n$ termux-setup-storage\n$ pkg update -y && pkg install -y python python-pillow rclone\n$ pip install mutagen\n# Index your music\n$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n";

    static String text(String prov) {
        switch (prov) {
            case "fb":
                return "# Filebase website\n1. Sign up at console.filebase.com.\n2. Buckets > Create bucket (S3 object storage, Private).\n3. Access Keys: copy the Access key and Secret key.\n" + IC_START + "$ rclone config create filebase s3 provider=Other access_key_id=KEY secret_access_key=SECRET endpoint=https://s3.filebase.io region=auto force_path_style=true\n# Upload\n$ sh ~/storage/shared/juni_out/upload.sh filebase:BUCKET\n# In juni\nAccess key, secret key, bucket name. Leave folder empty.\n";
            case "bb":
                return "# DBByte website\n1. Sign up at dashboard.dbbyte.com and create a bucket (Private).\n2. API keys > create a key and Copy key (dbk_...). This is your SECRET.\n3. Connect > S3 client: copy the Access key ID (dbs_...).\n" + IC_START + "$ rclone config create dbbyte s3 provider=Other access_key_id=DBS_KEY_ID secret_access_key=DBK_API_KEY endpoint=https://s3.dbbyte.com region=us-east-1 force_path_style=true\n# Upload\n$ sh ~/storage/shared/juni_out/upload.sh dbbyte:BUCKET\n# In juni\nAccess key ID (dbs_), secret = API key (dbk_), bucket name. Leave folder empty.\n";
            case "ip":
                return "# Internetport website\n1. Sign up at portal.internetport.com and order the free 10 GB object storage.\n2. Open the service page. Note Bucket, Access key and Secret key (Show).\n3. Endpoint https://s3.ipswarm.com and region garage are built into juni.\n" + IC_START + "$ rclone config create ipswarm s3 provider=Other access_key_id=KEY secret_access_key=SECRET endpoint=https://s3.ipswarm.com region=garage force_path_style=true\n# Upload\n$ sh ~/storage/shared/juni_out/upload.sh ipswarm:BUCKET\n# In juni\nAccess key, secret key, bucket name (ip-NUMBER). Leave folder empty.\n";
            case "ic":
                return "# Impossible Cloud website\n1. Sign up for the trial at impossiblecloud.com.\n2. console.impossiblecloud.com > create a bucket. Note its region in bucket settings.\n3. Create an access key. Use a read-only one for juni if your account allows it. The secret is shown once.\n" + IC_START + "$ rclone config create ic s3 provider=Other access_key_id=KEY secret_access_key=SECRET region=REGION endpoint=https://REGION.storage.impossibleapi.net\n# Upload\n$ sh ~/storage/shared/juni_out/upload.sh ic:BUCKET\n# In juni\nBucket region, access key, secret key, bucket name. Leave folder empty.\n- The region and endpoint must match the bucket, or sign-in fails.\n";
            case "b2":
                return "# Public or private?\n"
                        + "The app signs in with your keys either way. Choose private: with public, anyone with the address can download your songs.\n"
                        + "A public bucket may need payment history or a small fee.\n"
                        + "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# Backblaze website\n"
                        + "1. Sign up at backblaze.com and verify your email.\n"
                        + "2. B2 Cloud Storage > Buckets > Create a Bucket. Choose Private.\n"
                        + "3. Bucket Lifecycle: Keep only the last version, so old copies do not use space.\n"
                        + "4. Application Keys > Add a New Application Key for this bucket. Make one Read and Write (upload) and one Read Only (juni).\n"
                        + "5. Copy each applicationKey at once; it is shown only once.\n"
                        + "$ rclone config create b2 b2 account=KEY_ID key=APPLICATION_KEY\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh b2:BUCKET\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only b2:BUCKET | head -20\n"
                        + "# In juni\n"
                        + "Read-only keyID, applicationKey, bucket name. Leave folder empty.\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
            case "tg":
                return "# Public or private?\n"
                        + "The app signs in with your keys either way. Choose private: with public, anyone with the address can download your songs.\n"
                        + "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# Tigris website\n"
                        + "1. Sign up at tigrisdata.com.\n"
                        + "2. Create bucket: Standard tier, Private.\n"
                        + "3. Access Keys: create an Editor key for this bucket (upload) and a ReadOnly key (juni).\n"
                        + "4. The secret (tsec_) is shown only once. The IAM endpoint is not needed.\n"
                        + "$ rclone config create tigris s3 provider=Other access_key_id=KEY secret_access_key=SECRET endpoint=https://t3.storage.dev region=auto force_path_style=false\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh tigris:BUCKET\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only tigris:BUCKET | head -20\n"
                        + "# In juni\n"
                        + "Read-only access key (tid_), secret, bucket name. Leave folder empty.\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
            case "sj":
                return "# Public or private?\n"
                        + "The app signs in with your keys either way. Choose private: with public, anyone with the address can download your songs.\n"
                        + "Storj free is a trial (30 days, 25 GB at Dec 2026). Keep your files elsewhere too.\n"
                        + "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# Storj website\n"
                        + "1. Sign up and create a project passphrase. Do not lose it.\n"
                        + "2. Buckets > New bucket.\n"
                        + "3. Access Keys > New Access > S3 Credentials (not Access Grant), limited to this bucket.\n"
                        + "4. One key with Read, List, Write (upload) and one with Read, List (juni). Secrets are shown once.\n"
                        + "$ rclone config create storj s3 provider=Storj access_key_id=KEY secret_access_key=SECRET endpoint=gateway.storjshare.io\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh storj:BUCKET\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only storj:BUCKET | head -20\n"
                        + "# In juni\n"
                        + "Read-only access key, secret key, bucket name. Leave folder empty.\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
            case "cf":
                return "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# R2 website\n"
                        + "1. dash.cloudflare.com > R2 > Activate.\n"
                        + "2. Create bucket (Standard class).\n"
                        + "3. R2 > Manage API tokens > Object Read & Write. Note Access Key ID, Secret and Account ID.\n"
                        + "$ rclone config create r2 s3 provider=Cloudflare access_key_id=KEY secret_access_key=SECRET endpoint=https://ACCOUNT_ID.r2.cloudflarestorage.com\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh r2:BUCKET\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only r2:BUCKET | head -20\n"
                        + "# Public bucket\n"
                        + "1. Bucket > Settings > Custom Domains > add your domain.\n"
                        + "2. In juni enter https://YOUR_DOMAIN, token empty.\n"
                        + "Anyone can download your files this way.\n"
                        + "# Private bucket (recommended)\n"
                        + "1. Remove any custom domain from the bucket and disable the r2.dev URL.\n"
                        + "2. Workers & Pages > Create application > Start with Hello World > Deploy.\n"
                        + "3. Edit code, replace all with tools/worker.js, Deploy.\n"
                        + "4. Worker > Settings > Bindings > add R2 bucket, variable name BUCKET.\n"
                        + "5. Settings > Variables and Secrets > add Secret named TOKEN (long random letters and numbers). Deploy.\n"
                        + "6. Settings > Domains & Routes > Custom domain > a free subdomain such as music.YOUR_DOMAIN.\n"
                        + "7. Test: https://YOUR_ADDRESS/library.json?token=TOKEN shows songs; without the token it says Forbidden.\n"
                        + "8. In juni enter the Worker address and TOKEN.\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
            case "sb":
                return "# Public or private?\n"
                        + "The app signs in with your keys either way. Choose private: with public, anyone with the address can download your songs.\n"
                        + "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# Supabase website\n"
                        + "1. supabase.com > New project. Set a strong database password, pick a near region.\n"
                        + "2. Storage > New bucket, Public off.\n"
                        + "3. Storage > S3: enable S3 protocol connection. Note Endpoint and Region.\n"
                        + "4. New access key. Copy both values; the secret is shown once.\n"
                        + "$ rclone config create supa s3 provider=Other access_key_id=KEY secret_access_key=SECRET endpoint=https://REF.storage.supabase.co/storage/v1/s3 region=REGION\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh supa:BUCKET\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only supa:BUCKET | head -20\n"
                        + "# In juni\n"
                        + "Endpoint, region, access key, secret, bucket name.\n"
                        + "- These keys can read, write and delete all your storage. Keep them private.\n"
                        + "- If playback stops after a break, check the project is not paused.\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
            case "db":
                return "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# Dropbox developer app\n"
                        + "1. dropbox.com/developers/apps > Create app > Scoped access > Full Dropbox. Any name.\n"
                        + "2. Permissions: tick account_info.read, files.metadata.write, files.content.write, files.content.read, sharing.write. Submit. Do this before signing in.\n"
                        + "3. Settings > Redirect URIs: add exactly this and tap Add.\n"
                        + "$ http://localhost:53682/\n"
                        + "4. Copy App key and App secret. Do not use Generated access token; it expires.\n"
                        + "# Sign in\n"
                        + "$ rclone config create dbx dropbox client_id=APP_KEY client_secret=APP_SECRET\n"
                        + "Open the link shown, tap Allow, return to Termux.\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh dbx:juni\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only dbx:juni | head -20\n"
                        + "# Refresh token\n"
                        + "$ rclone config show dbx | grep -o '\"refresh_token\":\"[^\"]*\"' | cut -d'\"' -f4\n"
                        + "# In juni\n"
                        + "App key, app secret, that token, folder juni.\n"
                        + "- Changed permissions? Sign in again:\n"
                        + "$ rclone config reconnect dbx:\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
            case "gd":
                return "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# 1. Enable the API\n"
                        + "1. console.cloud.google.com > New project.\n"
                        + "2. APIs & Services > Library > Google Drive API (not MCP or Activity) > Enable.\n"
                        + "# 2. Consent screen\n"
                        + "1. Google Auth Platform > Get started. App name (no brand words), your email, External, agree, Create.\n"
                        + "# 3. Pages for Branding (Cloudflare Worker, free)\n"
                        + "Publishing needs a home page and privacy policy on your own domain (added to Cloudflare).\n"
                        + "1. dash.cloudflare.com > Workers & Pages > Create application > Start with Hello World > Deploy.\n"
                        + "2. Edit code (use Desktop site if hard to edit). Delete all, paste this, replace MYAPP with your app name, Deploy.\n"
                        + "```\n"
                        + "export default {\n"
                        + "  fetch(request) {\n"
                        + "    const name = 'MYAPP';\n"
                        + "    const path = new URL(request.url).pathname;\n"
                        + "    let body = '<h1>' + name + '</h1><p>A personal music player that streams my own songs from my Google Drive.</p><p><a href=/privacy>Privacy policy</a> | <a href=/terms>Terms</a></p>';\n"
                        + "    if (path === '/privacy') body = '<h1>Privacy policy</h1><p>' + name + ' is for personal use. It accesses my Google Drive only to upload and play my music. Access tokens stay on my devices and backups. No data is sold or shared. Access can be removed in Google Account settings.</p>';\n"
                        + "    if (path === '/terms') body = '<h1>Terms</h1><p>Personal use only, with no warranty.</p>';\n"
                        + "    return new Response('<!doctype html><meta charset=utf-8><title>' + name + '</title>' + body, { headers: { 'content-type': 'text/html; charset=utf-8' } });\n"
                        + "  }\n"
                        + "};\n"
                        + "```\n"
                        + "3. Worker > Settings > Domains & Routes > Add > Custom domain: an unused domain or subdomain. Do not reuse your music Worker.\n"
                        + "4. Open /, /privacy and /terms in the browser to check.\n"
                        + "# 4. Branding and publish\n"
                        + "1. Home page https://YOUR_PAGE, privacy https://YOUR_PAGE/privacy, terms https://YOUR_PAGE/terms.\n"
                        + "2. Authorized domains: your main domain. Leave logo empty. Save.\n"
                        + "3. Audience > Publish app > In production.\n"
                        + "No domain? Stay in Testing, add yourself under Test users, and reconnect every 7 days.\n"
                        + "# 5. Client\n"
                        + "1. Clients > Create client > Desktop app. Copy ID and secret or download the JSON at once.\n"
                        + "If you downloaded it (rename to gdc.json):\n"
                        + "$ jq -r '.installed | .client_id, .client_secret' /sdcard/Download/gdc.json\n"
                        + "# 6. Sign in\n"
                        + "$ rclone config create gdrive drive client_id=CLIENT_ID client_secret=CLIENT_SECRET scope=drive\n"
                        + "Unverified app warning is normal for your own app: Advanced > Go to app, or Continue.\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh gdrive:juni\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only gdrive:juni | head -20\n"
                        + "# Refresh token\n"
                        + "$ rclone config show gdrive | grep -o '\"refresh_token\":\"[^\"]*\"' | cut -d'\"' -f4\n"
                        + "# In juni\n"
                        + "Client ID, client secret, that token, folder juni.\n"
                        + "- Testing mode only:\n"
                        + "$ rclone config reconnect gdrive:\n"
                        + "- Delete the JSON file afterwards.\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
            default:
                return "No developer app needed.\n"
                        + "# Before you start (Termux, once)\n"
                        + "Install Termux from F-Droid or GitHub. Copy lib.py (tools folder of juni) to Download.\n"
                        + "$ termux-setup-storage\n"
                        + "$ pkg update -y && pkg install -y python python-pillow rclone jq\n"
                        + "$ pip install mutagen\n"
                        + "# Index your music\n"
                        + "Change the Music folder if yours differs. Run again after adding songs.\n"
                        + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
                        + "- Your files are not renamed. Names other than plain English get a safe name in the cloud only.\n"
                        + "- Upload with upload.sh, not plain rclone copy, or renamed songs will not play.\n"
                        + "- Replace words in CAPITALS in commands. Never share keys, secrets or tokens.\n"
                        + "# Sign in\n"
                        + "1. Sign up at pcloud.com; note if your account is US or Europe.\n"
                        + "$ rclone config create pcl pcloud\n"
                        + "Open the link shown, allow, return to Termux.\n"
                        + "# Upload\n"
                        + "$ sh ~/storage/shared/juni_out/upload.sh pcl:juni\n"
                        + "If some files fail, run it again. Check the upload:\n"
                        + "$ rclone lsf -R --files-only pcl:juni | head -20\n"
                        + "# Token and host\n"
                        + "$ rclone config show pcl | grep -o '\"access_token\":\"[^\"]*\"' | cut -d'\"' -f4\n"
                        + "$ rclone config show pcl | grep hostname\n"
                        + "# In juni\n"
                        + "Token, API host (api.pcloud.com US or none shown, eapi.pcloud.com Europe), folder juni.\n"
                        + "- No refresh token: this one keeps working until you revoke it.\n"
                        + "# After connecting\n"
                        + "- Settings > Music source > Cloud > Add account. Several accounts merge into one library.\n"
                        + "- New songs: run lib.py and upload.sh again, then Rescan library.\n"
                        + "- Keep your own copy of the music. Export a backup in Settings to save your logins.\n";
        }
    }

    static void show(final MainActivity a, String title, String prov) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(8));
        StringBuilder block = null;                              // lines between ``` marks
        for (String line : (limits(prov) + text(prov)).split("\n")) {
            if (line.equals("```")) {
                if (block == null) {
                    block = new StringBuilder();
                } else {
                    add(a, box, block.toString(), true, false);
                    block = null;
                }
            } else if (block != null) {
                block.append(line).append('\n');
            } else if (line.startsWith("$ ")) {
                add(a, box, line.substring(2), true, false);
            } else if (line.startsWith("# ")) {
                add(a, box, line.substring(2), false, true);
            } else {
                add(a, box, line, false, false);
            }
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        ThemeUi.dialog(a).setTitle(title).setView(scroll).setPositiveButton("Close", null).show();
    }

    private static void add(final MainActivity a, LinearLayout box, final String body,
                            boolean command, boolean heading) {
        TextView t = new TextView(a);
        t.setText(body);
        t.setTextSize(heading ? 17 : command ? 12 : 14);
        t.setTextColor(heading ? MainActivity.ACC : command ? MainActivity.FG
                : MainActivity.mixColor(MainActivity.FG, MainActivity.DIM, 0.12f));
        t.setPadding(command ? a.dp(10) : 0, a.dp(heading ? 14 : command ? 8 : 4),
                command ? a.dp(10) : 0, a.dp(command ? 8 : 2));
        if (heading) t.setTypeface(Typeface.DEFAULT_BOLD);
        if (command) {
            t.setTypeface(Typeface.MONOSPACE);
            t.setBackground(ThemeUi.roundBg(a, MainActivity.BG, 8, MainActivity.LINE, 1));
        }
        t.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (command) lp.topMargin = a.dp(4);
        box.addView(t, lp);
        if (!command) return;
        Button copy = new Button(a);
        copy.setText("Copy");
        ThemeUi.styleButton(copy, true);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // no toast: Android shows its own "copied" notice
                ClipboardManager c = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                c.setPrimaryClip(ClipData.newPlainText("command", body));
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = a.dp(4);
        clp.bottomMargin = a.dp(4);
        box.addView(copy, clp);
    }
}
