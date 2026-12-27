package com.juni.nejuni;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Player drawn over the keyguard (never in place of it): cover, clock, lyrics,
 * scrubber and controls. Swipe up to unlock; the system still asks for PIN/pattern/fingerprint.
 */
public final class LockScreenActivity extends Activity {
    private static boolean lyricsOpen;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private float d;
    private ImageView backdrop, cover;
    private TextView date, time, title, artist, elapsed, total;
    private SeekCapsule seek;
    private IconView play, lyricsBtn, star;
    private FrameLayout frame;
    private LyricsView lyrics;
    private FrameLayout stage;
    private LinearLayout root;
    private String shownUri;
    private boolean large, receiverOn;

    private final BroadcastReceiver unlocked = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            close();
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            h.postDelayed(this, 250L);
        }
    };

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        if (!locked() || Player.cur() == null) {
            close();
            return;
        }
        SharedPreferences p = LockScreen.prefs(this);
        large = p.getBoolean(LockScreen.LARGE, true);
        if (p.getBoolean(LockScreen.AWAKE, false)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        d = getResources().getDisplayMetrics().density;
        // the app may not be running: load the chosen theme before drawing
        MainActivity.amoledBg = p.getBoolean("amoledBg", false);
        MainActivity.customAccent = p.getInt("customAccent", 0);
        MainActivity.applyTheme(p.getInt("theme", 0));
        build(p);

        IntentFilter f = new IntentFilter(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unlocked, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unlocked, f);
        receiverOn = true;

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::dismiss);
        }
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private GradientDrawable pill(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(28));
        return g;
    }

    private TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setShadowLayer(dp(6), 0, dp(1), 0x99000000);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static LinearLayout.LayoutParams row(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private IconView button(String label, int type, Runnable action) {
        IconView b = new IconView(this, label, type);
        b.setColor(Color.WHITE);
        b.setOnClickListener(v -> {
            action.run();
            refresh();
        });
        return b;
    }

    private void build(SharedPreferences p) {
        frame = new FrameLayout(this) {
            private float downX, downY;
            private boolean swiping, eligible;
            private VelocityTracker vel;
            private final int slop = ViewConfiguration.get(LockScreenActivity.this).getScaledTouchSlop();

            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downX = e.getRawX();
                    downY = e.getRawY();
                    swiping = false;
                    // lyrics keep their own vertical scrolling
                    eligible = !(lyrics.getVisibility() == View.VISIBLE && inside(stage, e));
                    if (vel != null) vel.recycle();
                    vel = VelocityTracker.obtain();
                }
                if (vel != null) {
                    MotionEvent raw = MotionEvent.obtain(e);
                    raw.setLocation(e.getRawX(), e.getRawY());
                    vel.addMovement(raw);
                    raw.recycle();
                }
                float up = downY - e.getRawY();
                if (!swiping && eligible && action == MotionEvent.ACTION_MOVE && up > slop * 2
                        && up > Math.abs(e.getRawX() - downX) * 1.5f) {
                    swiping = true;
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
                if (swiping) {
                    root.setTranslationY(-Math.max(0, up));
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        swiping = false;
                        vel.computeCurrentVelocity(1000);
                        boolean flung = -vel.getYVelocity() > 900 * d;
                        if (action == MotionEvent.ACTION_UP && (flung || up > getHeight() * 0.22f)) {
                            unlock(null);
                        } else {
                            settle();
                        }
                    }
                    return true;
                }
                super.dispatchTouchEvent(e);
                return true;
            }
        };
        frame.setBackgroundColor(Color.BLACK);

        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setColorFilter(0x88000000, android.graphics.PorterDuff.Mode.SRC_ATOP);
        frame.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(16), dp(24), dp(24));
        root.setFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(dp(24), in.getSystemWindowInsetTop() + dp(16), dp(24),
                    in.getSystemWindowInsetBottom() + dp(24));
            return in;
        });
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));

        date = text(large ? 18 : 16, 0xE6FFFFFF, true);
        root.addView(date, row(-1, -2));
        time = text(92, 0xD9FFFFFF, false);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setIncludeFontPadding(false);
        time.setVisibility(large ? View.VISIBLE : View.GONE);
        root.addView(time, row(-1, -2));

        stage = new FrameLayout(this);
        cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cover.setAdjustViewBounds(true);
        stage.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        lyrics = new LyricsView(this);
        lyrics.setBlurEnabled(p.getBoolean("lyricsBlur", true));
        lyrics.setTint(MainActivity.LYTINT);
        lyrics.setSeekListener(ms -> {
            Player.seekTo((int) ms);
            if (Player.paused) Player.resume();
        });
        stage.addView(lyrics, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1);
        sp.topMargin = sp.bottomMargin = dp(14);
        root.addView(stage, sp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(14));
        card.setBackground(pill(0x33FFFFFF));
        title = text(19, Color.WHITE, true);
        artist = text(14, 0xB3FFFFFF, false);
        card.addView(title, row(-1, -2));
        card.addView(artist, row(-1, -2));
        seek = new SeekCapsule(this, Color.WHITE, 0x40FFFFFF);
        seek.setListener(new SeekCapsule.Listener() {
            @Override
            public void onChanged(float fraction, boolean fromUser) {
            }

            @Override
            public void onStartTracking() {
            }

            @Override
            public void onStopTracking(float fraction) {
                int dur = PlayerService.duration();
                if (dur > 0) Player.seekTo((int) (fraction * dur));
            }
        });
        card.addView(seek, row(-1, dp(36)));
        LinearLayout times = new LinearLayout(this);
        elapsed = text(12, 0xB3FFFFFF, false);
        total = text(12, 0xB3FFFFFF, false);
        times.addView(elapsed, row(-2, -2));
        times.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        times.addView(total, row(-2, -2));
        card.addView(times, row(-1, -2));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        lyricsBtn = button("Lyrics", IconView.LYRICS, () -> showLyrics(!lyricsOpen));
        IconView prev = button("Previous", IconView.PREV, Player::prev);
        play = button("Play or pause", IconView.PAUSE, Player::toggle);
        IconView next = button("Next", IconView.NEXT, Player::next);
        star = button("Favourite", IconView.STAR, this::toggleStar);
        for (IconView b : new IconView[]{lyricsBtn, prev, play, next, star}) {
            controls.addView(b, new LinearLayout.LayoutParams(0, dp(58), 1));
        }
        card.addView(controls, row(-1, -2));
        root.addView(card, row(-1, -2));

        showLyrics(lyricsOpen);

        setContentView(frame);
    }

    private static boolean inside(View v, MotionEvent e) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return e.getRawY() >= at[1] && e.getRawY() <= at[1] + v.getHeight();
    }

    private void showLyrics(boolean open) {
        lyricsOpen = open;
        lyrics.setVisibility(open ? View.VISIBLE : View.GONE);
        cover.setVisibility(open ? View.GONE : View.VISIBLE);
        // lyrics sit on the app theme's background instead of the blurred cover
        backdrop.setVisibility(open ? View.GONE : View.VISIBLE);
        int bg = open ? MainActivity.BG : Color.BLACK;
        frame.setBackgroundColor(bg);
        getWindow().setNavigationBarColor(bg);
    }

    private void refresh() {
        Player.Track t = Player.cur();
        if (t == null || !LockScreen.prefs(this).getBoolean(LockScreen.ON, false)) {
            close();
            return;
        }
        Date now = new Date();
        String clock = DateFormat.getTimeFormat(this).format(now);
        String day = DateFormat.format(
                DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString();
        setIfChanged(date, large ? day : day + "  \u00B7  " + clock);
        // the big figures drop the AM/PM marker
        setIfChanged(time, DateFormat.format(DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm", now).toString());

        if (!t.uri.equals(shownUri)) {
            shownUri = t.uri;
            setIfChanged(title, t.title);
            setIfChanged(artist, t.artist);
            loadTrack(t);
            syncStar(t);
        }
        int pos = Math.max(0, Player.position());
        long dur = PlayerService.duration() > 0 ? PlayerService.duration() : t.dur;
        if (dur > 0 && !seek.isDragging()) seek.setValue(pos / (float) dur);
        setIfChanged(elapsed, stamp(pos));
        setIfChanged(total, stamp(dur));
        play.setType(Player.paused ? IconView.PLAY : IconView.PAUSE);
        if (lyricsOpen) lyrics.updatePlayback(pos, !Player.paused);
    }

    private void toggleStar() {
        Player.Track t = Player.cur();
        if (t == null || t.doc == null || t.doc.isEmpty()) return;
        Db.toggleFav(Db.get(getApplicationContext()), t.doc);
        syncStar(t);
        Player.changed();
    }

    private void syncStar(Player.Track t) {
        boolean fav = t.doc != null && Db.isFav(Db.get(getApplicationContext()), t.doc);
        star.setType(fav ? IconView.STAR_FILLED : IconView.STAR).setColor(fav ? MainActivity.ACC : Color.WHITE);
    }

    private static void setIfChanged(TextView v, String s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    private static String stamp(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private void loadTrack(final Player.Track t) {
        cover.setImageDrawable(null);
        backdrop.setImageDrawable(null);
        ArtCache.loadHeroBitmap(this, t.uri, t.akey, bitmap -> {
            if (isDestroyed() || !t.uri.equals(shownUri)) return;
            cover.setImageBitmap(bitmap);
            // tiny copy stretched full-screen: a cheap blur on every API level
            Bitmap soft = Bitmap.createScaledBitmap(bitmap, 24, 24, true);
            // grow in steps so the blur stays smooth instead of blocky
            for (int size = 48; size <= 192; size *= 2) soft = Bitmap.createScaledBitmap(soft, size, size, true);
            backdrop.setImageBitmap(soft);
        });
        lyrics.setLyrics(Lyrics.Result.EMPTY);
        io.execute(() -> {
            final Lyrics.Result r = Lyrics.load(getApplicationContext(), t.uri, t.lrcUri);
            h.post(() -> {
                if (!isDestroyed() && t.uri.equals(shownUri)) lyrics.setLyrics(r);
            });
        });
    }

    // ------------------------------------------------------------------ unlock / close

    private boolean locked() {
        KeyguardManager k = getSystemService(KeyguardManager.class);
        return k != null && k.isKeyguardLocked();
    }

    private void settle() {
        root.animate().translationY(0).setDuration(180).start();
    }

    private void unlock(final Runnable then) {
        KeyguardManager k = getSystemService(KeyguardManager.class);
        if (k == null || !k.isKeyguardLocked()) {
            if (then != null) then.run();
            close();
            return;
        }
        k.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                if (then != null) then.run();
                close();
            }

            @Override
            public void onDismissCancelled() {
                settle();
            }

            @Override
            public void onDismissError() {
                if (then != null) then.run();
                dismiss();
            }
        });
    }

    /** Hand over to the system lock screen for the rest of this lock. */
    private void dismiss() {
        LockScreen.dismissed = true;
        close();
    }

    @SuppressWarnings("deprecation")
    private void close() {
        if (isFinishing()) return;
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        dismiss();
    }

    @Override
    protected void onStart() {
        super.onStart();
        LockScreen.visible = true;
        if (root != null) {
            root.setTranslationY(0);
            shownUri = null; // pick up a star changed elsewhere
            h.removeCallbacks(tick);
            tick.run();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!locked()) close();
    }

    @Override
    protected void onStop() {
        LockScreen.visible = false;
        h.removeCallbacks(tick);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        io.shutdown();
        if (receiverOn) unregisterReceiver(unlocked);
        super.onDestroy();
    }
}
