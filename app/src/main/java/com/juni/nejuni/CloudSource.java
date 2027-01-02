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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Several accounts can be connected at once; their library.json files are merged into one library.
 *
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
    static final String P_ACCOUNTS = "cl_accounts";  // JSON array of accounts
    private static final String P_PARKED_FAVS = "cl_parked_favs";  // favourites whose songs are not listed now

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
    private static final String ROUTES_FILE = "cloud_routes.json";    // library path -> account id
    private static volatile Map<String, String> routes;
    private static final AtomicBoolean refreshing = new AtomicBoolean();
    /** B2 download tokens, one per account. */
    private static final HashMap<String, Session> sessions = new HashMap<>();

    private static final class Session {
        String dlUrl, token;
        long exp;
    }

    private CloudSource() {
    }

    /** One cloud account. "user" and "key" are the key ID and secret (unused for Cloudflare). */
    static final class Cfg {
        String id = "", prov = "b2", note = "", user = "", key = "", bucket = "", prefix = "", base = "", token = "";
        boolean on = true;   // switched-off accounts stay saved but are left out of the library

        String providerName() {
            return CloudSource.providerName(prov);
        }

        String location() {
            if ("cf".equals(prov)) return base;
            if (DriveSources.handles(prov)) return prefix.isEmpty() ? "top folder" : prefix;
            return bucket + (prefix.isEmpty() ? "" : "/" + prefix);
        }

        String displayTitle() {
            String n = note == null ? "" : note.trim();
            return n.isEmpty() ? providerName() + " \u00b7 " + location() : n;
        }

        String displaySub() {
            return providerName() + " \u00b7 " + location();
        }

        String label() {
            String n = note == null ? "" : note.trim();
            if (!n.isEmpty()) return n + " (" + providerName() + ")";
            return providerName() + " \u00b7 " + location();
        }

        String sessionKey() {
            return user + "\n" + key + "\n" + bucket + "\n" + prefix;
        }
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

    static synchronized ArrayList<Cfg> accounts(Context c) {
        ArrayList<Cfg> out = new ArrayList<>();
        SharedPreferences p = sp(c);
        String json = p.getString(P_ACCOUNTS, null);
        if (json == null) {                               // first run after the update: keep the old login
            Cfg old = legacy(p);
            if (old != null) {
                out.add(old);
                store(c, out);
            }
            return out;
        }
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Cfg g = new Cfg();
                g.id = str(o, "id");
                g.prov = str(o, "prov");
                g.note = str(o, "note");
                g.user = str(o, "user");
                g.key = str(o, "key");
                g.bucket = str(o, "bucket");
                g.prefix = str(o, "prefix");
                g.base = str(o, "base");
                g.token = str(o, "token");
                g.on = o.optBoolean("on", true);
                out.add(g);
            }
        } catch (Exception e) {
            lastError = msg(e);
        }
        return out;
    }

    private static Cfg legacy(SharedPreferences p) {
        Cfg g = new Cfg();
        g.id = "1";
        g.prov = p.getString("cl_prov", "b2");
        String k = "tg".equals(g.prov) ? "cl_tg" : "sj".equals(g.prov) ? "cl_sj" : "";
        if ("cf".equals(g.prov)) {
            g.base = p.getString("cl_cfbase", "");
            g.token = p.getString("cl_cftoken", "");
            g.prefix = normPrefix(p.getString("cl_prefix", ""));
            return g.base.isEmpty() ? null : g;
        }
        g.user = p.getString(k.isEmpty() ? "cl_b2id" : k + "id", "");
        g.key = p.getString(k.isEmpty() ? "cl_b2key" : k + "key", "");
        g.bucket = p.getString(k.isEmpty() ? "cl_bucket" : k + "bucket", "");
        g.prefix = normPrefix(p.getString(k.isEmpty() ? "cl_prefix" : k + "prefix", ""));
        return g.user.isEmpty() || g.bucket.isEmpty() ? null : g;
    }

    private static void store(Context c, ArrayList<Cfg> list) {
        JSONArray a = new JSONArray();
        try {
            for (Cfg g : list) {
                a.put(new JSONObject().put("id", g.id).put("prov", g.prov).put("note", g.note).put("user", g.user)
                        .put("key", g.key).put("bucket", g.bucket).put("prefix", g.prefix)
                        .put("base", g.base).put("token", g.token).put("on", g.on));
            }
        } catch (Exception ignored) {
        }
        sp(c).edit().putString(P_ACCOUNTS, a.toString()).apply();
    }

    static String normPrefix(String s) {
        if (s == null) return "";
        s = s.trim();
        while (s.startsWith("/")) s = s.substring(1);
        if (!s.isEmpty() && !s.endsWith("/")) s += "/";
        return s;
    }

    /** Adds a new account, or replaces the one with the same id, and switches to cloud mode. */
    static synchronized void save(Context c, Cfg g) {
        ArrayList<Cfg> list = accounts(c);
        if (g.id.isEmpty()) {
            String baseId = Long.toHexString(System.currentTimeMillis());
            String cand = baseId;
            int n = 1;
            while (containsId(list, cand)) cand = baseId + "_" + (n++);
            g.id = cand;
        }
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(g.id)) {
                list.set(i, g);
                found = true;
            }
        }
        if (!found) list.add(g);
        store(c, list);
        activate(c);
    }

    private static boolean containsId(ArrayList<Cfg> list, String id) {
        for (Cfg g : list) {
            if (id.equals(g.id)) return true;
        }
        return false;
    }

    static synchronized void remove(Context c, String id) {
        ArrayList<Cfg> list = accounts(c);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(id)) list.remove(i);
        }
        boolean anyOn = false;
        for (Cfg g : list) anyOn |= g.on;
        if (!anyOn && !list.isEmpty()) list.get(0).on = true;   // never leave every account off
        store(c, list);
        if (list.isEmpty() && cloudMode(c)) {
            setLocal(c);
        }
    }

    static String providerName(String prov) {
        if ("cf".equals(prov)) return "Cloudflare R2";
        if ("db".equals(prov)) return "Dropbox";
        if ("gd".equals(prov)) return "Google Drive";
        if ("pc".equals(prov)) return "pCloud";
        if ("fb".equals(prov)) return "Filebase";
        if ("bb".equals(prov)) return "DBByte";
        if ("ip".equals(prov)) return "IPSwarm";
        if ("ic".equals(prov)) return "Impossible Cloud";
        if ("sb".equals(prov)) return "Supabase";
        if ("tg".equals(prov)) return "Tigris";
        if ("sj".equals(prov)) return "Storj";
        return "Backblaze B2";
    }

    private static volatile Map<String, Integer> cachedCounts;

    static Map<String, Integer> accountSongCountsIfReady() {
        Map<String, Integer> cc = cachedCounts;
        if (cc != null) return cc;
        Map<String, String> r = routes;
        if (r == null) return null;
        return computeCounts(r);
    }

    static Map<String, Integer> accountSongCounts(Context c) {
        Map<String, Integer> cc = cachedCounts;
        if (cc != null) return cc;
        return computeCounts(routes(c));
    }

    private static Map<String, Integer> computeCounts(Map<String, String> r) {
        HashMap<String, Integer> counts = new HashMap<>();
        for (Map.Entry<String, String> e : r.entrySet()) {
            String p = e.getKey();
            // Skip cover/thumb/lyrics asset routes; count audio paths only
            if (p.startsWith("thumbs/") || p.startsWith("covers/") || p.startsWith("lyrics/")) continue;
            if (p.startsWith("@")) {
                int s = p.indexOf('/');
                if (s > 0 && (p.startsWith("thumbs/", s + 1) || p.startsWith("covers/", s + 1) || p.startsWith("lyrics/", s + 1))) {
                    continue;
                }
            }
            String id = e.getValue();
            Integer cur = counts.get(id);
            counts.put(id, cur == null ? 1 : cur + 1);
        }
        cachedCounts = counts;
        return counts;
    }

    /** The accounts that are switched on; only these make up the library. */
    static ArrayList<Cfg> activeAccounts(Context c) {
        ArrayList<Cfg> out = new ArrayList<>();
        for (Cfg g : accounts(c)) {
            if (g.on) out.add(g);
        }
        return out;
    }

    /** Switches one account on or off. Returns false if that would leave none on. */
    static synchronized boolean setOn(Context c, String id, boolean on) {
        ArrayList<Cfg> list = accounts(c);
        boolean anyOn = false;
        for (Cfg g : list) {
            if (g.id.equals(id)) g.on = on;
            anyOn |= g.on;
        }
        if (!anyOn) return false;
        store(c, list);
        return true;
    }

    static void activate(Context c) {
        sp(c).edit().putString(P_SRC, "cloud").apply();
    }

    static void setLocal(Context c) {
        sp(c).edit().putString(P_SRC, "local").apply();
        resetSession();
    }

    static String describe(Context c) {
        ArrayList<Cfg> list = activeAccounts(c);
        if (list.size() == 1) return list.get(0).label();
        return list.size() + " cloud accounts";
    }

    private static void resetSession() {
        synchronized (LOCK) {
            sessions.clear();
        }
        DriveSources.reset();
    }

    /** Forgets cached logins and library routes after a restore replaced the saved accounts. */
    static void afterRestore(Context c) {
        resetSession();
        routes = null;
        cachedCounts = null;
        new File(c.getApplicationContext().getFilesDir(), ROUTES_FILE).delete();
    }

    // ------------------------------------------------------------------ routes

    private static Map<String, String> routes(Context c) {
        Map<String, String> r = routes;
        if (r != null) return r;
        r = new HashMap<>();
        File f = new File(c.getApplicationContext().getFilesDir(), ROUTES_FILE);
        if (f.exists()) {
            try (FileInputStream in = new FileInputStream(f)) {
                JSONObject o = new JSONObject(new String(readAll(in, 32 * 1024 * 1024), StandardCharsets.UTF_8));
                for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                    String k = it.next();
                    r.put(k, o.getString(k));
                }
            } catch (Exception e) {
                lastError = msg(e);
            }
        }
        routes = r;
        return r;
    }

    private static void saveRoutes(Context c, Map<String, String> r) {
        routes = r;
        cachedCounts = null;
        File dir = c.getApplicationContext().getFilesDir();
        File tmp = new File(dir, ROUTES_FILE + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(new JSONObject(r).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            lastError = msg(e);
            return;
        }
        if (!tmp.renameTo(new File(dir, ROUTES_FILE))) tmp.delete();
    }

    /** The account that holds a library path; unknown paths go to the first account. */
    private static Cfg accountFor(Context c, String path) throws Exception {
        ArrayList<Cfg> list = activeAccounts(c);
        if (list.isEmpty()) throw new Exception("No cloud account is set up");
        String id = null;
        int slash = path.indexOf('/');
        if (path.startsWith("@") && slash > 0) id = path.substring(1, slash);
        if (id == null) id = routes(c).get(path);
        for (Cfg g : list) {
            if (g.id.equals(id)) return g;
        }
        return list.get(0);
    }

    /** Removes the "@account/" mark that is added when two accounts use the same file name. */
    private static String bucketPath(String path) {
        int slash = path.indexOf('/');
        return path.startsWith("@") && slash > 0 ? path.substring(slash + 1) : path;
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
            if (g.user.isEmpty() || g.key.isEmpty() || g.bucket.isEmpty()) {
                throw new Exception("Key ID, application key and bucket name are all needed");
            }
            long now = System.currentTimeMillis();
            synchronized (LOCK) {
                Session have = sessions.get(g.sessionKey());
                if (have != null && have.exp - now > REFRESH_LEFT_MS) return;
            }
            String basic = "Basic " + Base64.encodeToString(
                    (g.user + ":" + g.key).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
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
                Session s = new Session();
                s.dlUrl = dlUrl.endsWith("/") ? dlUrl.substring(0, dlUrl.length() - 1) : dlUrl;
                s.token = token;
                s.exp = System.currentTimeMillis() + TOKEN_MS - 5 * 60 * 1000;
                sessions.put(g.sessionKey(), s);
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
                    for (Cfg g : activeAccounts(app)) {
                        try {
                            authorize(app, g);
                        } catch (Throwable t) {
                            lastError = msg(t);
                        }
                    }
                } finally {
                    refreshing.set(false);
                }
            }
        }, "cloud-auth").start();
    }

    /** Call at startup so the first play does not have to wait for the login. */
    static void warm(Context ctx) {
        if (cloudMode(ctx)) kickRefresh(ctx);
    }

    private static Session ensureToken(Context ctx, Cfg g) throws Exception {
        boolean main = Looper.myLooper() == Looper.getMainLooper();
        long now = System.currentTimeMillis();
        Session s;
        synchronized (LOCK) {
            s = sessions.get(g.sessionKey());
        }
        if (s != null && s.exp <= now) s = null;
        if (s != null && s.exp - now > REFRESH_LEFT_MS) return s;
        if (main) {                                  // never touch the network on the UI thread
            kickRefresh(ctx);
            if (s != null) return s;
            throw new Exception("Cloud login is not ready yet");
        }
        try {
            authorize(ctx, g);
        } catch (Exception e) {
            if (s != null) return s;                 // the old token still works, keep using it
            throw e;
        }
        synchronized (LOCK) {
            return sessions.get(g.sessionKey());
        }
    }

    // ------------------------------------------------------------------ urls

    private static String enc(String path) {
        return Uri.encode(path, "/");
    }

    static String urlFor(Context ctx, Cfg g, String path) throws Exception {
        if (DriveSources.handles(g.prov)) return DriveSources.urlFor(g, bucketPath(path));
        String key = g.prefix + bucketPath(path);
        if ("cf".equals(g.prov)) {
            String base = g.base.trim();
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String u = base + "/" + enc(key);
            return g.token.isEmpty() ? u : u + "?token=" + Uri.encode(g.token);
        }
        if ("tg".equals(g.prov)) {
            // Tigris only accepts the bucket name in the host (virtual-hosted style) for new buckets
            return TigrisSigner.presignGet(g.bucket + "." + TG_HOST, key, g.user, g.key,
                    "auto", System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        if ("sj".equals(g.prov)) {
            // Storj's gateway takes the bucket in the path; it accepts any region name when signing
            return TigrisSigner.presignGet(SJ_HOST, g.bucket + "/" + key, g.user, g.key,
                    "us-east-1", System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        if ("fb".equals(g.prov)) {
            return TigrisSigner.presignGet("s3.filebase.io", g.bucket + "/" + key, g.user, g.key,
                    "auto", System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        if ("bb".equals(g.prov)) {
            // path style; the key ID is dbs_..., the secret is the dbk_ API key
            return TigrisSigner.presignGet("s3.dbbyte.com", g.bucket + "/" + key, g.user, g.key,
                    "us-east-1", System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        if ("ip".equals(g.prov)) {
            // Garage server: path style, region "garage"
            return TigrisSigner.presignGet("s3.ipswarm.com", g.bucket + "/" + key, g.user, g.key,
                    "garage", System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        if ("ic".equals(g.prov)) {
            // token = the bucket's region; a bucket only answers on its own region's endpoint
            return TigrisSigner.presignGet(g.token + ".storage.impossibleapi.net", g.bucket + "/" + key,
                    g.user, g.key, g.token, System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        if ("sb".equals(g.prov)) {
            // base = the project's storage host, token = its region
            return TigrisSigner.presignGet(g.base, "storage/v1/s3/" + g.bucket + "/" + key, g.user, g.key,
                    g.token, System.currentTimeMillis(), TG_EXPIRES_SEC);
        }
        Session s = ensureToken(ctx, g);
        return s.dlUrl + "/file/" + Uri.encode(g.bucket) + "/" + enc(key)
                + "?Authorization=" + Uri.encode(s.token);
    }

    static String urlFor(Context ctx, String path) throws Exception {
        return urlFor(ctx, accountFor(ctx, path), path);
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
            Map<String, String> headers = DriveSources.headers(url);
            if (headers != null) {
                for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            }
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
            if (m.startsWith("HTTP 401") || m.startsWith("HTTP 403") || m.startsWith("HTTP 410")) {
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

    private static void invalidateAccount(Cfg g) {
        if (g == null) return;
        synchronized (LOCK) {
            sessions.remove(g.sessionKey());
        }
        DriveSources.invalidate(g);
    }

    /** Logs in, downloads library.json and returns the number of songs. Does not save anything. */
    static int test(Context ctx, Cfg g) throws Exception {
        invalidateAccount(g);
        if ("cf".equals(g.prov)) {
            String b = g.base.trim().toLowerCase();
            if (!b.startsWith("https://")) throw new Exception("The address must start with https://");
        } else if ("tg".equals(g.prov) || "sj".equals(g.prov)) {
            if (!g.bucket.matches("[a-z0-9][a-z0-9.-]*")) {
                throw new Exception("The bucket name may only have small letters, numbers, dots and hyphens");
            }
        }
        return library(ctx, g).length();
    }

    private static JSONArray library(Context ctx, Cfg g) throws Exception {
        byte[] raw;
        try {
            authorize(ctx, g);
            raw = getBytes(urlFor(ctx, g, "library.json"), 96 * 1024 * 1024);
        } catch (Exception e) {
            if (msg(e).startsWith("HTTP 404")) {
                throw new Exception("Connected, but library.json is not in the bucket"
                        + (g.prefix.isEmpty() ? "" : " folder \"" + g.prefix + "\"")
                        + ". Upload the output of lib.py first.");
            }
            throw e;
        }
        return new JSONObject(new String(raw, StandardCharsets.UTF_8)).getJSONArray("songs");
    }

    /** Gives a file of one account its library path; a name already taken by another account is marked. */
    private static String claim(Map<String, String> route, String path, String id) {
        if (path.isEmpty()) return path;
        String owner = route.get(path);
        String key = owner == null || owner.equals(id) ? path : "@" + id + "/" + path;
        route.put(key, id);
        return key;
    }

    // ------------------------------------------------------------------ library sync

    static boolean shouldAutoSync() {
        if (BatterySaver.pauseCloud()) return false;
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
        DriveSources.reset();                             // see files uploaded since the last sync
        ArrayList<Cfg> accounts = activeAccounts(ctx);
        ArrayList<JSONArray> libs = new ArrayList<>();
        ArrayList<String> failed = new ArrayList<>();
        String problem = null;
        int n = 0;
        for (Cfg g : accounts) {
            JSONArray a = null;
            try {
                a = library(ctx, g);
                n += a.length();
            } catch (Exception e) {
                failed.add(g.id);
                problem = g.label() + ": " + msg(e);
            }
            libs.add(a);
        }
        if (failed.size() == accounts.size()) {
            throw new Exception(problem == null ? "No cloud account is set up" : problem);
        }
        if (problem != null) toast(ctx, "Could not update " + problem);

        // an account that cannot be reached right now keeps the songs it had
        HashMap<String, String> route = new HashMap<>();
        for (Map.Entry<String, String> e : routes(ctx).entrySet()) {
            if (failed.contains(e.getValue())) route.put(e.getKey(), e.getValue());
        }
        HashMap<String, Long> sizes = new HashMap<>();
        sc.total = n;

        LinkedHashMap<String, String[]> art = new LinkedHashMap<>();   // album key -> {thumb, cover}
        db.execSQL("UPDATE songs SET seen=0 WHERE doc LIKE 'cloud:%'");
        HashSet<String> parked = new HashSet<>(sp(ctx).getStringSet(P_PARKED_FAVS, new HashSet<String>()));
        db.beginTransaction();
        try {
            for (String k : route.keySet()) {
                db.execSQL("UPDATE songs SET seen=1 WHERE doc=?", new Object[]{DOC + k});
            }
            SQLiteStatement upd = db.compileStatement("UPDATE songs SET seen=1,folder=?,cover=?,lrc_doc=?,size=?,"
                    + "mtime=?,ext=?,meta=1,title=?,artist=?,pa=?,aartist=?,album=?,akey=?,year=?,track=?,dur=?,"
                    + "bitrate=? WHERE doc=?");
            SQLiteStatement ins = db.compileStatement("INSERT INTO songs(doc,folder,cover,lrc_doc,size,mtime,ext,"
                    + "meta,seen,title,artist,pa,aartist,album,akey,year,track,dur,bitrate)"
                    + " VALUES(?,?,?,?,?,?,?,1,1,?,?,?,?,?,?,?,?,?,?)");
            try {
                int count = 0;
                for (int x = 0; x < accounts.size(); x++) {
                JSONArray arr = libs.get(x);
                String id = accounts.get(x).id;
                for (int i = 0; arr != null && i < arr.length() && !sc.cancel; i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String path = str(o, "path");
                    if (path.isEmpty()) continue;
                    // the same file uploaded to two accounts is listed once
                    Long other = sizes.get(path);
                    if (other != null && other == o.optLong("size", 0) && !id.equals(route.get(path))) continue;
                    if (other == null) sizes.put(path, o.optLong("size", 0));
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

                    String thumb = claim(route, str(o, "thumb"), id);
                    String cover = claim(route, str(o, "cover"), id);
                    String lyrics = claim(route, str(o, "lyrics"), id);
                    String[] have = art.get(akey);
                    if (have == null || (have[0].isEmpty() && have[1].isEmpty())) {
                        art.put(akey, new String[]{thumb, cover});
                    }

                    String doc = DOC + claim(route, path, id);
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
                    sc.found = ++count;
                }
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
        // remember favourites that are about to leave the list (account switched off), restore returning ones
        Cursor fav = db.rawQuery("SELECT doc FROM songs WHERE seen=0 AND fav=1 AND doc LIKE 'cloud:%'", null);
        try {
            while (fav.moveToNext()) parked.add(fav.getString(0));
        } finally {
            fav.close();
        }
        db.execSQL("DELETE FROM songs WHERE seen=0 AND doc LIKE 'cloud:%'");
        for (Iterator<String> it = parked.iterator(); it.hasNext(); ) {
            String doc = it.next();
            if (!route.containsKey(doc.substring(DOC.length()))) continue;
            db.execSQL("UPDATE songs SET fav=1 WHERE doc=?", new Object[]{doc});
            it.remove();
        }
        sp(ctx).edit().putStringSet(P_PARKED_FAVS, parked).apply();
        saveRoutes(ctx, route);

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
