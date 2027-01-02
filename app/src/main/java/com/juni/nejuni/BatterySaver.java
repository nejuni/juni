package com.juni.nejuni;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Battery Saver state & sub-toggles stored in SharedPreferences("p").
 * When master is ON, Pure AMOLED (#000000) is forced temporarily without
 * overwriting the user's saved amoledBg preference.
 */
final class BatterySaver {
    private static final String PREF = "p";
    private static final String K_ON = "bs_on";
    private static final String K_LYRICS = "bs_lyrics";
    private static final String K_ART = "bs_art";
    private static final String K_BLUR_AWAKE = "bs_blur_awake";
    private static final String K_DSP = "bs_dsp";
    private static final String K_CLOUD_SYNC = "bs_cloud_sync";

    private static volatile boolean loaded;
    static volatile boolean enabled;
    static volatile boolean disableLyrics = true;
    static volatile boolean blackArtwork = true;
    static volatile boolean disableBlurAwake = true;
    static volatile boolean disableDsp = true;
    static volatile boolean pauseCloudSync = true;

    private BatterySaver() {
    }

    static synchronized void load(Context c) {
        if (c == null) return;
        SharedPreferences p = c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        enabled = p.getBoolean(K_ON, false);
        disableLyrics = p.getBoolean(K_LYRICS, true);
        blackArtwork = p.getBoolean(K_ART, true);
        disableBlurAwake = p.getBoolean(K_BLUR_AWAKE, true);
        disableDsp = p.getBoolean(K_DSP, true);
        pauseCloudSync = p.getBoolean(K_CLOUD_SYNC, true);
        loaded = true;
    }

    private static void ensureLoaded(Context c) {
        if (!loaded && c != null) load(c);
    }

    static synchronized void setEnabled(Context c, boolean on) {
        ensureLoaded(c);
        enabled = on;
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putBoolean(K_ON, on).apply();
    }

    static synchronized void setDisableLyrics(Context c, boolean on) {
        ensureLoaded(c);
        disableLyrics = on;
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putBoolean(K_LYRICS, on).apply();
    }

    static synchronized void setBlackArtwork(Context c, boolean on) {
        ensureLoaded(c);
        blackArtwork = on;
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putBoolean(K_ART, on).apply();
    }

    static synchronized void setDisableBlurAwake(Context c, boolean on) {
        ensureLoaded(c);
        disableBlurAwake = on;
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putBoolean(K_BLUR_AWAKE, on).apply();
    }

    static synchronized void setDisableDsp(Context c, boolean on) {
        ensureLoaded(c);
        disableDsp = on;
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putBoolean(K_DSP, on).apply();
    }

    static synchronized void setPauseCloudSync(Context c, boolean on) {
        ensureLoaded(c);
        pauseCloudSync = on;
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putBoolean(K_CLOUD_SYNC, on).apply();
    }

    static boolean active() {
        return enabled;
    }

    static boolean forceAmoled() {
        return enabled;
    }

    static boolean noLyrics() {
        return enabled && disableLyrics;
    }

    static boolean blackArt() {
        return enabled && blackArtwork;
    }

    static boolean noBlurAwake() {
        return enabled && disableBlurAwake;
    }

    static boolean noDsp() {
        return enabled && disableDsp;
    }

    static boolean pauseCloud() {
        return enabled && pauseCloudSync;
    }
}
