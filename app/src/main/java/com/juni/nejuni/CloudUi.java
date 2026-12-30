package com.juni.nejuni;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/** Dialogs for choosing where the music lives: this phone, Backblaze B2, Tigris, Storj or Cloudflare. */
final class CloudUi {
    private CloudUi() {
    }

    /** Local or cloud. Not cancelable on the very first launch so the user has to pick one. */
    static void chooseSource(final MainActivity a, final boolean cancelable) {
        String[] items = {"On this phone", "Cloud (Backblaze B2, Tigris, Storj or Cloudflare)"};
        new AlertDialog.Builder(a)
                .setTitle("Where is your music?")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) a.pickFolder();
                        else if (CloudSource.accounts(a).isEmpty()) chooseProvider(a, cancelable);
                        else accounts(a, cancelable);
                    }
                })
                .setCancelable(cancelable)
                .show();
    }

    /** The connected accounts; the ones switched on together make up the library. */
    static void accounts(final MainActivity a, final boolean cancelable) {
        final ArrayList<CloudSource.Cfg> list = CloudSource.accounts(a);
        final boolean live = CloudSource.cloudMode(a);
        final String before = onState(a);
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("Cloud accounts")
                .setNegativeButton("Close", null)
                .setCancelable(cancelable);
        Context c = b.getContext();   // dialog theme, so text and switches stay readable
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(c);
        sv.addView(box);
        b.setView(sv);
        if (!live) {
            b.setPositiveButton("Use these", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    CloudSource.activate(a);
                    a.cloudConnected(-1, true);
                }
            });
        }
        final AlertDialog dlg = b.create();

        for (final CloudSource.Cfg g : list) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, 0, a.dp(20), 0);
            row.addView(accountRow(a, c, g.label(), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dlg.dismiss();
                    account(a, g, list.size(), cancelable);
                }
            }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Switch sw = new Switch(c);
            sw.setChecked(g.on);
            sw.setContentDescription("Use " + g.label());
            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton v, boolean on) {
                    if (!CloudSource.setOn(a, g.id, on)) {
                        v.setChecked(true);
                        Toast.makeText(a, "Keep at least one account on", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            row.addView(sw);
            box.addView(row);
        }
        box.addView(accountRow(a, c, "+ Add account", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                chooseProvider(a, cancelable);
            }
        }));

        // reload once when the dialog goes away, not on every flip of a switch
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                if (live && CloudSource.cloudMode(a) && !before.equals(onState(a))) a.cloudConnected(-1, false);
            }
        });
        dlg.show();
    }

    private static TextView accountRow(MainActivity a, Context c, String text, View.OnClickListener click) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(16);
        t.setMinHeight(a.dp(48));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(a.dp(24), a.dp(8), a.dp(12), a.dp(8));
        t.setOnClickListener(click);
        return t;
    }

    private static String onState(MainActivity a) {
        StringBuilder sb = new StringBuilder();
        for (CloudSource.Cfg g : CloudSource.activeAccounts(a)) sb.append(g.id).append(',');
        return sb.toString();
    }

    private static void account(final MainActivity a, final CloudSource.Cfg g, final int total,
                                final boolean cancelable) {
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(g.label())
                .setPositiveButton("Edit", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        form(a, g.prov, g, cancelable);
                    }
                })
                .setNegativeButton("Back", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        accounts(a, cancelable);
                    }
                });
        if (total > 1) {
            b.setNeutralButton("Remove", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    boolean wipe = !CloudSource.cloudMode(a);
                    CloudSource.remove(a, g.id);
                    CloudSource.activate(a);
                    a.cloudConnected(-1, wipe);
                }
            });
        }
        b.show();
    }

    static void chooseProvider(final MainActivity a, final boolean cancelable) {
        final String[] items = {"Backblaze B2", "Tigris", "Storj", "Cloudflare (R2 on your own domain)",
                "Dropbox", "Google Drive", "pCloud", "Supabase", "Impossible Cloud", "IPSwarm (Internetport)", "DBByte", "Filebase"};
        final String[] provs = {"b2", "tg", "sj", "cf", "db", "gd", "pc", "sb", "ic", "ip", "bb", "fb"};
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(rows);
        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Which cloud?")
                .setView(scroll)
                .setNegativeButton("Back", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (CloudSource.accounts(a).isEmpty()) chooseSource(a, cancelable);
                        else accounts(a, cancelable);
                    }
                })
                .setCancelable(false)
                .create();
        for (int x = 0; x < items.length; x++) {
            final int which = x;
            LinearLayout row = new LinearLayout(a);
            TextView name = new TextView(a);
            name.setText(items[x]);
            name.setTextSize(16);
            name.setPadding(a.dp(24), a.dp(13), a.dp(8), a.dp(13));
            name.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dlg.dismiss();
                    form(a, provs[which], null, cancelable);
                }
            });
            TextView info = new TextView(a);
            info.setText("\u24d8");
            info.setContentDescription("Help for " + items[x]);
            info.setTextSize(22);
            info.setPadding(a.dp(16), a.dp(8), a.dp(24), a.dp(8));
            info.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    CloudHelp.show(a, items[which], provs[which]);
                }
            });
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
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
        t.setPadding(0, a.dp(10), 0, 0);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setText(value);
        int type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if (secret) type |= InputType.TYPE_TEXT_VARIATION_PASSWORD;
        else if (url) type |= InputType.TYPE_TEXT_VARIATION_URI;
        e.setInputType(type);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    /** @param edit the account being changed, or null to add a new one */
    private static void form(final MainActivity a, final String prov, final CloudSource.Cfg edit,
                             final boolean cancelable) {
        final boolean b2 = "b2".equals(prov);
        final boolean tg = "tg".equals(prov);
        final boolean sj = "sj".equals(prov);
        final boolean cf = "cf".equals(prov);
        final CloudSource.Cfg old = edit != null ? edit : new CloudSource.Cfg();
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(22), a.dp(4), a.dp(22), a.dp(4));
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

        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(b2 ? "Backblaze B2" : tg ? "Tigris" : "fb".equals(prov) ? "Filebase" : "bb".equals(prov) ? "DBByte" : "ip".equals(prov) ? "IPSwarm" : ic ? "Impossible Cloud" : sb ? "Supabase" : sj ? "Storj" : db ? "Dropbox" : pc ? "pCloud"
                        : drive ? "Google Drive" : "Cloudflare")
                .setView(sv)
                .setPositiveButton("Connect", null)
                .setNegativeButton("Back", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (edit != null) accounts(a, cancelable);
                        else chooseProvider(a, cancelable);
                    }
                })
                .setCancelable(false)
                .create();
        dlg.show();
        // set after show() so a failed login keeps the dialog open
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final CloudSource.Cfg g = new CloudSource.Cfg();
                g.id = old.id;
                g.on = old.on;            // editing does not switch an account back on
                g.prov = prov;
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
                                    btn.setText("Connect");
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

    private static void showError(MainActivity a, String message) {
        new AlertDialog.Builder(a)
                .setTitle("Could not connect")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }
}
