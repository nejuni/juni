package com.juni.nejuni;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.util.Base64;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Cloud music source: Backblaze B2 (private bucket), Tigris or Storj (private buckets) or Cloudflare (R2 behind your own domain).
 * The bucket holds the audio under "music/", plus library.json, covers/, thumbs/ and lyrics/ made by lib.py.
 * Songs are stored in the normal songs table with doc = "cloud:<path>" and played through the URI
 * junicloud://m/<path>, which is turned into a real https URL (with a fresh token) only at play time.
 * Zero third-party libraries: HttpURLConnection + org.json.
 */
final class CloudSource {
    static final String SCHEME = "junicloud";
    static final String DOC = "cloud:";
    /** Non-null stand-in for the SAF tree while in cloud mode, so every "tree != null" check keeps working. */
    static final Uri SENTINEL = Uri.parse("junicloud://root/");

    static final String P_SRC = "cl_src";          // "local" | "cloud"
    static final String P_PROV = "cl_prov";        // "b2" | "cf" | "tg" | "sj"
    static final String P_B2ID = "cl_b2id";
    static final String P_B2KEY = "cl_b2key";
    static final String P_BUCKET = "cl_bucket";
    static final String P_PREFIX = "cl_prefix";
    static final String P_CFBASE = "cl_cfbase";
    static final String P_CFTOKEN = "cl_cftoken";
    static final String P_TGID = "cl_tgid";
    static final String P_TGKEY = "cl_tgkey";
    static final String P_TGBUCKET = "cl_tgbucket";
    static final String P_TGPREFIX = "cl_tgprefix";

    static final String P_SJID = "cl_sjid";
    static final String P_SJKEY = "cl_sjkey";
    static final String P_SJBUCKET = "cl_sjbucket";
    static final String P_SJPREFIX = "cl_sjprefix";

    private static final String SJ_HOST = "gateway.storjshare.io";
    private static final String TG_HOST = "t3.storage.dev";
    private static final long TG_EXPIRES_SEC = 7L * 24 * 3600;       // longest a SigV4 link may live

    private static final String B2_API = "https://api.backblazeb2.com/b2api/";
    private static final long TOKEN_MS = 7L * 24 * 3600 * 1000;      // B2 allows up to 7 days
    private static final long REFRESH_LEFT_MS = 24L * 3600 * 1000;   // renew when under a day is left
    private static final long AUTO_SYNC_GAP_MS = 10L * 60 * 1000;

    static volatile String lastError = "";
    private static volatile long lastSyncDone;

    private static final Object LOCK = new Object();
    private static final Object AUTH = new Object();
    private static final Object HERO = new Object();
    private static final AtomicBoolean refreshing = new AtomicBoolean();
    private static String sDlUrl = "", sBucketName = "", sDlToken = "";
    private static long sTokenExp;

    private CloudSource() {
    }

    static final class Cfg {
        String prov = "b2", b2id = "", b2key = "", bucket = "", prefix = "", base = "", token = "";
        String tgid = "", tgkey = "", tgbucket = "", tgprefix = "";
        String sjid = "", sjkey = "", sjbucket = "", sjprefix = "";
    }

