package com.juni.nejuni;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny album-art cache: 256px JPEGs on disk, ~8 MB LRU in memory, decoded lazily off the UI thread. */
final class ArtCache {
    private static File dir;
    private static LruCache<String, Bitmap> cache;
    private static final ExecutorService EX = Executors.newSingleThreadExecutor();
    /** Separate thread for cloud covers so a slow download never blocks the list thumbnails. */
    private static final ExecutorService EXNET = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static String heroUri;
    private static Bitmap heroBitmap;
    private static Bitmap blackBm;

    static synchronized Bitmap blackBitmap() {
        if (blackBm == null || blackBm.isRecycled()) {
            blackBm = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            blackBm.eraseColor(android.graphics.Color.BLACK);
        }
        return blackBm;
    }

    static synchronized void init(Context c) {
        if (dir != null) return;
        dir = new File(c.getApplicationContext().getFilesDir(), "art");
        dir.mkdirs();
        cache = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
            @Override
            protected int sizeOf(String k, Bitmap b) {
                return b.getByteCount();
            }
        };
    }

    static File dir() {
        return dir;
    }

    static File file(String key) {
        return new File(dir, key + ".jpg");
    }

    static void clearDisk() {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        cache.evictAll();
        heroUri = null;
        heroBitmap = null;
    }

    static Bitmap cached(String key) {
        return key == null || key.isEmpty() || cache == null ? null : cache.get(key);
    }

    static void load(final ImageView iv, final String key) {
        if (BatterySaver.blackArt()) {
            iv.setTag("bs_black");
            iv.setImageBitmap(blackBitmap());
            return;
        }
        Object prevTag = iv.getTag();
        iv.setTag(key);
        if (key == null || key.isEmpty()) {
            iv.setImageDrawable(null);
            return;
        }
        Bitmap hit = cache.get(key);
        if (hit != null) {
            iv.setImageBitmap(hit);
            return;
        }
        if (!key.equals(prevTag)) {
            iv.setImageDrawable(null);
        }
        EX.execute(new Runnable() {
            @Override
            public void run() {
                if (!key.equals(iv.getTag())) return; // row was recycled, skip
                File f = file(key);
                if (!f.exists()) return;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                final Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
                if (bm == null) return;
                cache.put(key, bm);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(iv.getTag())) iv.setImageBitmap(bm);
                    }
                });
            }
        });
    }

    interface BitmapCb {
        void onReady(Bitmap b);
    }

    static Bitmap cachedHero(String uriString) {
        return uriString != null && uriString.equals(heroUri) && heroBitmap != null && !heroBitmap.isRecycled()
                ? heroBitmap : null;
    }

    /** Decodes cover bytes down to the smallest size that is still >= 768px on its short side. */
    private static Bitmap decodeSampled(byte[] raw) {
        if (raw == null || raw.length == 0) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
            int s = 1;
            while (o.outWidth / (s * 2) >= 768 && o.outHeight / (s * 2) >= 768) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Decodes sharp cover art (>=512px) synchronously from embedded tags, falling back to the disk thumbnail. */
    private static Bitmap decodeHeroSync(Context ctx, String uriString, String fallbackKey) {
        Bitmap cached = cachedHero(uriString);
        if (cached != null) return cached;
        Bitmap decoded = null;
        if (CloudSource.isCloudUri(uriString)) {
            decoded = decodeSampled(CloudSource.heroBytes(ctx, uriString));
        } else if (uriString != null && !uriString.isEmpty()) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(ctx.getApplicationContext(), Uri.parse(uriString));
                decoded = decodeSampled(mmr.getEmbeddedPicture());
            } catch (Throwable ignored) {
            } finally {
                try {
                    mmr.release();
                } catch (Throwable ignored) {
                }
            }
        }
        if (decoded == null && fallbackKey != null && !fallbackKey.isEmpty()) {
            File f = file(fallbackKey);
            if (f.exists()) decoded = BitmapFactory.decodeFile(f.getPath());
        }
        return decoded;
    }

    /** Asynchronous high-res cover loader for Notification, Lock Screen, and Widgets. */
    static void loadHeroBitmap(final Context ctx, final String uriString, final String fallbackKey, final BitmapCb cb) {
        if (cb == null) return;
        if (BatterySaver.blackArt()) {
            cb.onReady(blackBitmap());
            return;
        }
        Bitmap hit = cachedHero(uriString);
        if (hit != null) {
            cb.onReady(hit);
            return;
        }
        (CloudSource.isCloudUri(uriString) ? EXNET : EX).execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap result = decodeHeroSync(ctx, uriString, fallbackKey);
                if (result != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (uriString != null) {
                                heroUri = uriString;
                                heroBitmap = result;
                            }
                            cb.onReady(result);
                        }
                    });
                }
            }
        });
    }

    /** Loads a sharper cover (up to ~768-1535px) only for the single active Now-Playing track, keeping RAM bounded. */
    static void loadHero(final Context ctx, final ImageView iv, final String uriString, final String fallbackKey) {
        if (BatterySaver.blackArt()) {
            iv.setTag("bs_black");
            iv.setImageBitmap(blackBitmap());
            return;
        }
        final String tag = uriString != null ? uriString : (fallbackKey != null ? fallbackKey : "");
        iv.setTag(tag);
        if (tag.isEmpty()) {
            iv.setImageDrawable(null);
            return;
        }
        if (uriString != null && uriString.equals(heroUri) && heroBitmap != null && !heroBitmap.isRecycled()) {
            iv.setImageBitmap(heroBitmap);
            return;
        }
        Bitmap fallback = cached(fallbackKey);
        if (fallback != null) {
            iv.setImageBitmap(fallback);
        } else {
            iv.setImageDrawable(null);
        }
        if (uriString == null || uriString.isEmpty()) return;
        (CloudSource.isCloudUri(uriString) ? EXNET : EX).execute(new Runnable() {
            @Override
            public void run() {
                if (!tag.equals(iv.getTag())) return;
                final Bitmap result = decodeHeroSync(ctx, uriString, fallbackKey);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (result != null) {
                            heroUri = uriString;
                            heroBitmap = result;
                            if (tag.equals(iv.getTag())) iv.setImageBitmap(result);
                        }
                    }
                });
            }
        });
    }
}
