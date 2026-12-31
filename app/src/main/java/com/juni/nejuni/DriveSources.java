package com.juni.nejuni;

import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dropbox ("db"), Google Drive ("gd") and pCloud ("pc"). They have no buckets: a library path is
 * turned into a playable link through each service's API. Network calls never run on the UI thread.
 * Cfg: user = app key / client id, key = secret, token = refresh token (pCloud: access token),
 * base = pCloud API host, prefix = folder.
 */
final class DriveSources {
    private DriveSources() {
    }

    private static final String DRIVE = "https://www.googleapis.com/drive/v3/files";
    private static final Map<String, Cached> access = new ConcurrentHashMap<>();
    private static final Map<String, Cached> links = new ConcurrentHashMap<>();
    private static final Map<String, String> bearer = new ConcurrentHashMap<>();   // Drive link -> access token
    private static final HashMap<String, HashMap<String, String>> folders = new HashMap<>();
    private static final Object AUTH = new Object();

    private static final class Cached {
        final String value;
        final long until;

        Cached(String value, long ms) {
            this.value = value;
            this.until = System.currentTimeMillis() + ms;
        }

        boolean fresh() {
            return System.currentTimeMillis() < until;
        }
    }

    static boolean handles(String prov) {
        return "db".equals(prov) || "gd".equals(prov) || "pc".equals(prov);
    }

    static void reset() {
        access.clear();
        links.clear();
        synchronized (folders) {
            folders.clear();
        }
    }

    static void invalidate(CloudSource.Cfg g) {
        if (g == null) return;
        String akPrefix = g.prov + "\n" + g.user + "\n" + g.token;
        access.remove(akPrefix);
        String linkPrefix = g.id + "\n" + g.prov + "\n" + g.sessionKey() + "\n" + g.token + "\n";
        for (String k : new java.util.ArrayList<>(links.keySet())) {
            if (k.startsWith(linkPrefix)) links.remove(k);
        }
        synchronized (folders) {
            String fPrefix = g.user + "\n" + g.token + "\n";
            for (String k : new java.util.ArrayList<>(folders.keySet())) {
                if (k.startsWith(fPrefix)) folders.remove(k);
            }
        }
    }