    // ------------------------------------------------------------------ config

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("p", Context.MODE_PRIVATE);
    }

    static boolean cloudMode(Context c) {
        return "cloud".equals(sp(c).getString(P_SRC, ""));
    }

    static boolean isCloudPref(String key) {
        return key != null && key.startsWith("cl_");
    }

    static Cfg cfg(Context c) {
        SharedPreferences p = sp(c);
        Cfg g = new Cfg();
        g.prov = p.getString(P_PROV, "b2");
        g.b2id = p.getString(P_B2ID, "");
        g.b2key = p.getString(P_B2KEY, "");
        g.bucket = p.getString(P_BUCKET, "");
        g.prefix = normPrefix(p.getString(P_PREFIX, ""));
        g.base = p.getString(P_CFBASE, "");
        g.token = p.getString(P_CFTOKEN, "");
        g.tgid = p.getString(P_TGID, "");
        g.tgkey = p.getString(P_TGKEY, "");
        g.tgbucket = p.getString(P_TGBUCKET, "");
        g.tgprefix = normPrefix(p.getString(P_TGPREFIX, ""));
        g.sjid = p.getString(P_SJID, "");
        g.sjkey = p.getString(P_SJKEY, "");
        g.sjbucket = p.getString(P_SJBUCKET, "");
        g.sjprefix = normPrefix(p.getString(P_SJPREFIX, ""));
        return g;
    }

    static String normPrefix(String s) {
        if (s == null) return "";
        s = s.trim();
        while (s.startsWith("/")) s = s.substring(1);
        if (!s.isEmpty() && !s.endsWith("/")) s += "/";
        return s;
    }

    static void save(Context c, Cfg g) {
        sp(c).edit().putString(P_SRC, "cloud").putString(P_PROV, g.prov)
                .putString(P_B2ID, g.b2id).putString(P_B2KEY, g.b2key).putString(P_BUCKET, g.bucket)
                .putString(P_PREFIX, g.prefix).putString(P_CFBASE, g.base).putString(P_CFTOKEN, g.token)
                .putString(P_TGID, g.tgid).putString(P_TGKEY, g.tgkey)
                .putString(P_TGBUCKET, g.tgbucket).putString(P_TGPREFIX, g.tgprefix)
                .putString(P_SJID, g.sjid).putString(P_SJKEY, g.sjkey)
                .putString(P_SJBUCKET, g.sjbucket).putString(P_SJPREFIX, g.sjprefix).apply();
    }

    static void setLocal(Context c) {
        sp(c).edit().putString(P_SRC, "local").apply();
        resetSession();
    }

    static String describe(Context c) {
        Cfg g = cfg(c);
        if ("cf".equals(g.prov)) return "Cloudflare \u00b7 " + g.base;
        if ("tg".equals(g.prov)) {
            return "Tigris \u00b7 " + g.tgbucket + (g.tgprefix.isEmpty() ? "" : "/" + g.tgprefix);
        }
        if ("sj".equals(g.prov)) {
            return "Storj \u00b7 " + g.sjbucket + (g.sjprefix.isEmpty() ? "" : "/" + g.sjprefix);
        }
        return "Backblaze B2 \u00b7 " + g.bucket + (g.prefix.isEmpty() ? "" : "/" + g.prefix);
    }

    private static void resetSession() {
        synchronized (LOCK) {
            sDlUrl = "";
            sBucketName = "";
            sDlToken = "";
            sTokenExp = 0;
        }
    }

    // ------------------------------------------------------------------ uri helpers

    static boolean isCloudDoc(String doc) {
        return doc != null && doc.startsWith(DOC);
    }

    static boolean isCloudUri(String s) {
        return s != null && s.startsWith(SCHEME + ":");
    }

    static String uriForDoc(String doc) {
        return SCHEME + "://m/" + Uri.encode(doc.substring(DOC.length()), "/");
    }

    static String pathOfUri(String uri) {
        String p = Uri.parse(uri).getPath();
        if (p == null) return "";
        while (p.startsWith("/")) p = p.substring(1);
        return p;
    }

    /** Playable uri string for a song doc: cloud docs use junicloud://, local docs use the SAF tree. */
    static String uriFor(Uri tree, String doc) {
        if (isCloudDoc(doc)) return uriForDoc(doc);
        return DocumentsContract.buildDocumentUriUsingTree(tree, doc).toString();
    }

    // ------------------------------------------------------------------ B2 login

    private static String str(JSONObject o, String k) {
        if (o == null || !o.has(k) || o.isNull(k)) return "";
        return o.optString(k, "");
    }

    static String msg(Throwable t) {
        String m = t.getMessage();
        return m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
    }

    /** Logs in to B2 and asks for a read token for the bucket; fills the session fields. */
    static void authorize(Context ctx, Cfg g) throws Exception {
        if (!"b2".equals(g.prov)) return;                 // only B2 needs a login
        synchronized (AUTH) {
            if (g.b2id.isEmpty() || g.b2key.isEmpty() || g.bucket.isEmpty()) {
                throw new Exception("Key ID, application key and bucket name are all needed");
            }
            long now = System.currentTimeMillis();
            synchronized (LOCK) {
                if (!sDlToken.isEmpty() && sBucketName.equals(g.bucket) && sTokenExp - now > REFRESH_LEFT_MS) return;
            }
            String basic = "Basic " + Base64.encodeToString(
                    (g.b2id + ":" + g.b2key).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            JSONObject a = null;
            Exception first = null;
            for (String v : new String[]{"v3", "v2"}) {
                try {
                    a = new JSONObject(http(B2_API + v + "/b2_authorize_account", "GET", basic, null));
                    break;
                } catch (Exception e) {
                    if (first == null) first = e;
                }
            }
            if (a == null) throw first;

            String authToken = str(a, "authorizationToken");
            String accountId = str(a, "accountId");
            JSONObject api = a.optJSONObject("apiInfo");
            JSONObject st = api != null ? api.optJSONObject("storageApi") : null;
            String apiUrl, dlUrl, bucketId, restrictedName;
            if (st != null) {                       // v3 layout
                apiUrl = str(st, "apiUrl");
                dlUrl = str(st, "downloadUrl");
                bucketId = str(st, "bucketId");
                restrictedName = str(st, "bucketName");
            } else {                                // v2 layout
                apiUrl = str(a, "apiUrl");
                dlUrl = str(a, "downloadUrl");
                JSONObject al = a.optJSONObject("allowed");
                bucketId = str(al, "bucketId");
                restrictedName = str(al, "bucketName");
            }
            if (authToken.isEmpty() || apiUrl.isEmpty() || dlUrl.isEmpty()) {
                throw new Exception("Unexpected reply from Backblaze login");
            }
            if (!restrictedName.isEmpty() && !restrictedName.equals(g.bucket)) {
                throw new Exception("This key only works for bucket \"" + restrictedName + "\"");
            }
            if (bucketId.isEmpty()) {
                JSONObject body = new JSONObject();
                body.put("accountId", accountId);
                body.put("bucketName", g.bucket);
                JSONObject lb = b2Post(apiUrl, "b2_list_buckets", authToken, body);
                JSONArray arr = lb.optJSONArray("buckets");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject b = arr.getJSONObject(i);
                        if (g.bucket.equals(str(b, "bucketName"))) bucketId = str(b, "bucketId");
                    }
                }
                if (bucketId.isEmpty()) throw new Exception("Bucket \"" + g.bucket + "\" not found for this key");
            }
            JSONObject body = new JSONObject();
            body.put("bucketId", bucketId);
            body.put("fileNamePrefix", g.prefix);
            body.put("validDurationInSeconds", TOKEN_MS / 1000);
            JSONObject da = b2Post(apiUrl, "b2_get_download_authorization", authToken, body);
            String token = str(da, "authorizationToken");
            if (token.isEmpty()) throw new Exception("Backblaze gave no download token");
            synchronized (LOCK) {
                sDlUrl = dlUrl.endsWith("/") ? dlUrl.substring(0, dlUrl.length() - 1) : dlUrl;
                sBucketName = g.bucket;
                sDlToken = token;
                sTokenExp = System.currentTimeMillis() + TOKEN_MS - 5 * 60 * 1000;
            }
        }
    }

    private static JSONObject b2Post(String apiUrl, String call, String auth, JSONObject body) throws Exception {
        Exception first = null;
        for (String v : new String[]{"v3", "v2"}) {
            try {
                return new JSONObject(http(apiUrl + "/b2api/" + v + "/" + call, "POST", auth, body.toString()));
            } catch (Exception e) {
                if (first == null) first = e;
            }
        }
        throw first;
    }

    static void kickRefresh(Context ctx) {
        if (!refreshing.compareAndSet(false, true)) return;
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    authorize(app, cfg(app));
                } catch (Throwable t) {
                    lastError = msg(t);
                } finally {
                    refreshing.set(false);
                }
            }
        }, "cloud-auth").start();
    }

    /** Call at startup so the first play does not have to wait for the login. */
    static void warm(Context ctx) {
        if (cloudMode(ctx) && "b2".equals(cfg(ctx).prov)) kickRefresh(ctx);
    }

    private static void ensureToken(Context ctx, Cfg g) throws Exception {
        boolean main = Looper.myLooper() == Looper.getMainLooper();
        long now = System.currentTimeMillis();
        boolean have;
        long left;
        synchronized (LOCK) {
            have = !sDlToken.isEmpty() && sBucketName.equals(g.bucket) && sTokenExp > now;
            left = sTokenExp - now;
        }
        if (have && left > REFRESH_LEFT_MS) return;
        if (main) {                                  // never touch the network on the UI thread
            kickRefresh(ctx);
            if (have) return;
            throw new Exception("Cloud login is not ready yet");
        }
        try {
            authorize(ctx, g);
        } catch (Exception e) {
            if (!have) throw e;                      // the old token still works, keep using it
        }
    }

    // ------------------------------------------------------------------ urls

    private static String enc(String path) {
        return Uri.encode(path, "/");
    }

    static String urlFor(Context ctx, Cfg g, String path) throws Exception {
        if ("cf".equals(g.prov)) {
            String base = g.base.trim();
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String u = base + "/" + enc(g.prefix + path);
            return g.token.isEmpty() ? u : u + "?token=" + Uri.encode(g.token);
        }
        if ("tg".equals(g.prov)) {
            // Tigris only accepts the bucket name in the host (virtual-hosted style) for new buckets
            return TigrisSigner.presignGet(g.tgbucket + "." + TG_HOST, g.tgprefix + path, g.tgid, g.tgkey,
                    "auto", System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        if ("sj".equals(g.prov)) {
            // Storj's gateway takes the bucket in the path; it accepts any region name when signing
            return TigrisSigner.presignGet(SJ_HOST, g.sjbucket + "/" + g.sjprefix + path, g.sjid, g.sjkey,
                    "us-east-1", System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        ensureToken(ctx, g);
        synchronized (LOCK) {
            return sDlUrl + "/file/" + Uri.encode(sBucketName) + "/" + enc(g.prefix + path)
                    + "?Authorization=" + Uri.encode(sDlToken);
        }
    }

    static String urlFor(Context ctx, String path) throws Exception {
        return urlFor(ctx, cfg(ctx), path);
    }

    /** Real https url for MediaPlayer, or null when the login is not ready (callers retry off the main thread). */
    static String resolve(Context ctx, String uriString) {
        if (!isCloudUri(uriString)) return uriString;
        try {
            return urlFor(ctx, pathOfUri(uriString));
        } catch (Throwable t) {
            lastError = msg(t);
            return null;
        }
    }

    // ------------------------------------------------------------------ http

    private static String errText(HttpURLConnection c, int code) {
        String body = "";
        try (InputStream in = c.getErrorStream()) {
            if (in != null) body = new String(readAll(in, 64 * 1024), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
        String m = body;
        try {
            String j = new JSONObject(body).optString("message", "");
            if (!j.isEmpty()) m = j;
        } catch (Throwable ignored) {
        }
        int from = body.indexOf("<Message>"), to = body.indexOf("</Message>");   // S3 / Tigris errors are XML
        if (from >= 0 && to > from) m = body.substring(from + 9, to);
        if (m.length() > 160) m = m.substring(0, 160);
        return "HTTP " + code + (m.isEmpty() ? "" : ": " + m);
    }

    private static byte[] readAll(InputStream in, int cap) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n, total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > cap) throw new Exception("File is bigger than expected");
            bo.write(buf, 0, n);
        }
        return bo.toByteArray();
    }

    private static String http(String url, String method, String auth, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestMethod(method);
            c.setRequestProperty("User-Agent", "juni");
            if (auth != null) c.setRequestProperty("Authorization", auth);
            if (body != null) {
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setFixedLengthStreamingMode(b.length);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(b);
                }
            }
            int code = c.getResponseCode();
            if (code >= 400) throw new Exception(errText(c, code));
            try (InputStream in = c.getInputStream()) {
                return new String(readAll(in, 8 * 1024 * 1024), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private static byte[] getBytes(String url, int cap) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "juni");
            int code = c.getResponseCode();
            if (code != 200) throw new Exception(errText(c, code));
            try (InputStream in = c.getInputStream()) {
                return readAll(in, cap);
            }
        } finally {
            c.disconnect();
        }
    }

    /** Downloads a bucket file by relative path; renews an expired token once. */
    static byte[] fetch(Context ctx, String path, int cap) throws Exception {
        try {
            return getBytes(urlFor(ctx, path), cap);
        } catch (Exception e) {
            String m = msg(e);
            if (m.startsWith("HTTP 401") || m.startsWith("HTTP 403")) {
                if (Looper.myLooper() == Looper.getMainLooper()) throw e;
                resetSession();
                return getBytes(urlFor(ctx, path), cap);
            }
            throw e;
        }
    }

    /** Stream for lyrics sidecars (called off the main thread). */
    static InputStream open(Context ctx, Uri uri) throws Exception {
        return new ByteArrayInputStream(fetch(ctx, pathOfUri(uri.toString()), 512 * 1024));
    }

    // ------------------------------------------------------------------ connection test

    /** Logs in, downloads library.json and returns the number of songs. Does not save anything. */
    static int test(Context ctx, Cfg g) throws Exception {
        resetSession();
        if ("cf".equals(g.prov)) {
            String b = g.base.trim().toLowerCase();
            if (!b.startsWith("https://")) throw new Exception("The address must start with https://");
        } else if ("tg".equals(g.prov)) {
            if (!g.tgbucket.matches("[a-z0-9][a-z0-9-]*")) {
                throw new Exception("The bucket name may only have small letters, numbers and hyphens");
            }
        } else if ("sj".equals(g.prov)) {
            if (!g.sjbucket.matches("[a-z0-9][a-z0-9.-]*")) {
                throw new Exception("The bucket name may only have small letters, numbers, dots and hyphens");
            }
        } else {
            authorize(ctx, g);
        }
        byte[] raw;
        try {
            raw = getBytes(urlFor(ctx, g, "library.json"), 96 * 1024 * 1024);
        } catch (Exception e) {
            if (msg(e).startsWith("HTTP 404")) {
                String folder = "tg".equals(g.prov) ? g.tgprefix
                        : "sj".equals(g.prov) ? g.sjprefix : g.prefix;
                throw new Exception("Connected, but library.json is not in the bucket"
                        + (folder.isEmpty() ? "" : " folder \"" + folder + "\"")
                        + ". Upload the output of lib.py first.");
            }
            throw e;
        }
        JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        return root.getJSONArray("songs").length();
    }

    // ------------------------------------------------------------------ library sync

    static boolean shouldAutoSync() {
        return System.currentTimeMillis() - lastSyncDone > AUTO_SYNC_GAP_MS;
    }

    private static void toast(Context ctx, final String text) {
        final Context app = ctx.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(app, text, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Runs on the LibScanner thread; reuses its progress fields so the existing refresh bar works. */
    static void sync(Context ctx, SQLiteDatabase db, LibScanner sc) {
        try {
            doSync(ctx, db, sc);
            lastError = "";
        } catch (Throwable t) {
            lastError = msg(t);
            toast(ctx, "Cloud sync failed: " + lastError);
        }
    }

    private static String nz(String s) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s;
    }

    private static void bindAll(SQLiteStatement st, int from, Object[] v) {
        for (int i = 0; i < v.length; i++) {
            Object o = v[i];
            int idx = from + i;
            if (o == null) st.bindNull(idx);
            else if (o instanceof Long) st.bindLong(idx, (Long) o);
            else if (o instanceof Integer) st.bindLong(idx, (Integer) o);
            else st.bindString(idx, o.toString());
        }
    }

    private static void doSync(final Context ctx, SQLiteDatabase db, final LibScanner sc) throws Exception {
        sc.phase = 1;
        byte[] raw = fetch(ctx, "library.json", 96 * 1024 * 1024);
        JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        JSONArray arr = root.getJSONArray("songs");
        int n = arr.length();

        LinkedHashMap<String, String[]> art = new LinkedHashMap<>();   // album key -> {thumb, cover}
        db.execSQL("UPDATE songs SET seen=0");
        db.beginTransaction();
        try {
            SQLiteStatement upd = db.compileStatement("UPDATE songs SET seen=1,folder=?,cover=?,lrc_doc=?,size=?,"
                    + "mtime=?,ext=?,meta=1,title=?,artist=?,pa=?,aartist=?,album=?,akey=?,year=?,track=?,dur=?,"
                    + "bitrate=? WHERE doc=?");
            SQLiteStatement ins = db.compileStatement("INSERT INTO songs(doc,folder,cover,lrc_doc,size,mtime,ext,"
                    + "meta,seen,title,artist,pa,aartist,album,akey,year,track,dur,bitrate)"
                    + " VALUES(?,?,?,?,?,?,?,1,1,?,?,?,?,?,?,?,?,?,?)");
            try {
                for (int i = 0; i < n && !sc.cancel; i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String path = str(o, "path");
                    if (path.isEmpty()) continue;
                    int slash = path.lastIndexOf('/');
                    String file = slash >= 0 ? path.substring(slash + 1) : path;
                    int dot = file.lastIndexOf('.');
                    String stem = dot > 0 ? file.substring(0, dot) : file;

                    String title = nz(str(o, "title"));
                    String artist = nz(str(o, "artist"));
                    String aartist = nz(str(o, "albumartist"));
                    String album = nz(str(o, "album"));
                    String folder = nz(str(o, "folder"));
                    if (folder == null) folder = "Cloud";
                    if (title == null) title = stem;
                    if (artist == null) artist = aartist;
                    if (aartist == null) aartist = artist;
                    if (artist == null) {
                        artist = LibScanner.UNKNOWN;
                        aartist = LibScanner.UNKNOWN;
                    }
                    if (album == null) album = folder;
                    String akey = LibScanner.key(aartist, album);
                    String pa = LibScanner.primary(artist, aartist);

                    String thumb = str(o, "thumb");
                    String cover = str(o, "cover");
                    String lyrics = str(o, "lyrics");
                    String[] have = art.get(akey);
                    if (have == null || (have[0].isEmpty() && have[1].isEmpty())) {
                        art.put(akey, new String[]{thumb, cover});
                    }

                    String doc = DOC + path;
                    Object[] v = new Object[]{
                            folder, cover.isEmpty() ? null : cover, lyrics.isEmpty() ? null : DOC + lyrics,
                            o.optLong("size", 0), o.optLong("mtime", 0), str(o, "ext").toLowerCase(),
                            title, artist, pa, aartist, album, akey,
                            o.optInt("year", 0), o.optInt("track", 0), o.optLong("duration_ms", 0),
                            o.optInt("bitrate", 0)};
                    bindAll(upd, 1, v);
                    upd.bindString(v.length + 1, doc);
                    if (upd.executeUpdateDelete() == 0) {
                        ins.bindString(1, doc);
                        bindAll(ins, 2, v);
                        ins.executeInsert();
                    }
                    sc.found = i + 1;
                }
            } finally {
                upd.close();
                ins.close();
            }
            if (!sc.cancel) db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (sc.cancel) return;
        db.execSQL("DELETE FROM songs WHERE seen=0");

        // thumbnails for albums that do not have one on disk yet
        final ArrayList<String[]> todo = new ArrayList<>();
        for (Map.Entry<String, String[]> e : art.entrySet()) {
            if (!ArtCache.file(e.getKey()).exists()) {
                todo.add(new String[]{e.getKey(), e.getValue()[0], e.getValue()[1]});
            }
        }
        sc.phase = 2;
        sc.total = todo.size();
        sc.done.set(0);
        if (!todo.isEmpty()) {
            ExecutorService pool = Executors.newFixedThreadPool(3);
            for (final String[] t : todo) {
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (!sc.cancel) fetchThumb(ctx, t[0], t[1], t[2]);
                        } catch (Throwable ignored) {
                        }
                        sc.done.incrementAndGet();
                    }
                });
            }
            pool.shutdown();
            while (!pool.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                if (sc.cancel) pool.shutdownNow();
            }
        }
        lastSyncDone = System.currentTimeMillis();
    }

    private static void fetchThumb(Context ctx, String akey, String thumb, String cover) throws Exception {
        byte[] d = null;
        if (!thumb.isEmpty()) {
            d = fetch(ctx, thumb, 2 * 1024 * 1024);
        } else if (!cover.isEmpty()) {
            d = downscaleJpeg(fetch(ctx, cover, 12 * 1024 * 1024), LibScanner.ART);
        }
        if (d == null || d.length == 0) return;
        File tmp = new File(ArtCache.dir(), akey + ".tmp" + Thread.currentThread().getId());
        try (FileOutputStream fo = new FileOutputStream(tmp)) {
            fo.write(d);
        }
        if (!tmp.renameTo(ArtCache.file(akey))) tmp.delete();
    }

    private static byte[] downscaleJpeg(byte[] d, int px) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int s = 1;
        while (o.outWidth / (s * 2) >= px && o.outHeight / (s * 2) >= px) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight();
        float sc = Math.min(1f, (float) px / Math.min(w, h));
        if (sc < 1f) {
            Bitmap nb = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)), true);
            if (nb != b) {
                b.recycle();
                b = nb;
            }
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 88, bo);
        b.recycle();
        return bo.toByteArray();
    }

    // ------------------------------------------------------------------ full-size cover for Now Playing

    private static String md5(String s) {
        try {
            byte[] h = MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    /** Original cover of a cloud song (cached on disk), or null. Call off the main thread. */
    static byte[] heroBytes(Context ctx, String uriString) {
        synchronized (HERO) {
            try {
                String doc = DOC + pathOfUri(uriString);
                String cover = null;
                Cursor c = Db.get(ctx).rawQuery("SELECT cover FROM songs WHERE doc=? LIMIT 1", new String[]{doc});
                try {
                    if (c.moveToFirst()) cover = c.getString(0);
                } finally {
                    c.close();
                }
                if (cover == null || cover.isEmpty()) return null;
                File dir = new File(ctx.getApplicationContext().getCacheDir(), "hero");
                dir.mkdirs();
                File f = new File(dir, md5(cover) + ".img");
                if (f.exists() && f.length() > 0) {
                    f.setLastModified(System.currentTimeMillis());
                    try (FileInputStream in = new FileInputStream(f)) {
                        return readAll(in, 16 * 1024 * 1024);
                    }
                }
                byte[] d = fetch(ctx, cover, 12 * 1024 * 1024);
                File tmp = new File(dir, f.getName() + ".tmp");
                try (FileOutputStream fo = new FileOutputStream(tmp)) {
                    fo.write(d);
                }
                if (!tmp.renameTo(f)) tmp.delete();
                prune(dir);
                return d;
            } catch (Throwable t) {
                return null;
            }
        }
    }

    private static void prune(File dir) {
        File[] fs = dir.listFiles();
        if (fs == null || fs.length <= 60) return;
        Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < fs.length - 40; i++) fs[i].delete();
    }
}
