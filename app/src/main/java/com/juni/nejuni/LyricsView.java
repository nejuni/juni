package com.juni.nejuni;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.List;

/**
 * High-framerate synced & unsynced lyrics view matching juni-font PlayerLyrics:
 * - Per-visual-line & per-syllable horizontal sweep with a 30dp feathered wavefront (zero multi-line clip bugs).
 * - Word lift/rise on active syllables + letter-by-letter swell & warm bloom halo on held words.
 * - Trailing parenthetical backing vocals stacked underneath on their own clock.
 * - Distance-based opacity & soft blur falloff that clears while browsing manually.
 * - Swelling 3-dot instrumental break indicator + staggered scroll settle + tap-to-seek.
 */
final class LyricsView extends View {
    interface SeekListener {
        void onSeekToLine(long timeMs);
    }

    interface ControlsListener {
        boolean areControlsOpen();

        void onRevealControls();

        void onHideControls();

        void onUserActivity();
    }

    private static final long BROWSE_HOLD_MS = 2800L;
    private static final float TAP_SLOP_FACTOR = 2.5f;
    private static final float CONTROLS_SCROLL_SLOP_DP = 20f;
    private static final float GAP_ROW_HEIGHT_DP = 40f;
    private static final float GAP_ROW_SPACING_DP = 16f;
    private static final float GAP_DOT_SIZE_DP = 13f;
    private static final float GAP_DOT_GAP_DP = 5f;
    private static final float GAP_DOT_REST = 0.25f;
    private static final float GAP_REST_SCALE = 0.76f;
    private static final float GAP_OPEN_MS = 400f;
    private static final float GAP_CLOSE_MS = 350f;
    private static final float UNSUNG_ALPHA = 0.45f;
    private static final float BROWSING_ALPHA = 0.80f;
    private static final float INACTIVE_SCALE = 0.98f;
    private static final float PRESSED_SCALE = 0.96f;
    private static final float GLOW_ALPHA = 0.62f;
    private static final float GLOW_RADIUS_DP = 6f;
    private static final float GLOW_ROOM_DP = 10f;
    private static final float WIPE_FEATHER_DP = 30f;
    private static final float WORD_RISE_DP = 2f;
    private static final float GROW_HEADROOM = 3f;
    private static final float BACKING_ALPHA = 0.72f;
    private static final float[] FALLOFF_ALPHA = {1.0f, 0.74f, 0.60f, 0.48f, 0.40f, 0.34f};
    private static final float[] FALLOFF_BLUR_DP = {0f, 0.9f, 1.0f, 1.6f, 2.2f, 2.2f};
    private static final android.view.animation.PathInterpolator LYRIC_EASING =
            new android.view.animation.PathInterpolator(0.41f, 0f, 0.12f, 0.99f);

    private final float d, sp;
    private final float glowRoomPx, wipeFeatherPx, wordRisePx, emPx;
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint glowPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint backPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint emptyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // lyric text colour (the "white" of the lyrics); changed from Settings > Lyrics background
    private int tr = 255, tg = 255, tb = 255;

    public void setTint(int rgb) {
        tr = Color.red(rgb);
        tg = Color.green(rgb);
        tb = Color.blue(rgb);
        dotPaint.setColor(Color.rgb(tr, tg, tb));
        invalidate();
    }
    private final Paint dstInPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PorterDuffXfermode dstInMode = new PorterDuffXfermode(PorterDuff.Mode.DST_IN);
    private final Lyrics.CharGrowth charGrowth = new Lyrics.CharGrowth();
    private final BlurMaskFilter[] falloffBlurs = new BlurMaskFilter[FALLOFF_BLUR_DP.length];
    private final BlurMaskFilter heldGlowBlur;
    private final RectF bandRect = new RectF();
    private final Matrix shaderMat = new Matrix();
    private LinearGradient featherLtr, featherRtl;

    private final OverScroller scroller;
    private final GestureDetector detector;
    private VelocityTracker velocity;

    private Lyrics.Result data = Lyrics.Result.EMPTY;
    private long basePosMs;
    private long baseUptimeMs;
    private boolean playing;
    private boolean blurEnabled = true;
    private SeekListener seekListener;
    private ControlsListener controlsListener;
    private final float tapSlopPx;
    private final float controlsScrollSlopPx;
    private final float gapFullH;
    private float controlsTravel;
    private float downX, downY;
    private boolean interceptingRevealTap;
    private boolean revealTapDragged;

    private final ArrayList<StaticLayout> layouts = new ArrayList<>();
    private final ArrayList<StaticLayout> bgLayouts = new ArrayList<>();
    private final ArrayList<Integer> ys = new ArrayList<>();
    private final ArrayList<Integer> heights = new ArrayList<>();
    private final ArrayList<Integer> leadHeights = new ArrayList<>();
    private int layoutTopPad;
    private int layoutBottomPad;
    private int layoutRowSpacing;
    private float[] animAlpha = new float[0];
    private float[] animScale = new float[0];
    private float[] animBlur = new float[0];
    private float[] animStagger = new float[0];
    private float[] animBgOpen = new float[0];
    private float[] gapLin = new float[0];
    private float[] gapSwell = new float[0];

    private int totalH;
    private int measuredW;
    private float scrollY;
    private float targetScrollY;
    private int lastActiveIdx = -2;
    private int pressedIdx = -1;
    private boolean autoFollow = true;
    private long browseUntilElapsed;
    private boolean dragging;
    private float lastTouchY;
    private long lastDrawUptimeMs;

