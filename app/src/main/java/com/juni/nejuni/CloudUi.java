package com.juni.nejuni;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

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

    /** The connected accounts; all of them together make up the library. */
    static void accounts(final MainActivity a, final boolean cancelable) {
        final ArrayList<CloudSource.Cfg> list = CloudSource.accounts(a);
        final String[] items = new String[list.size() + 1];
        for (int i = 0; i < list.size(); i++) items[i] = list.get(i).label();
        items[list.size()] = "+ Add account";
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("Cloud accounts")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == list.size()) chooseProvider(a, cancelable);
                        else account(a, list.get(which), list.size(), cancelable);
                    }
                })
                .setNegativeButton("Close", null)
                .setCancelable(cancelable);
        if (!CloudSource.cloudMode(a)) {
            b.setPositiveButton("Use these", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    CloudSource.activate(a);
                    a.cloudConnected(-1, true);
                }
            });
        }
        b.show();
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
        String[] items = {"Backblaze B2", "Tigris", "Storj", "Cloudflare (R2 on your own domain)"};
        new AlertDialog.Builder(a)
                .setTitle("Which cloud?")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String prov = which == 0 ? "b2" : which == 1 ? "tg" : which == 2 ? "sj" : "cf";
                        form(a, prov, null, cancelable);
                    }
                })
                .setNegativeButton("Back", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (CloudSource.accounts(a).isEmpty()) chooseSource(a, cancelable);
                        else accounts(a, cancelable);
                    }
                })
                .setCancelable(false)
                .show();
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
        final EditText f1, f2, f3, f4;
        if (cf) {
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
                .setTitle(b2 ? "Backblaze B2" : tg ? "Tigris" : sj ? "Storj" : "Cloudflare")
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
                g.prov = prov;
                if (cf) {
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
