package com.juni.nejuni;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Arrays;

/** Passphrase dialogs for the encrypted full backup. */
final class SecureUi {
    private SecureUi() {
    }

    interface Pass {
        void ok(char[] pass);
    }

    /** Runs on a background thread; returns null on success or the message to show under the field. */
    interface Attempt {
        String run(char[] pass);
    }

    private static EditText passField(Context c, LinearLayout box, String label) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(12);
        t.setPadding(0, 24, 0, 0);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        EditText e = new EditText(c);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    private static TextView note(Context c, LinearLayout box, String text, int color) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(13);
        if (color != 0) t.setTextColor(color);
        t.setPadding(0, 12, 0, 0);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    /** Export: the passphrase is typed twice and must match. */
    static void exportPass(final MainActivity a, final Pass cb) {
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        final Context c = b.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(22), a.dp(4), a.dp(22), a.dp(4));
        note(c, box, "Saves everything in one file: settings, playlists, favourites, queue, listening history, "
                + "cloud accounts with their keys and tokens, and your Last.fm login.\n\n"
                + "Choose a passphrase (at least " + BackupCrypto.MIN_PASS + " characters). Without it the file cannot "
                + "be opened, and it cannot be recovered.", 0);
        final EditText p1 = passField(c, box, "Passphrase");
        final EditText p2 = passField(c, box, "Repeat passphrase");
        final TextView err = note(c, box, "", 0xFFFF6B6B);
        ScrollView sv = new ScrollView(c);
        sv.addView(box);
        final AlertDialog dlg = b.setTitle("Encrypted full backup").setView(sv)
                .setPositiveButton("Continue", null).setNegativeButton("Cancel", null).create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String s1 = p1.getText().toString();
                String s2 = p2.getText().toString();
                if (s1.length() < BackupCrypto.MIN_PASS) {
                    err.setText("The passphrase needs at least " + BackupCrypto.MIN_PASS + " characters.");
                    return;
                }
                if (!s1.equals(s2)) {
                    err.setText("The two passphrases do not match.");
                    return;
                }
                char[] pass = s1.toCharArray();
                dlg.dismiss();
                cb.ok(pass);
            }
        });
    }

    /** Import: the passphrase is typed once; a wrong one keeps the dialog open for another try. */
    static void importPass(final MainActivity a, final Attempt attempt) {
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        final Context c = b.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(22), a.dp(4), a.dp(22), a.dp(4));
        note(c, box, "Enter the passphrase for this backup. It replaces your settings, cloud accounts and Last.fm "
                + "login, and adds the playlists, favourites and history from the file.", 0);
        final EditText p1 = passField(c, box, "Passphrase");
        final TextView err = note(c, box, "", 0xFFFF6B6B);
        ScrollView sv = new ScrollView(c);
        sv.addView(box);
        final AlertDialog dlg = b.setTitle("Restore everything").setView(sv)
                .setPositiveButton("Restore", null).setNegativeButton("Cancel", null).create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final char[] pass = p1.getText().toString().toCharArray();
                if (pass.length == 0) {
                    err.setText("Enter the passphrase.");
                    return;
                }
                final Button btn = (Button) v;
                btn.setEnabled(false);
                btn.setText("Working\u2026");
                err.setText("");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String problem = attempt.run(pass);
                        Arrays.fill(pass, '\0');
                        a.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (problem == null) {
                                    dlg.dismiss();
                                } else {
                                    err.setText(problem);
                                    btn.setEnabled(true);
                                    btn.setText("Restore");
                                }
                            }
                        });
                    }
                }, "restore").start();
            }
        });
    }
}