    LyricsView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        sp = c.getResources().getDisplayMetrics().scaledDensity;
        tapSlopPx = android.view.ViewConfiguration.get(c).getScaledTouchSlop() * TAP_SLOP_FACTOR;
        controlsScrollSlopPx = CONTROLS_SCROLL_SLOP_DP * d;
        gapFullH = (GAP_ROW_HEIGHT_DP + GAP_ROW_SPACING_DP) * d;
        glowRoomPx = GLOW_ROOM_DP * d;
        wipeFeatherPx = WIPE_FEATHER_DP * d;
        wordRisePx = WORD_RISE_DP * d;
        emPx = 28f * sp;

        Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
        textPaint.setTypeface(bold);
        textPaint.setTextSize(emPx);
        textPaint.setColor(Color.WHITE);

        glowPaint.setTypeface(bold);
        glowPaint.setTextSize(emPx);
        glowPaint.setColor(Color.WHITE);

        backPaint.setTypeface(bold);
        backPaint.setTextSize(20f * sp);
        backPaint.setColor(Color.WHITE);

        emptyPaint.setTextSize(15f * sp);
        emptyPaint.setColor(MainActivity.DIM);
        emptyPaint.setTextAlign(Paint.Align.CENTER);
        dotPaint.setColor(Color.WHITE);
        dstInPaint.setXfermode(dstInMode);

