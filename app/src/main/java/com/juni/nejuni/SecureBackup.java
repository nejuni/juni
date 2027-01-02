package com.juni.nejuni;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * One-file encrypted backup of everything: the normal backup (playlists, favourites, queue, settings,
 * EQ, listening history) plus the secrets the plain backup leaves out: cloud accounts with their keys
 * and tokens, the Last.fm login and API key/secret, and the offline scrobble queue.
 */
final class SecureBackup {
    /** Preference files saved with their exact value types. */
    private static final String[] FILES = {"p", "mus_eq", "mus_lastfm", "mus_scrobble_outbox"};
    private static final int MAX_FILE = 64 * 1024 * 1024;

    private SecureBackup() {
    }

    static byte[] export(Context ctx, SQLiteDatabase db, char[] pass) throws Exception {
        JSONObject root = BackupManager.buildJson(ctx, db);
        root.put("kind", "juni-full");
        JSONObject secure = new JSONObject();
        for (String name : FILES) {
            secure.put(name, typed(ctx.getSharedPreferences(name, Context.MODE_PRIVATE), name));
        }
        root.put("secure", secure);
        return BackupCrypto.encrypt(root.toString().getBytes(StandardCharsets.UTF_8), pass);
    }

    /** Decrypts and restores everything. Throws BackupCrypto.WrongPassphraseException for a bad passphrase. */
    static String restore(Context ctx, SQLiteDatabase db, byte[] file, char[] pass) throws Exception {
        byte[] plain = BackupCrypto.decrypt(file, pass);
        JSONObject root = new JSONObject(new String(plain, StandardCharsets.UTF_8));
        if (!"juni-full".equals(root.optString("kind"))) throw new IllegalArgumentException("Not a juni full backup");
        String msg = BackupManager.applyJson(ctx, db, root);
        JSONObject secure = root.optJSONObject("secure");
        if (secure != null) {
            for (String name : FILES) {
                JSONObject o = secure.optJSONObject(name);
                if (o != null) applyTyped(ctx.getSharedPreferences(name, Context.MODE_PRIVATE), o, name);
            }
        }
        LastFmScrobbler.reloadConfig(ctx);
        CloudSource.afterRestore(ctx);

        int accounts = 0;
        try {
            accounts = new JSONArray(ctx.getSharedPreferences("p", Context.MODE_PRIVATE)
                    .getString(CloudSource.P_ACCOUNTS, "[]")).length();
        } catch (Exception ignored) {
        }
        StringBuilder s = new StringBuilder("Restored everything. ").append(msg);
        if (accounts > 0) s.append(", ").append(accounts).append(accounts == 1 ? " cloud account" : " cloud accounts");
        if (LastFmScrobbler.config(ctx).isSignedIn()) s.append(", Last.fm login");
        return s.toString();
    }

    static byte[] readFile(Context ctx, Uri uri) throws Exception {
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("Cannot open file");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_FILE) throw new IllegalStateException("File is too large for a juni backup");
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        }
    }

    static void writeFile(Context ctx, Uri uri, byte[] data) throws Exception {
        try (OutputStream out = ctx.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("Cannot write file");
            out.write(data);
        }
    }

    // ------------------------------------------------------------------ typed preferences

    private static boolean skip(String file, String key) {
        // the folder permission cannot move to another install, and this flag is only UI state
        return "p".equals(file) && ("tree".equals(key) || "reopenSettings".equals(key));
    }

    private static JSONObject typed(SharedPreferences p, String file) throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (v == null || skip(file, k)) continue;
            JSONObject t = new JSONObject();
            if (v instanceof Boolean) {
                t.put("t", "b").put("v", ((Boolean) v).booleanValue());
            } else if (v instanceof Integer) {
                t.put("t", "i").put("v", ((Integer) v).intValue());
            } else if (v instanceof Long) {
                t.put("t", "l").put("v", ((Long) v).longValue());
            } else if (v instanceof Float) {
                t.put("t", "f").put("v", ((Float) v).doubleValue());
            } else if (v instanceof String) {
                t.put("t", "s").put("v", (String) v);
            } else if (v instanceof Set) {
                JSONArray a = new JSONArray();
                for (Object s : (Set<?>) v) a.put(String.valueOf(s));
                t.put("t", "ss").put("v", a);
            } else {
                continue;
            }
            o.put(k, t);
        }
        return o;
    }

    private static void applyTyped(SharedPreferences p, JSONObject o, String file) {
        SharedPreferences.Editor ed = p.edit();
        if ("p".equals(file)) {
            for (String existingKey : new java.util.ArrayList<>(p.getAll().keySet())) {
                if (CloudSource.isCloudPref(existingKey)) ed.remove(existingKey);
            }
        } else {
            ed.clear();
        }
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            if (skip(file, k)) continue;
            JSONObject t = o.optJSONObject(k);
            if (t == null) continue;
            String type = t.optString("t", "");
            if ("b".equals(type)) {
                ed.putBoolean(k, t.optBoolean("v"));
            } else if ("i".equals(type)) {
                ed.putInt(k, t.optInt("v"));
            } else if ("l".equals(type)) {
                ed.putLong(k, t.optLong("v"));
            } else if ("f".equals(type)) {
                ed.putFloat(k, (float) t.optDouble("v"));
            } else if ("s".equals(type)) {
                ed.putString(k, t.optString("v", ""));
            } else if ("ss".equals(type)) {
                HashSet<String> set = new HashSet<>();
                JSONArray a = t.optJSONArray("v");
                if (a != null) {
                    for (int i = 0; i < a.length(); i++) set.add(a.optString(i, ""));
                }
                ed.putStringSet(k, set);
            }
        }
        ed.commit();      // written to disk before the screen is rebuilt
    }
}
