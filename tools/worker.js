// Cloudflare Worker for the juni app: serves an R2 bucket behind a secret token.
// Setup (dashboard): Workers & Pages > Create > paste this file.
//   Settings > Bindings > R2 bucket: variable name BUCKET -> your bucket
//   Settings > Variables and Secrets > add secret TOKEN (any long random string)
//   Settings > Domains & Routes > add your subdomain, e.g. music.yourdomain.com
// In the app choose Cloudflare, address https://music.yourdomain.com, access token = TOKEN.
// The token is accepted as ?token=... (what the app sends) or an X-Token header.

export default {
  async fetch(req, env) {
    if (req.method !== "GET" && req.method !== "HEAD") {
      return new Response("Method not allowed", { status: 405 });
    }
    const url = new URL(req.url);
    const given = url.searchParams.get("token") || req.headers.get("X-Token") || "";
    if (!env.TOKEN || given !== env.TOKEN) {
      return new Response("Forbidden", { status: 403 });
    }
    const key = decodeURIComponent(url.pathname.slice(1));
    if (!key) return new Response("Not found", { status: 404 });

    if (req.method === "HEAD") {
      const head = await env.BUCKET.head(key);
      if (!head) return new Response(null, { status: 404 });
      const h = new Headers();
      head.writeHttpMetadata(h);
      h.set("etag", head.httpEtag);
      h.set("Accept-Ranges", "bytes");
      h.set("Content-Length", String(head.size));
      return new Response(null, { headers: h });
    }

    const obj = await env.BUCKET.get(key, { range: req.headers });
    if (!obj) return new Response("Not found", { status: 404 });

    const h = new Headers();
    obj.writeHttpMetadata(h);
    h.set("etag", obj.httpEtag);
    h.set("Accept-Ranges", "bytes");
    h.set("Cache-Control", key === "library.json" ? "no-cache" : "private, max-age=86400");
    if (obj.range && req.headers.has("range")) {
      const off = obj.range.offset ?? 0;
      const len = obj.range.length ?? obj.size - off;
      h.set("Content-Range", `bytes ${off}-${off + len - 1}/${obj.size}`);
      h.set("Content-Length", String(len));
      return new Response(obj.body, { status: 206, headers: h });
    }
    h.set("Content-Length", String(obj.size));
    return new Response(obj.body, { headers: h });
  },
};
