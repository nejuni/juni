package com.juni.nejuni;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Setup help for each cloud. In the text, "# " starts a heading and "$ " a command with a Copy button. */
final class CloudHelp {
    private CloudHelp() {
    }

    private static final String START = "# Start (Termux, once)\n"
            + "Put lib.py (tools folder of juni) in Download.\n"
            + "$ termux-setup-storage\n"
            + "$ pkg install -y python python-pillow rclone && pip install mutagen\n"
            + "# Index your music (change the folder if needed)\n"
            + "$ python ~/storage/shared/Download/lib.py ~/storage/shared/Music -o ~/storage/shared/juni_out\n"
            + "Replace words in CAPITALS in the commands before running them.\n";

    private static String upload(String target) {
        return "# Upload\n$ sh ~/storage/shared/juni_out/upload.sh " + target + "\n";
    }

    private static final String KEYS_BOTH = "# Public or private bucket?\n"
            + "The app signs in with your keys either way, so private is recommended. "
            + "Public means anyone with the address can download your songs.\n";

    static String text(String prov) {
        switch (prov) {
            case "b2":
                return KEYS_BOTH + "A public B2 bucket may need a payment history or a small fee.\n" + START
                        + "# Backblaze\n1. Sign up and verify your email.\n2. Buckets > Create a Bucket (Private).\n"
                        + "3. Application Keys > add a key with Read and Write for uploading, and a Read Only key for juni.\n"
                        + "$ rclone config create b2 b2 account=KEY_ID key=APPLICATION_KEY\n" + upload("b2:BUCKET")
                        + "# In juni\nEnter the read-only Key ID, application key and bucket name.";
            case "tg":
                return KEYS_BOTH + START
                        + "# Tigris\n1. Sign up and create a bucket (Private).\n"
                        + "2. Create an Editor key for uploading and a read-only key for juni.\n"
                        + "$ rclone config create tigris s3 provider=Other access_key_id=KEY secret_access_key=SECRET endpoint=https://t3.storage.dev region=auto force_path_style=false\n"
                        + upload("tigris:BUCKET") + "# In juni\nEnter the read-only access key, secret and bucket name.";
            case "sj":
                return KEYS_BOTH + "Storj's free offer is a trial.\n" + START
                        + "# Storj\n1. Create a bucket.\n2. Access Keys > New > S3 Credentials. Make one that can write (upload) and one with Read and List only (juni).\n"
                        + "$ rclone config create storj s3 provider=Storj access_key_id=KEY secret_access_key=SECRET endpoint=gateway.storjshare.io\n"
                        + upload("storj:BUCKET") + "# In juni\nEnter the read-only keys and bucket name.";
            case "cf":
                return "# Cloudflare R2 (asks for a card)\n1. Activate R2 and create a bucket.\n"
                        + "2. R2 > Manage API tokens > create an Object Read & Write token. Note the keys and account ID.\n"
                        + START
                        + "$ rclone config create r2 s3 provider=Cloudflare access_key_id=KEY secret_access_key=SECRET endpoint=https://ACCOUNT_ID.r2.cloudflarestorage.com\n"
                        + upload("r2:BUCKET")
                        + "# Public bucket\n1. Bucket > Settings > Custom Domains > add your domain.\n"
                        + "2. In juni enter https://YOUR_DOMAIN and leave the token empty.\n"
                        + "# Private bucket (recommended)\n1. Keep public access off.\n"
                        + "2. Workers & Pages > create a Worker, paste tools/worker.js and deploy.\n"
                        + "3. Worker > Settings: add R2 binding named BUCKET and a secret named TOKEN.\n"
                        + "4. Add your domain to the Worker, not the bucket.\n"
                        + "5. In juni enter the Worker address and the TOKEN value.";
            case "sb":
                return KEYS_BOTH + "Free projects pause when idle; 50 MB per file.\n" + START
                        + "# Supabase\n1. Create a project.\n2. Storage > New bucket (Public off).\n"
                        + "3. Storage > S3: turn the connection on, create an access key, note endpoint and region.\n"
                        + "$ rclone config create supa s3 provider=Other access_key_id=KEY secret_access_key=SECRET endpoint=https://REF.storage.supabase.co/storage/v1/s3 region=REGION\n"
                        + upload("supa:BUCKET") + "# In juni\nEnter endpoint, region, keys and bucket name. These keys can delete files, so keep them private.";
            case "db":
                return START + "# Dropbox\n1. dropbox.com/developers/apps > Create app (Scoped, Full Dropbox).\n"
                        + "2. Permissions: account_info.read, files.metadata.write, files.content.write, files.content.read, sharing.write. Save.\n"
                        + "3. Settings: add this redirect URI, then note App key and secret.\n$ http://localhost:53682/\n"
                        + "$ rclone config create dbx dropbox client_id=APP_KEY client_secret=APP_SECRET\n" + upload("dbx:juni")
                        + "# Token\n$ rclone config show dbx | grep -o '\"refresh_token\":\"[^\"]*\"' | cut -d'\"' -f4\n"
                        + "# In juni\nEnter app key, secret, token and folder juni.";
            case "gd":
                return START + "# Google Drive\n1. console.cloud.google.com > new project > enable Google Drive API.\n"
                        + "2. Google Auth Platform > Get started (External).\n"
                        + "3. Audience > Publish app. If greyed out, Branding needs a home page and privacy policy on your domain. "
                        + "Or stay in Testing, add yourself as test user and sign in again every 7 days.\n"
                        + "4. Clients > Create client > Desktop app. Copy ID and secret.\n"
                        + "$ rclone config create gdrive drive client_id=CLIENT_ID client_secret=CLIENT_SECRET scope=drive\n"
                        + upload("gdrive:juni")
                        + "# Token\n$ rclone config show gdrive | grep -o '\"refresh_token\":\"[^\"]*\"' | cut -d'\"' -f4\n"
                        + "# In juni\nEnter client ID, secret, token and folder juni.";
            default:
                return START + "# pCloud (no developer app needed)\n1. Sign up, then sign in from Termux.\n"
                        + "$ rclone config create pcl pcloud\n" + upload("pcl:juni")
                        + "# Token and host\n$ rclone config show pcl\n"
                        + "# In juni\nEnter access_token, the hostname (api.pcloud.com if none) and folder juni.";
        }
    }

    static void show(final MainActivity a, String title, String prov) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(8));
        for (String line : text(prov).split("\n")) {
            final boolean command = line.startsWith("$ ");
            final boolean heading = line.startsWith("# ");
            final String body = command || heading ? line.substring(2) : line;
            TextView t = new TextView(a);
            t.setText(body);
            t.setTextSize(heading ? 17 : command ? 13 : 14);
            t.setPadding(0, a.dp(heading ? 14 : 4), 0, a.dp(2));
            if (heading) t.setTypeface(Typeface.DEFAULT_BOLD);
            if (command) t.setTypeface(Typeface.MONOSPACE);
            t.setTextIsSelectable(true);
            box.addView(t);
            if (command) {
                Button copy = new Button(a);
                copy.setText("Copy");
                copy.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ClipboardManager c = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                        c.setPrimaryClip(ClipData.newPlainText("command", body));
                        Toast.makeText(a, "Copied", Toast.LENGTH_SHORT).show();
                    }
                });
                box.addView(copy, new LinearLayout.LayoutParams(-2, -2));
            }
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        new AlertDialog.Builder(a).setTitle(title).setView(scroll).setPositiveButton("Close", null).show();
    }
}
