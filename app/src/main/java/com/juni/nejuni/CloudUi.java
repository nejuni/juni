package com.juni.nejuni;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Themed cloud provider picker and credential setup forms.
 * Account management itself lives in MainActivity's minimal Cloud Dashboard.
 */
final class CloudUi {
    private CloudUi() {
    }

    static void chooseProvider(final MainActivity a) {
        final String[] items = {"Backblaze B2", "Tigris", "Storj", "Cloudflare (R2 on your own domain)",
                "Dropbox", "Google Drive", "pCloud", "Supabase", "Impossible Cloud", "IPSwarm (Internetport)", "DBByte", "Filebase"};
        final String[] provs = {"b2", "tg", "sj", "cf", "db", "gd", "pc", "sb", "ic", "ip", "bb", "fb"};
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, a.dp(4), 0, a.dp(8));
        ScrollView scroll = new ScrollView(a);
        scroll.addView(rows);
        final AlertDialog dlg = ThemeUi.dialog(a)
                .setTitle("Add cloud account")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .create();
        for (int x = 0; x < items.length; x++) {
            final int which = x;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(ThemeUi.rowRipple());
            TextView name = new TextView(a);
            name.setText(items[x]);
            name.setTextSize(15);
            name.setTextColor(MainActivity.FG);
            name.setPadding(a.dp(24), a.dp(13), a.dp(8), a.dp(13));
            name.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dlg.dismiss();
                    form(a, provs[which], null);
                }
            });
            TextView info = new TextView(a);
            info.setText("\u24d8");
            info.setContentDescription("Help for " + items[x]);
            info.setTextSize(20);
            info.setTextColor(MainActivity.ACC);
            info.setPadding(a.dp(16), a.dp(8), a.dp(22), a.dp(8));
            info.setBackground(ThemeUi.circleRipple());
            info.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    CloudHelp.show(a, items[which], provs[which]);
                }
            });
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(info);
            rows.addView(row);
        }
        dlg.show();
    }

    private static EditText field(MainActivity a, LinearLayout box, String label, String hint, String value,
                                  boolean secret, boolean url) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(12);
        t.setTextColor(MainActivity.DIM);
        t.setPadding(0, a.dp(10), 0, 0);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setText(value);
        int baseType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if (secret) {
            box.addView(ThemeUi.secretRow(a, e, baseType), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            e.setInputType(url ? (baseType | InputType.TYPE_TEXT_VARIATION_URI) : baseType);
            ThemeUi.styleEditText(e);
            box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return e;
    }

    /** @param edit the account being changed, or null to add a new one */
    static void form(final MainActivity a, final String prov, final CloudSource.Cfg edit) {
        final boolean b2 = "b2".equals(prov);
        final boolean tg = "tg".equals(prov);
        final boolean sj = "sj".equals(prov);
        final boolean cf = "cf".equals(prov);
        final CloudSource.Cfg old = edit != null ? edit : new CloudSource.Cfg();
        old.prov = prov;

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(22), a.dp(4), a.dp(22), a.dp(8));

        final EditText fNote = field(a, box, "Note (optional)",
                "e.g. Hindi 90s, FLAC albums, Bucket 2", old.note, false, false);

        final boolean drive = DriveSources.handles(prov);
        final boolean pc = "pc".equals(prov);
        final boolean db = "db".equals(prov);
        final EditText f1, f2, f3, f4;
        final boolean sb = "sb".equals(prov);
        final boolean ic = "ic".equals(prov);
        final EditText icRegion = ic ? field(a, box, "Bucket region", "e.g. eu-central-2",
                old.token.isEmpty() ? "eu-central-2" : old.token, false, false) : null;
        final EditText endpoint = sb ? field(a, box, "S3 endpoint", "paste from Storage > S3",
                old.base.isEmpty() ? "" : "https://" + old.base + "/storage/v1/s3", false, true) : null;
        final EditText region = sb ? field(a, box, "Region", "e.g. ap-south-1",
                old.token.isEmpty() ? "ap-south-1" : old.token, false, false) : null;
        if (pc) {
            f1 = field(a, box, "API host", "api.pcloud.com (US) or eapi.pcloud.com (Europe)",
                    old.base.isEmpty() ? "api.pcloud.com" : old.base, false, true);
            f2 = null;
            f3 = field(a, box, "Token", "paste the token from rclone", old.token, true, false);
            f4 = field(a, box, "Music folder (optional)", "e.g. juni", old.prefix, false, false);
        } else if (drive) {
            f1 = field(a, box, db ? "App key" : "Client ID", "from your own developer app", old.user, false, false);
            f2 = field(a, box, db ? "App secret" : "Client secret", "from the same app", old.key, true, false);
            f3 = field(a, box, "Token", "paste the token from rclone", old.token, true, false);
            f4 = field(a, box, "Music folder (optional)", "e.g. juni", old.prefix, false, false);
        } else if (cf) {
            f1 = field(a, box, "Address", "https://music.yourdomain.com", old.base, false, true);
            f2 = field(a, box, "Access token (optional)", "the TOKEN secret of your Worker", old.token, true, false);
            f3 = null;
            f4 = null;
        } else {
            f1 = field(a, box, b2 ? "Key ID" : tg ? "Access key ID" : "Access key",
                    b2 ? "keyID from Backblaze App Keys" : tg ? "starts with tid_" : "from Storj S3 Credentials",
                    old.user, false, false);
            f2 = field(a, box, b2 ? "Application key" : tg ? "Secret access key" : "Secret key",
                    "shown once when you create it", old.key, true, false);
            f3 = field(a, box, "Bucket name", "e.g. my-music", old.bucket, false, false);
            f4 = field(a, box, "Folder in bucket (optional)", "leave empty if files are at the top", old.prefix, false, false);
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(box);

        String title = (edit != null ? "Edit " : "") + old.providerName();
        final AlertDialog dlg = ThemeUi.dialog(a)
                .setTitle(title)
                .setView(sv)
                .setPositiveButton(edit != null ? "Save" : "Connect", null)
                .setNeutralButton("Help", null)
                .setNegativeButton(edit != null ? "Cancel" : "Back", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (edit == null) chooseProvider(a);
                    }
                })
                .setCancelable(true)
                .create();
        dlg.show();

        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                CloudHelp.show(a, old.providerName(), prov);
            }
        });

        // set after show() so a failed login keeps the dialog open
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final CloudSource.Cfg g = new CloudSource.Cfg();
                g.id = old.id;
                g.on = old.on;            // editing does not switch an account back on
                g.prov = prov;
                g.note = fNote.getText().toString().trim();
                if (drive) {
                    g.token = DriveSources.tokenFrom(f3.getText().toString(), pc ? "access_token" : "refresh_token");
                    g.prefix = CloudSource.normPrefix(f4.getText().toString());
                    if (pc) {
                        g.base = f1.getText().toString().trim().toLowerCase();
                        if (!g.base.equals("api.pcloud.com") && !g.base.equals("eapi.pcloud.com")) {
                            showError(a, "The host must be api.pcloud.com or eapi.pcloud.com.");
                            return;
                        }
                    } else {
                        g.user = f1.getText().toString().trim();
                        g.key = f2.getText().toString().trim();
                    }
                    if (g.token.isEmpty() || (!pc && g.user.isEmpty())) {
                        showError(a, pc ? "Paste the token." : "The app key / client ID and the token are needed.");
                        return;
                    }
                } else if (cf) {
                    g.base = f1.getText().toString().trim();
                    g.token = f2.getText().toString().trim();
                    if (g.base.isEmpty()) {
                        showError(a, "Enter the address of your music domain.");
                        return;
                    }
                } else {
                    g.user = f1.getText().toString().trim();
                    g.key = f2.getText().toString().trim();
                    g.bucket = f3.getText().toString().trim();
                    g.prefix = CloudSource.normPrefix(f4.getText().toString());
                    if (ic) {
                        g.token = icRegion.getText().toString().trim().toLowerCase();
                        if (!g.token.matches("[a-z]+-[a-z]+-[0-9]")) {
                            showError(a, "Enter the bucket's region, such as eu-central-2.");
                            return;
                        }
                    }
                    if (sb) {
                        // accept the whole endpoint URL and keep only the host
                        g.base = endpoint.getText().toString().trim().toLowerCase()
                                .replaceFirst("^https://", "").replaceFirst("/.*$", "");
                        g.token = region.getText().toString().trim();
                        if (!g.base.matches("[a-z0-9]+(\\.storage)?\\.supabase\\.co") || g.token.isEmpty()) {
                            showError(a, "Paste the S3 endpoint and region shown in Supabase.");
                            return;
                        }
                    }
                    if (g.user.isEmpty() || g.key.isEmpty() || g.bucket.isEmpty()) {
                        showError(a, "Both keys and the bucket name are needed.");
                        return;
                    }
                }
                final Button btn = (Button) v;
                btn.setEnabled(false);
                btn.setText("Connecting\u2026");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        String err = null;
                        int count = 0;
                        try {
                            count = CloudSource.test(a, g);
                        } catch (Throwable t) {
                            err = CloudSource.msg(t);
                        }
                        final String e2 = err;
                        final int n2 = count;
                        a.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (e2 != null) {
                                    btn.setEnabled(true);
                                    btn.setText(edit != null ? "Save" : "Connect");
                                    showError(a, e2);
                                    return;
                                }
                                dlg.dismiss();
                                boolean wipe = !CloudSource.cloudMode(a);
                                CloudSource.save(a, g);
                                a.cloudConnected(n2, wipe);
                            }
                        });
                    }
                }, "cloud-test").start();
            }
        });
    }

    static void showError(MainActivity a, String message) {
        ThemeUi.dialog(a)
                .setTitle("Could not connect")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }
}