        heldGlowBlur = new BlurMaskFilter(Math.max(1f, GLOW_RADIUS_DP * d), BlurMaskFilter.Blur.NORMAL);
        for (int i = 0; i < FALLOFF_BLUR_DP.length; i++) {
            float r = FALLOFF_BLUR_DP[i] * d;
            falloffBlurs[i] = r > 0.3f ? new BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL) : null;
        }
        featherLtr = new LinearGradient(0f, 0f, 1f, 0f, Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP);
        featherRtl = new LinearGradient(1f, 0f, 0f, 0f, Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP);

        scroller = new OverScroller(c);
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(Math.round(44 * d));

        detector = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                pressedIdx = -1;
                if (controlsListener != null && !controlsListener.areControlsOpen() && e.getY() >= getHeight() * 0.5f) {
                    controlsListener.onRevealControls();
                    return true;
                }
                if (!data.synced || data.lines.isEmpty() || seekListener == null) return false;
                float hitY = e.getY() + scrollY;
                for (int i = 0; i < data.lines.size(); i++) {
                    int top = ys.get(i);
                    int bot = top + heights.get(i);
                    if (heights.get(i) <= 0) continue;
                    if (hitY >= top - 8 * d && hitY <= bot + 8 * d) {
                        Lyrics.Line line = data.lines.get(i);
                        autoFollow = true;
                        browseUntilElapsed = 0L;
                        lastActiveIdx = -2;
                        seekListener.onSeekToLine(line.timeMs);
                        if (controlsListener != null) controlsListener.onUserActivity();
                        invalidate();
                        return true;
                    }
                }
                return false;
            }
        });
    }

    void setSeekListener(SeekListener l) {
        seekListener = l;
    }

    void setControlsListener(ControlsListener l) {
        controlsListener = l;
    }

    void setBlurEnabled(boolean enabled) {
        if (blurEnabled != enabled) {
            blurEnabled = enabled;
            invalidate();
        }
    }

    void setLyrics(Lyrics.Result res) {
        Lyrics.Result next = res == null ? Lyrics.Result.EMPTY : res;
        if (next == data) return;
        data = next;
        lastActiveIdx = -2;
        pressedIdx = -1;
        scrollY = 0f;
        targetScrollY = 0f;
        autoFollow = true;
        browseUntilElapsed = 0L;
        rebuildLayouts();
        invalidate();
    }

    void updatePlayback(long positionMs, boolean isPlaying) {
        long clamped = Math.max(0L, positionMs);
        long now = SystemClock.uptimeMillis();
        // Snap interpolated clock on seek/pause/track switch, or gently sync drift
        long extrapolated = playing ? (basePosMs + Math.max(0L, now - baseUptimeMs)) : basePosMs;
        if (!playing || !isPlaying || Math.abs(clamped - extrapolated) > 320L || clamped < basePosMs) {
            basePosMs = clamped;
            baseUptimeMs = now;
        } else {
            basePosMs = (basePosMs + (now - baseUptimeMs) + clamped) / 2L;
            baseUptimeMs = now;
        }
        this.playing = isPlaying;

        if (data.synced) {
            long live = currentClockMs();
            int idx = Lyrics.activeIndex(data, live);
            if (idx != lastActiveIdx) {
                int old = lastActiveIdx;
                lastActiveIdx = idx;
                if (autoFollow && idx >= 0 && idx < ys.size()) {
                    targetScrollY = focusYFor(idx);
                    applyScrollStagger(old, idx);
                }
                invalidate();
            } else if (isPlaying) {
                invalidate();
            }
        }
    }

    private long currentClockMs() {
        if (!playing) return basePosMs;
        long delta = Math.max(0L, SystemClock.uptimeMillis() - baseUptimeMs);
        return basePosMs + Math.min(delta, 4000L);
    }

    private void applyScrollStagger(int oldIdx, int newIdx) {
        if (oldIdx < 0 || oldIdx == newIdx || animStagger.length == 0) return;
        float dir = newIdx > oldIdx ? 1f : -1f;
        for (int i = 0; i < animStagger.length; i++) {
            int dist = Math.abs(i - newIdx);
            if (dist > 0 && dist <= 5) {
                animStagger[i] += dir * dist * 5.5f * d;
            }
        }
    }

    private float focusYFor(int idx) {
        int h = getHeight();
        if (h <= 0 || idx < 0 || idx >= ys.size()) return 0f;
        float desired = ys.get(idx) - h * 0.34f + heights.get(idx) * 0.5f;
        return clampScroll(desired);
    }

    private float clampScroll(float v) {
        int max = Math.max(0, totalH - getHeight());
        return Math.max(0f, Math.min(max, v));
    }

    private void rebuildLayouts() {
        layouts.clear();
        bgLayouts.clear();
        ys.clear();
        heights.clear();
        leadHeights.clear();
        totalH = 0;
        int n = data.lines.size();
        animAlpha = new float[n];
        animScale = new float[n];
        animBlur = new float[n];
        animStagger = new float[n];
        animBgOpen = new float[n];
        gapLin = new float[n];
        gapSwell = new float[n];

        int w = getWidth();
        if (w <= 0 || n == 0) return;
        measuredW = w;
        int padX = Math.round(24 * d);
        int innerInset = Math.round(glowRoomPx);
        int textW = Math.max(Math.round(80 * d), w - padX * 2 - innerInset * 2);
        layoutTopPad = Math.round(getHeight() > 0 ? Math.min(112 * d, getHeight() * 0.22f) : 48 * d);
        layoutRowSpacing = Math.round(14 * d);
        layoutBottomPad = Math.round(getHeight() > 0 ? Math.max(80 * d, getHeight() * 0.45f) : 120 * d);
        int activeNow = data.synced ? Lyrics.activeIndex(data, currentClockMs()) : -1;

        for (int i = 0; i < n; i++) {
            Lyrics.Line line = data.lines.get(i);
            int leadH;
            int totalRowH;
            StaticLayout sl = null;
            StaticLayout bgSl = null;
            if (line.isGap) {
                float open = (i == activeNow) ? 1f : 0f;
                gapLin[i] = open;
                gapSwell[i] = open;
                leadH = Math.round(gapFullH * open);
                totalRowH = leadH;
            } else {
                Layout.Alignment align = (line.rightAligned ^ line.rtl)
                        ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL;
                sl = StaticLayout.Builder.obtain(line.text, 0, line.text.length(), textPaint, textW)
                        .setAlignment(align)
                        .setLineSpacing(2f * d, 1.08f)
                        .build();
                leadH = sl.getHeight();
                totalRowH = leadH;
                if (line.background != null) {
                    Layout.Alignment bAlign = (line.background.rightAligned ^ line.background.rtl)
                            ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL;
                    bgSl = StaticLayout.Builder.obtain(line.background.text, 0, line.background.text.length(), backPaint, textW)
                            .setAlignment(bAlign)
                            .setLineSpacing(1f * d, 1.05f)
                            .build();
                    totalRowH += Math.round(3 * d) + bgSl.getHeight();
                }
            }
            layouts.add(sl);
            bgLayouts.add(bgSl);
            ys.add(0);
            leadHeights.add(leadH);
            heights.add(totalRowH);
            animAlpha[i] = FALLOFF_ALPHA[FALLOFF_ALPHA.length - 1];
            animScale[i] = INACTIVE_SCALE;
            animBlur[i] = 0f;
            animBgOpen[i] = 0f;
        }
        recomputePositions();
        if (data.synced) {
            if (activeNow >= 0) {
                lastActiveIdx = activeNow;
                targetScrollY = focusYFor(activeNow);
                scrollY = targetScrollY;
            }
        }
    }

    private void recomputePositions() {
        int n = data.lines.size();
        if (n == 0 || ys.size() != n) return;
        int y = layoutTopPad;
        for (int i = 0; i < n; i++) {
            ys.set(i, y);
            if (data.lines.get(i).isGap) {
                int gh = Math.round(gapFullH * gapSwell[i]);
                leadHeights.set(i, gh);
                heights.set(i, gh);
                y += gh; // collapses cleanly to 0px when inactive — zero blank hole
            } else {
                y += heights.get(i) + layoutRowSpacing;
            }
        }
        totalH = y + layoutBottomPad;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != measuredW || h != oldh) rebuildLayouts();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (data.lines.isEmpty()) {
            if (controlsListener != null && !controlsListener.areControlsOpen()
                    && ev.getActionMasked() == MotionEvent.ACTION_UP && ev.getY() >= getHeight() * 0.5f) {
                controlsListener.onRevealControls();
                return true;
            }
            return super.onTouchEvent(ev);
        }
        int action = ev.getActionMasked();
        boolean controlsClosed = controlsListener != null && !controlsListener.areControlsOpen();

        // BitChord revealLyricsControlsOnTap: when controls are away, a lower-half tap brings them back
        // instead of seeking a line; dragging past 2.5 * touchSlop turns into a normal scroll.
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ev.getX();
            downY = ev.getY();
            controlsTravel = 0f;
            interceptingRevealTap = controlsClosed && ev.getY() >= getHeight() * 0.5f;
            revealTapDragged = false;
            if (!scroller.isFinished()) scroller.abortAnimation();
            dragging = true;
            autoFollow = false;
            browseUntilElapsed = SystemClock.elapsedRealtime() + BROWSE_HOLD_MS;
            lastTouchY = ev.getY();
            pressedIdx = interceptingRevealTap ? -1 : hitRow(ev.getY() + scrollY);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            if (velocity == null) velocity = VelocityTracker.obtain();
            velocity.addMovement(ev);
            if (!interceptingRevealTap) detector.onTouchEvent(ev);
            invalidate();
            return true;
        }

        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(ev);

        if (action == MotionEvent.ACTION_MOVE) {
            float curX = ev.getX(), curY = ev.getY();
            float dist = (float) Math.hypot(curX - downX, curY - downY);
            if (interceptingRevealTap) {
                if (dist > tapSlopPx || ev.getPointerCount() > 1) {
                    revealTapDragged = true;
                } else {
                    lastTouchY = curY;
                    return true;
                }
            } else {
                detector.onTouchEvent(ev);
            }
            float availY = curY - lastTouchY; // >0 finger moving DOWN (scroll back), <0 finger moving UP (scroll forward)
            lastTouchY = curY;
            if (Math.abs(availY) > 3 * d) pressedIdx = -1;
            scrollY = clampScroll(scrollY - availY);
            targetScrollY = scrollY;
            browseUntilElapsed = SystemClock.elapsedRealtime() + BROWSE_HOLD_MS;

            // BitChord rememberPlayerControlsOnScroll (CONTROLS_SCROLL_SLOP = 20dp):
            // finger UP (availY < 0, reading forward) -> HIDE; finger DOWN (availY > 0, scrolling back) -> REVEAL
            if (controlsListener != null && availY != 0f) {
                if (controlsTravel != 0f && (controlsTravel > 0f) != (availY > 0f)) {
                    controlsTravel = 0f;
                }
                controlsTravel += availY;
                if (controlsTravel <= -controlsScrollSlopPx) {
                    controlsTravel = 0f;
                    controlsListener.onHideControls();
                } else if (controlsTravel >= controlsScrollSlopPx) {
                    controlsTravel = 0f;
                    controlsListener.onRevealControls();
                }
            }
            invalidate();
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            pressedIdx = -1;
            if (action == MotionEvent.ACTION_UP && interceptingRevealTap && !revealTapDragged) {
                interceptingRevealTap = false;
                if (velocity != null) {
                    velocity.recycle();
                    velocity = null;
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (controlsListener != null) controlsListener.onRevealControls();
                invalidate();
                return true;
            }
            if (!interceptingRevealTap) {
                detector.onTouchEvent(ev);
            }
            interceptingRevealTap = false;
            velocity.computeCurrentVelocity(1000);
            int vy = (int) -velocity.getYVelocity();
            velocity.recycle();
            velocity = null;
            int max = Math.max(0, totalH - getHeight());
            scroller.fling(0, Math.round(scrollY), 0, vy, 0, 0, 0, max);
            browseUntilElapsed = SystemClock.elapsedRealtime() + BROWSE_HOLD_MS;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            postInvalidateOnAnimation();
            return true;
        }
        return true;
    }

    private int hitRow(float hitY) {
        for (int i = 0; i < data.lines.size(); i++) {
            int h = heights.get(i);
            if (h <= 0) continue;
            int top = ys.get(i);
            int bot = top + h;
            if (hitY >= top - 6 * d && hitY <= bot + 6 * d) return i;
        }
        return -1;
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (data.lines.isEmpty()) {
            String msg = "No embedded or .lrc lyrics for this track";
            float y = h * 0.44f - (emptyPaint.descent() + emptyPaint.ascent()) / 2f;
            cv.drawText(msg, w / 2f, y, emptyPaint);
            return;
        }

        long nowUptime = SystemClock.uptimeMillis();
        float dt = lastDrawUptimeMs == 0 ? 0.016f : Math.min(0.05f, Math.max(0.004f, (nowUptime - lastDrawUptimeMs) / 1000f));
        lastDrawUptimeMs = nowUptime;
        float settleK = 1f - (float) Math.exp(-dt * 9.5f); // ~400ms settle matching LYRIC_EASING

        long pos = currentClockMs();
        boolean needsMoreFrames = false;

        if (!dragging) {
            if (!scroller.isFinished() && scroller.computeScrollOffset()) {
                scrollY = clampScroll(scroller.getCurrY());
                targetScrollY = scrollY;
                needsMoreFrames = true;
            } else if (data.synced) {
                if (!autoFollow && SystemClock.elapsedRealtime() >= browseUntilElapsed) {
                    autoFollow = true;
                    int idx = Lyrics.activeIndex(data, pos);
                    if (idx >= 0) targetScrollY = focusYFor(idx);
                }
                if (autoFollow) {
                    float diff = targetScrollY - scrollY;
                    if (Math.abs(diff) > 0.6f) {
                        scrollY += diff * Math.min(1f, settleK * 1.15f);
                        needsMoreFrames = true;
                    } else if (scrollY != targetScrollY) {
                        scrollY = targetScrollY;
                    }
                } else {
                    needsMoreFrames = true;
                }
            }
        }

        int padX = Math.round(24 * d);
        int activeIdx = data.synced ? Lyrics.activeIndex(data, pos) : -1;
        boolean browsing = !autoFollow;
        boolean blurSupported = blurEnabled && Build.VERSION.SDK_INT >= 28; // Hardware Canvas supports BlurMaskFilter on text from API 28+

        // Animate instrumental break heights FIRST so inactive gaps collapse cleanly to 0dp (no blank hole)
        boolean gapChanged = false;
        float dtMs = dt * 1000f;
        for (int i = 0; i < data.lines.size(); i++) {
            if (!data.lines.get(i).isGap) continue;
            float target = (data.synced && i == activeIdx) ? 1f : 0f;
            float cur = gapLin[i];
            if (cur != target) {
                float step = dtMs / (target > cur ? GAP_OPEN_MS : GAP_CLOSE_MS);
                float next = target > cur ? Math.min(target, cur + step) : Math.max(target, cur - step);
                gapLin[i] = next;
                gapSwell[i] = LYRIC_EASING.getInterpolation(next);
                gapChanged = true;
                needsMoreFrames = true;
            }
        }
        if (gapChanged) {
            recomputePositions();
            if (autoFollow && activeIdx >= 0 && activeIdx < ys.size()) {
                targetScrollY = focusYFor(activeIdx);
            }
            scrollY = clampScroll(scrollY);
        }

        cv.save();
        cv.translate(padX + glowRoomPx, -scrollY);

        for (int i = 0; i < data.lines.size(); i++) {
            int top = ys.get(i);
            int lh = heights.get(i);
            if (top + lh < scrollY - 48 * d) continue;
            if (top > scrollY + h + 48 * d) break;

            Lyrics.Line line = data.lines.get(i);

            // Compute target alpha, scale, blur, stagger matching PlayerLyrics.kt
            float targetAlpha;
            float targetBlurBucket = 0f;
            float targetScale;
            if (!data.synced) {
                targetAlpha = 0.88f;
                targetScale = 1.0f;
            } else if (browsing) {
                targetAlpha = (i == activeIdx) ? 1.0f : BROWSING_ALPHA;
                targetScale = (i == pressedIdx) ? PRESSED_SCALE : (i == activeIdx ? 1.0f : INACTIVE_SCALE);
            } else {
                int focusIdx = activeIdx < 0 ? 0 : activeIdx;
                int dist = Math.min(FALLOFF_ALPHA.length - 1, Math.abs(i - focusIdx));
                targetAlpha = FALLOFF_ALPHA[dist];
                targetBlurBucket = dist;
                targetScale = (i == pressedIdx) ? PRESSED_SCALE : (i == activeIdx ? 1.0f : INACTIVE_SCALE);
            }

            if (Math.abs(animAlpha[i] - targetAlpha) > 0.005f) {
                animAlpha[i] += (targetAlpha - animAlpha[i]) * settleK;
                needsMoreFrames = true;
            } else {
                animAlpha[i] = targetAlpha;
            }
            if (Math.abs(animScale[i] - targetScale) > 0.001f) {
                animScale[i] += (targetScale - animScale[i]) * settleK;
                needsMoreFrames = true;
            } else {
                animScale[i] = targetScale;
            }
            if (Math.abs(animStagger[i]) > 0.3f) {
                animStagger[i] *= (1f - settleK);
                needsMoreFrames = true;
            } else {
                animStagger[i] = 0f;
            }

            if (line.isGap) {
                float swell = gapSwell[i];
                if (swell > 0.01f && lh > 0) {
                    cv.save();
                    cv.clipRect(-glowRoomPx, top, w, top + lh);
                    drawGapDots(cv, line, pos, top + lh / 2f, w - (padX + glowRoomPx) * 2f, swell, animAlpha[i]);
                    cv.restore();
                    if (playing && i == activeIdx) needsMoreFrames = true;
                }
                continue;
            }

            StaticLayout sl = layouts.get(i);
            if (sl == null) continue;

            BlurMaskFilter blurFilter = null;
            if (blurSupported && targetBlurBucket >= 1f && !browsing && data.synced) {
                int bi = Math.min(falloffBlurs.length - 1, Math.round(targetBlurBucket));
                blurFilter = falloffBlurs[bi];
            }

            float rowAlpha = animAlpha[i];
            float scale = animScale[i];
            float pivotX = line.rightAligned ^ line.rtl ? sl.getWidth() : 0f;
            float rowMidY = top + leadHeights.get(i) * 0.5f;

            cv.save();
            cv.translate(0f, top + animStagger[i]);
            if (Math.abs(scale - 1f) > 0.001f) {
                cv.scale(scale, scale, pivotX, leadHeights.get(i) * 0.5f);
            }

            boolean animatingLine = data.synced && (i == activeIdx || (pos >= line.animatesFromMs() && pos <= line.animatesUntilMs()));
            if (animatingLine && !line.words.isEmpty()) {
                // Lead line with word timings: dim unsung base -> held word glow -> lit feathered sweep
                drawWordSyncedLine(cv, sl, line, pos, rowAlpha, true, textPaint);
                if (playing) needsMoreFrames = true;
            } else if (data.synced && i == activeIdx) {
                // Line-synced active row: solid bright white
                textPaint.setMaskFilter(null);
                textPaint.setColor(Color.argb(Math.round(rowAlpha * 255f), tr, tg, tb));
                sl.draw(cv);
            } else {
                // Inactive or plain line with distance falloff + optional blur
                textPaint.setMaskFilter(blurFilter);
                textPaint.setColor(Color.argb(Math.round(rowAlpha * 255f), tr, tg, tb));
                sl.draw(cv);
                textPaint.setMaskFilter(null);
            }

            // Backing answering vocal underneath if present
            StaticLayout bgSl = bgLayouts.get(i);
            if (line.background != null && bgSl != null) {
                boolean bgActive = data.synced && (i == activeIdx || (pos >= line.background.animatesFromMs() - 250L && pos <= line.background.animatesUntilMs() + 200L));
                float bgOpenTarget = (!data.synced || bgActive) ? 1f : 0.72f;
                if (Math.abs(animBgOpen[i] - bgOpenTarget) > 0.01f) {
                    animBgOpen[i] += (bgOpenTarget - animBgOpen[i]) * settleK;
                    needsMoreFrames = true;
                } else {
                    animBgOpen[i] = bgOpenTarget;
                }
                float bgAlpha = rowAlpha * BACKING_ALPHA * animBgOpen[i];
                cv.save();
                cv.translate(0f, leadHeights.get(i) + 3f * d - (1f - animBgOpen[i]) * 6f * d);
                if (!line.background.words.isEmpty() && data.synced && pos >= line.background.animatesFromMs() && pos <= line.background.animatesUntilMs()) {
                    drawWordSyncedLine(cv, bgSl, line.background, pos, bgAlpha, false, backPaint);
                    if (playing) needsMoreFrames = true;
                } else {
                    backPaint.setMaskFilter(blurFilter);
                    backPaint.setColor(Color.argb(Math.round(bgAlpha * 255f), tr, tg, tb));
                    bgSl.draw(cv);
                    backPaint.setMaskFilter(null);
                }
                cv.restore();
            }

            cv.restore();
        }
        cv.restore();

        if (needsMoreFrames) postInvalidateOnAnimation();
    }

    private void drawGapDots(Canvas cv, Lyrics.Line line, long posMs, float cy, float availW, float swell, float lineAlpha) {
        long until = line.endMs;
        long span = Math.max(1L, until - line.timeMs);
        float through = posMs <= line.timeMs ? 0f : (posMs >= until ? 1f : Math.max(0f, Math.min(1f, (posMs - line.timeMs) / (float) span)));
        float grow = GAP_REST_SCALE + (1f - GAP_REST_SCALE) * swell;
        float dotDia = GAP_DOT_SIZE_DP * d * grow;
        float dotR = dotDia * 0.5f;
        float stride = (GAP_DOT_SIZE_DP + GAP_DOT_GAP_DP) * d * grow;
        float startX = line.rightAligned ? (availW - stride * 2f - dotR) : dotR;
        float overallAlpha = lineAlpha * swell;
        for (int k = 0; k < 3; k++) {
            float lit = Math.max(0f, Math.min(1f, through * 3f - k));
            float dotAlpha = (GAP_DOT_REST + (1f - GAP_DOT_REST) * lit) * overallAlpha;
            dotPaint.setAlpha(Math.round(Math.max(0f, Math.min(1f, dotAlpha)) * 255f));
            cv.drawCircle(startX + k * stride, cy, dotR, dotPaint);
        }
    }

    /**
     * Renders one word/syllable-synced line matching SweptLyricLine in PlayerLyrics.kt:
     * 1) Dim base copy at UNSUNG_ALPHA * groupAlpha with per-word rise + letter swell.
     * 2) Held-word glowing bloom behind carried letters (glowGrown).
     * 3) Lit copy clipped per visual line + feathered gradient wavefront (sweepTo).
     */
    private void drawWordSyncedLine(Canvas cv, StaticLayout sl, Lyrics.Line line, long pos, float groupAlpha,
                                    boolean allowGlow, TextPaint tp) {
        boolean lifted = line.isLifted(pos);

        // 1) Dim copy
        tp.setMaskFilter(null);
        tp.setColor(Color.argb(Math.round(groupAlpha * UNSUNG_ALPHA * 255f), tr, tg, tb));
        if (lifted) {
            drawRisen(cv, sl, line, pos, tp);
        } else {
            sl.draw(cv);
        }

        // 2) Held-word warm white bloom halo (glowGrown)
        if (allowGlow && line.isGrowing(pos)) {
            drawGlowGrown(cv, sl, line, pos, groupAlpha);
        }

        // 3) Lit foreground sweep per visual line
        tp.setColor(Color.argb(Math.round(groupAlpha * 255f), tr, tg, tb));
        if (pos >= line.endMs) {
            if (lifted) drawRisen(cv, sl, line, pos, tp);
            else sl.draw(cv);
        } else if (pos > line.timeMs) {
            sweepTo(cv, sl, line, pos, tp, lifted);
        }
    }

    private void drawGlowGrown(Canvas cv, StaticLayout sl, Lyrics.Line line, long pos, float groupAlpha) {
        List<Lyrics.GrowingWord> gws = line.growingWords();
        int[][] wordSpans = line.wordSpans();
        int len = line.text.length();
        float em = glowPaint.getTextSize();
        glowPaint.setMaskFilter(heldGlowBlur);

        for (int g = 0; g < gws.size(); g++) {
            Lyrics.GrowingWord gw = gws.get(g);
            if (pos < gw.startMs || pos > gw.restsAtMs) continue;
            int[] span = wordSpans[gw.index];
            float fall = line.wordFall(gw.index, pos);
            int lastChar = Math.min(span[1] - 1, len - 1);
            for (int ch = span[0]; ch <= lastChar; ch++) {
                gw.sampleInto(ch - span[0], pos, charGrowth);
                if (charGrowth.bloom <= 0.01f) continue;
                int vLine = sl.getLineForOffset(ch);
                float x0 = xOn(sl, ch, vLine, line.rtl);
                float x1 = xOn(sl, ch + 1, vLine, line.rtl);
                float from = Math.min(x0, x1);
                float to = Math.max(x0, x1);
                if (to <= from) continue;
                float dx = charGrowth.shift * em;
                float dy = -charGrowth.rise * wordRisePx * fall;
                float rowTop = sl.getLineTop(vLine);
                float bottom = sl.getLineBottom(vLine);
                float overhang = (to - from) * (charGrowth.scale - 1f) * 0.5f;

                int glowA = Math.min(255, Math.round(charGrowth.bloom * GLOW_ALPHA * groupAlpha * 255f));
                if (glowA <= 2) continue;
                glowPaint.setColor(Color.argb(glowA, tr, tg, tb));

                cv.save();
                cv.clipRect(from - overhang + dx - glowRoomPx * 0.6f,
                        rowTop - wordRisePx * GROW_HEADROOM - glowRoomPx * 0.6f,
                        to + overhang + dx + glowRoomPx * 0.6f,
                        bottom + glowRoomPx * 0.6f);
                cv.translate(dx, dy);
                cv.scale(charGrowth.scale, charGrowth.scale, (from + to) * 0.5f, (rowTop + bottom) * 0.5f);
                sl.draw(cv);
                cv.restore();
            }
        }
        glowPaint.setMaskFilter(null);
    }

    private void drawRisen(Canvas cv, StaticLayout sl, Lyrics.Line line, long pos, TextPaint tp) {
        int[][] wordSpans = line.wordSpans();
        float em = tp.getTextSize();
        int lineCount = sl.getLineCount();
        for (int vLine = 0; vLine < lineCount; vLine++) {
            int lineStart = sl.getLineStart(vLine);
            int lineEnd = sl.getLineVisibleEnd(vLine);
            float top = sl.getLineTop(vLine);
            float bottom = sl.getLineBottom(vLine);
            float lineLeft = sl.getLineLeft(vLine);
            float lineRight = sl.getLineRight(vLine);

            int at = lineStart;
            float edge = line.rtl ? lineRight : lineLeft;

            for (int w = 0; w < line.words.size(); w++) {
                int[] spn = wordSpans[w];
                int start = Math.max(spn[0], lineStart);
                int end = Math.min(spn[1], lineEnd);
                if (start >= end) continue;

                Lyrics.GrowingWord held = line.growingAt(w);
                if (held != null && (pos < held.startMs || pos > held.restsAtMs)) held = null;
                float lift = line.wordLift(w, pos);
                if (held == null && lift <= 0.01f) continue;

                float from = xOn(sl, start, vLine, line.rtl);
                float to = xOn(sl, end, vLine, line.rtl);
                float cLeft = Math.min(from, to);
                float cRight = Math.max(from, to);
                if (cRight <= cLeft) continue;

                if (start > at) {
                    if (!line.rtl) {
                        sliceRisen(cv, sl, edge, top, cLeft, bottom, 0f);
                    } else {
                        sliceRisen(cv, sl, cRight, top, edge, bottom, 0f);
                    }
                }
                if (held != null) {
                    drawGrowEach(cv, sl, held, line, pos, vLine, start, end, top, bottom, em);
                } else {
                    sliceRisen(cv, sl, cLeft, top - wordRisePx, cRight, bottom, -lift * wordRisePx);
                }
                at = end;
                edge = line.rtl ? cLeft : cRight;
            }
            if (at < lineEnd) {
                if (!line.rtl) sliceRisen(cv, sl, edge, top, lineRight, bottom, 0f);
                else sliceRisen(cv, sl, lineLeft, top, edge, bottom, 0f);
            }
        }
    }

    private void drawGrowEach(Canvas cv, StaticLayout sl, Lyrics.GrowingWord gw, Lyrics.Line line,
                              long pos, int vLine, int start, int end, float top, float bottom, float em) {
        float fall = line.wordFall(gw.index, pos);
        int first = line.wordSpans()[gw.index][0];
        float ceiling = top - wordRisePx * GROW_HEADROOM;
        float middle = (top + bottom) * 0.5f;
        for (int ch = start; ch < end; ch++) {
            gw.sampleInto(ch - first, pos, charGrowth);
            float x0 = xOn(sl, ch, vLine, line.rtl);
            float x1 = xOn(sl, ch + 1, vLine, line.rtl);
            float from = Math.min(x0, x1);
            float to = Math.max(x0, x1);
            if (to <= from) continue;
            float dx = charGrowth.shift * em;
            float dy = -charGrowth.rise * wordRisePx * fall;
            float overhang = (to - from) * (charGrowth.scale - 1f) * 0.5f;

            cv.save();
            cv.clipRect(from - overhang + dx, ceiling, to + overhang + dx, bottom);
            cv.translate(dx, dy);
            cv.scale(charGrowth.scale, charGrowth.scale, (from + to) * 0.5f, middle);
            sl.draw(cv);
            cv.restore();
        }
    }

    private static void sliceRisen(Canvas cv, StaticLayout sl, float left, float top, float right, float bottom, float dy) {
        if (right <= left) return;
        cv.save();
        cv.clipRect(left, top, right, bottom);
        if (dy != 0f) cv.translate(0f, dy);
        sl.draw(cv);
        cv.restore();
    }

    /**
     * Per-visual-line sweep with horizontal feather matching sweepTo() + horizontalAt() in PlayerLyrics.kt.
     */
    private void sweepTo(Canvas cv, StaticLayout sl, Lyrics.Line line, long pos, TextPaint tp, boolean lifted) {
        float revealedChars = line.revealedChars(pos);
        if (revealedChars <= 0f) return;
        int textLen = line.text.length();
        if (revealedChars >= textLen) {
            if (lifted) drawRisen(cv, sl, line, pos, tp);
            else sl.draw(cv);
            return;
        }
        int[][] spans = line.sweepSpans();
        boolean rtl = line.rtl;
        int lineCount = sl.getLineCount();

        for (int vLine = 0; vLine < lineCount; vLine++) {
            int lineStart = sl.getLineStart(vLine);
            int lineEndAll = sl.getLineEnd(vLine);
            if (revealedChars <= lineStart) return;

            float lineLeft = sl.getLineLeft(vLine);
            float lineRight = sl.getLineRight(vLine);
            boolean cut = revealedChars < lineEndAll;
            float charPos = cut
                    ? horizontalAt(sl, revealedChars, vLine, spans, rtl)
                    : (rtl ? lineLeft : lineRight);
            float safeX = Math.max(lineLeft, Math.min(lineRight, charPos));
            float featherPx = cut ? Math.min(wipeFeatherPx, rtl ? (lineRight - safeX) : (safeX - lineLeft)) : 0f;
            float lead = rtl ? Math.max(lineLeft, safeX - featherPx) : Math.min(lineRight, safeX + featherPx);
            float clipLeft = rtl ? lead : lineLeft;
            float clipRight = rtl ? lineRight : lead;
            if (clipLeft >= clipRight) continue;

            float top = sl.getLineTop(vLine) - (lifted ? wordRisePx * GROW_HEADROOM : 2f * d);
            float bottom = sl.getLineBottom(vLine) + 2f * d;

            if (featherPx < 1f) {
                cv.save();
                cv.clipRect(clipLeft, top, clipRight, bottom);
                if (lifted) drawRisen(cv, sl, line, pos, tp);
                else sl.draw(cv);
                cv.restore();
            } else {
                bandRect.set(clipLeft, top, clipRight, bottom);
                int saveCount = cv.saveLayer(bandRect, null);
                cv.clipRect(clipLeft, top, clipRight, bottom);
                if (lifted) drawRisen(cv, sl, line, pos, tp);
                else sl.draw(cv);

                // Apply soft horizontal feather at the wavefront boundary
                float gradStart = safeX;
                float gradEnd = rtl ? (safeX - featherPx) : (safeX + featherPx);
                float span = Math.max(1f, Math.abs(gradEnd - gradStart));
                shaderMat.reset();
                shaderMat.setScale(span, 1f);
                if (rtl) {
                    shaderMat.postTranslate(gradEnd, 0f);
                    featherRtl.setLocalMatrix(shaderMat);
                    dstInPaint.setShader(featherRtl);
                } else {
                    shaderMat.postTranslate(gradStart, 0f);
                    featherLtr.setLocalMatrix(shaderMat);
                    dstInPaint.setShader(featherLtr);
                }
                cv.drawRect(clipLeft, top, clipRight, bottom, dstInPaint);
                dstInPaint.setShader(null);
                cv.restoreToCount(saveCount);
            }
        }
    }

    private float horizontalAt(StaticLayout sl, float chars, int vLine, int[][] spans, boolean rtl) {
        int lineStart = sl.getLineStart(vLine);
        int lineEndVisible = sl.getLineVisibleEnd(vLine);
        int lineEndAll = sl.getLineEnd(vLine);

        for (int i = 0; i < spans.length; i++) {
            int s0 = spans[i][0];
            int s1 = spans[i][1];
            if (chars >= s0 && chars < s1 && s0 >= lineStart && s1 <= lineEndVisible && s1 > s0) {
                float from = xOn(sl, s0, vLine, rtl);
                float to = xOn(sl, s1, vLine, rtl);
                return from + (to - from) * (chars - s0) / (float) (s1 - s0);
            }
        }
        int index = Math.max(lineStart, Math.min(lineEndAll, (int) chars));
        float here = xOn(sl, index, vLine, rtl);
        int nextOff = index + 1;
        int textLen = sl.getText().length();
        boolean spills = sl.getLineForOffset(Math.max(0, Math.min(textLen, nextOff))) != vLine;
        float nextX;
        if (spills) {
            nextX = rtl ? sl.getLineLeft(vLine) : sl.getLineRight(vLine);
        } else {
            nextX = xOn(sl, nextOff, vLine, rtl);
        }
        return here + (nextX - here) * (chars - index);
    }

    private static float xOn(StaticLayout sl, int offset, int vLine, boolean rtl) {
        int lineStart = sl.getLineStart(vLine);
        int lineEndVisible = sl.getLineVisibleEnd(vLine);
        float left = sl.getLineLeft(vLine);
        float right = sl.getLineRight(vLine);
        if (offset <= lineStart) return rtl ? right : left;
        if (offset >= lineEndVisible) return rtl ? left : right;
        float hp = sl.getPrimaryHorizontal(offset);
        return Math.max(left, Math.min(right, hp));
    }

    @Override
    protected float getTopFadingEdgeStrength() {
        return scrollY > 1f ? 1f : 0f;
    }

    @Override
    protected float getBottomFadingEdgeStrength() {
        return scrollY < Math.max(0, totalH - getHeight()) - 1f ? 1f : 0f;
    }
}
