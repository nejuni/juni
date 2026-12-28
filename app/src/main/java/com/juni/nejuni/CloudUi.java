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
                        else chooseProvider(a, cancelable);
                    }
                })
                .setCancelable(cancelable)
                .show();
    }

    static void chooseProvider(final MainActivity a, final boolean cancelable) {
        String[] items = {"Backblaze B2", "Tigris", "Storj", "Cloudflare (R2 on your own domain)"};
        new AlertDialog.Builder(a)
                .setTitle("Which cloud?")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        form(a, which == 0 ? "b2" : which == 1 ? "tg" : which == 2 ? "sj" : "cf", cancelable);
                    }
                })
                .setNegativeButton("Back", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        chooseSource(a, cancelable);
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

    private static void form(final MainActivity a, final String prov, final boolean cancelable) {
        final boolean b2 = "b2".equals(prov);
        final boolean tg = "tg".equals(prov);
        final boolean sj = "sj".equals(prov);
        final CloudSource.Cfg old = CloudSource.cfg(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(22), a.dp(4), a.dp(22), a.dp(4));
        final EditText f1, f2, f3, f4;
        if (b2) {
            f1 = field(a, box, "Key ID", "keyID from Backblaze App Keys", old.b2id, false, false);
            f2 = field(a, box, "Application key", "shown once when you create the key", old.b2key, true, false);
            f3 = field(a, box, "Bucket name", "e.g. my-music", old.bucket, false, false);
            f4 = field(a, box, "Folder in bucket (optional)", "leave empty if files are at the top", old.prefix, false, false);
        } else if (tg) {
            f1 = field(a, box, "Access key ID", "starts with tid_", old.tgid, false, false);
            f2 = field(a, box, "Secret access key", "starts with tsec_", old.tgkey, true, false);
            f3 = field(a, box, "Bucket name", "e.g. my-music", old.tgbucket, false, false);
            f4 = field(a, box, "Folder in bucket (optional)", "leave empty if files are at the top", old.tgprefix, false, false);
        } else if (sj) {
            f1 = field(a, box, "Access key", "from Storj S3 Credentials", old.sjid, false, false);
            f2 = field(a, box, "Secret key", "shown once when you create it", old.sjkey, true, false);
            f3 = field(a, box, "Bucket name", "e.g. my-music", old.sjbucket, false, false);
            f4 = field(a, box, "Folder in bucket (optional)", "leave empty if files are at the top", old.sjprefix, false, false);
        } else {
            f1 = field(a, box, "Address", "https://music.yourdomain.com", old.base, false, true);
            f2 = field(a, box, "Access token (optional)", "the TOKEN secret of your Worker", old.token, true, false);
            f3 = null;
            f4 = null;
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
                        chooseProvider(a, cancelable);
                    }
                })
                .setCancelable(false)
                .create();
        dlg.show();
        // set after show() so a failed login keeps the dialog open
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // start from the saved settings so the other providers' keys are kept
                final CloudSource.Cfg g = CloudSource.cfg(a);
                if (b2) {
                    g.prov = "b2";
                    g.b2id = f1.getText().toString().trim();
                    g.b2key = f2.getText().toString().trim();
                    g.bucket = f3.getText().toString().trim();
                    g.prefix = CloudSource.normPrefix(f4.getText().toString());
                    if (g.b2id.isEmpty() || g.b2key.isEmpty() || g.bucket.isEmpty()) {
                        showError(a, "Key ID, application key and bucket name are all needed.");
                        return;
                    }
                } else if (tg) {
                    g.prov = "tg";
                    g.tgid = f1.getText().toString().trim();
                    g.tgkey = f2.getText().toString().trim();
                    g.tgbucket = f3.getText().toString().trim();
                    g.tgprefix = CloudSource.normPrefix(f4.getText().toString());
                    if (g.tgid.isEmpty() || g.tgkey.isEmpty() || g.tgbucket.isEmpty()) {
                        showError(a, "Access key ID, secret access key and bucket name are all needed.");
                        return;
                    }
                } else if (sj) {
                    g.prov = "sj";
                    g.sjid = f1.getText().toString().trim();
                    g.sjkey = f2.getText().toString().trim();
                    g.sjbucket = f3.getText().toString().trim();
                    g.sjprefix = CloudSource.normPrefix(f4.getText().toString());
                    if (g.sjid.isEmpty() || g.sjkey.isEmpty() || g.sjbucket.isEmpty()) {
                        showError(a, "Access key, secret key and bucket name are all needed.");
                        return;
                    }
                } else {
                    g.prov = "cf";
                    g.prefix = "";
                    g.base = f1.getText().toString().trim();
                    g.token = f2.getText().toString().trim();
                    if (g.base.isEmpty()) {
                        showError(a, "Enter the address of your music domain.");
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
                                CloudSource.save(a, g);
                                a.cloudConnected(n2);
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