    /** Headers the player must send with this link, or null. Only Google Drive needs them. */
    static Map<String, String> headers(String url) {
        String t = url == null ? null : bearer.get(url);
        if (t == null) return null;
        HashMap<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + t);
        return h;
    }

    /** Accepts a bare token or the whole token JSON that "rclone config show" prints. */
    static String tokenFrom(String pasted, String field) {
        String s = pasted.trim();
        int brace = s.indexOf('{');
        if (brace < 0) return s;
        try {
            return new JSONObject(s.substring(brace)).optString(field, "");
        } catch (Exception e) {
            return "";
        }
    }

    static String urlFor(CloudSource.Cfg g, String path) throws Exception {
        String full = g.prefix + path;
        String key = g.id + "\n" + g.prov + "\n" + g.sessionKey() + "\n" + g.token + "\n" + full;
        Cached c = links.get(key);
        if (c != null && c.fresh()) return c.value;
        if (Looper.myLooper() == Looper.getMainLooper()) throw new Exception("Cloud link is not ready yet");
        if ("db".equals(g.prov)) {
            JSONObject r = new JSONObject(call("POST", "https://api.dropboxapi.com/2/files/get_temporary_link",
                    accessToken(g), "application/json", ascii(new JSONObject().put("path", "/" + full).toString())));
            return remember(key, r.getString("link"), 3 * 3600_000L);        // Dropbox links last 4 hours
        }
        if ("pc".equals(g.prov)) {
            JSONObject r = new JSONObject(call("GET", "https://" + g.base + "/getfilelink?path="
                    + enc("/" + full), g.token, null, null));
            int result = r.optInt("result", -1);
            if (result != 0) {
                String why = r.optString("error", "pCloud error " + result);
                throw new Exception(result == 2009 || result == 2010 || result == 2005 ? "HTTP 404: " + why : why);
            }
            String link = "https://" + r.getJSONArray("hosts").getString(0) + r.getString("path");
            return remember(key, link, 30 * 60_000L);
        }
        String token = accessToken(g);
        String url = DRIVE + "/" + driveId(g, token, full) + "?alt=media";
        bearer.put(url, token);
        return remember(key, url, 30 * 60_000L);
    }

    private static String remember(String key, String url, long ms) {
        links.put(key, new Cached(url, ms));
        return url;
    }

    private static String accessToken(CloudSource.Cfg g) throws Exception {
        String key = g.prov + "\n" + g.user + "\n" + g.token;
        synchronized (AUTH) {
            Cached c = access.get(key);
            if (c != null && c.fresh()) return c.value;
            String form = "grant_type=refresh_token&refresh_token=" + enc(g.token) + "&client_id=" + enc(g.user)
                    + (g.key.isEmpty() ? "" : "&client_secret=" + enc(g.key));
            String url = "db".equals(g.prov) ? "https://api.dropboxapi.com/oauth2/token"
                    : "https://oauth2.googleapis.com/token";
            JSONObject r = new JSONObject(call("POST", url, null, "application/x-www-form-urlencoded", form));
            String token = r.getString("access_token");
            // renew well before the real expiry so a link never carries a token that is about to die
            access.put(key, new Cached(token, Math.max(60, r.optLong("expires_in", 3600) - 2100) * 1000));
            return token;
        }
    }

    /** Walks the path folder by folder; each folder is listed once and remembered. */
    private static String driveId(CloudSource.Cfg g, String token, String path) throws Exception {
        String id = "root";
        for (String name : path.split("/")) {
            if (name.isEmpty()) continue;
            synchronized (folders) {
                String folder = g.user + "\n" + g.token + "\n" + id;
                HashMap<String, String> children = folders.get(folder);
                if (children == null) {
                    children = list(token, id);
                    folders.put(folder, children);
                }
                id = children.get(name);
            }
            if (id == null) throw new Exception("HTTP 404: not found in Google Drive: " + path);
        }
        return id;
    }

    private static HashMap<String, String> list(String token, String parent) throws Exception {
        HashMap<String, String> out = new HashMap<>();
        String page = "";
        do {
            String url = DRIVE + "?pageSize=1000&fields=" + enc("nextPageToken,files(id,name)")
                    + "&q=" + enc("'" + parent + "' in parents and trashed=false")
                    + (page.isEmpty() ? "" : "&pageToken=" + enc(page));
            JSONObject r = new JSONObject(call("GET", url, token, null, null));
            JSONArray files = r.getJSONArray("files");
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String name = f.getString("name");
                if (!out.containsKey(name)) out.put(name, f.getString("id"));
            }
            page = r.optString("nextPageToken", "");
        } while (!page.isEmpty());
        return out;
    }

    /** Dropbox wants the JSON argument in plain ASCII or UTF-8; escaping keeps every name safe. */
    private static String ascii(String json) {
        StringBuilder s = new StringBuilder();
        for (char ch : json.toCharArray()) {
            if (ch < 128) s.append(ch);
            else s.append(String.format(java.util.Locale.US, "\\u%04x", (int) ch));
        }
        return s.toString();
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    private static String call(String method, String url, String token, String type, String body) throws Exception {
        for (int attempt = 0; ; attempt++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestMethod(method);
                c.setRequestProperty("User-Agent", "juni");
                if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
                if (body != null) {
                    byte[] b = body.getBytes(StandardCharsets.UTF_8);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", type);
                    c.setFixedLengthStreamingMode(b.length);
                    try (OutputStream o = c.getOutputStream()) {
                        o.write(b);
                    }
                }
                int code = c.getResponseCode();
                if (code == 429 && attempt < 4) {                    // asked to slow down
                    Thread.sleep(1500L * (attempt + 1));
                    continue;
                }
                String text = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
                if (code >= 400) {
                    if (text.contains("not_found")) code = 404;      // Dropbox reports this as 409
                    throw new Exception("HTTP " + code + ": " + (text.length() > 160 ? text.substring(0, 160) : text));
                }
                return text;
            } finally {
                c.disconnect();
            }
        }
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 8 * 1024 * 1024) throw new Exception("Reply is too large");
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
