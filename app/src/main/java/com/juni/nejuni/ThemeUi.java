package com.juni.nejuni;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.graphics.drawable.shapes.RoundRectShape;
import android.os.Build;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Shared theme helper: applies the active palette (BG, CARD, FG, DIM, ACC, LINE, SEL, TRACK)
 * uniformly across windows, system bars, stock-sized dialogs, inputs, switches, sliders and buttons.
 */
final class ThemeUi {
    private ThemeUi() {
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static int withAlpha(int rgb, int alpha) {
        return ((alpha & 0xFF) << 24) | (rgb & 0x00FFFFFF);
    }

    static boolean isLight(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 140;
    }

    static int errorColor() {
        return 0xFFFF6B6B;
    }

    static void applyWindow(Activity a) {
        Window w = a.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(MainActivity.BG));
        w.setStatusBarColor(MainActivity.BG);
        w.setNavigationBarColor(MainActivity.BG);
        if (Build.VERSION.SDK_INT >= 28) {
            w.setNavigationBarDividerColor(MainActivity.LINE);
        }
        boolean lightBg = isLight(MainActivity.BG);
        if (w.peekDecorView() == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                WindowInsetsController wc = w.getInsetsController();
                if (wc != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    wc.setSystemBarsAppearance(lightBg ? mask : 0, mask);
                }
            } catch (Throwable ignored) {
            }
        } else {
            @SuppressWarnings("deprecation")
            int vis = w.getDecorView().getSystemUiVisibility();
            @SuppressWarnings("deprecation")
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (lightBg) vis |= flags;
            else vis &= ~flags;
            @SuppressWarnings("deprecation")
            int finalVis = vis;
            w.getDecorView().setSystemUiVisibility(finalVis);
        }
    }

    static GradientDrawable roundBg(Context c, int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0 && strokeColor != 0) {
            g.setStroke(dp(c, strokeDp), strokeColor);
        }
        return g;
    }

    static RippleDrawable rectRipple(Context c, int fill, int radiusDp, int strokeColor, int strokeDp) {
        Drawable content = roundBg(c, fill, radiusDp, strokeColor, strokeDp);
        float r = dp(c, radiusDp);
        float[] radii = new float[]{r, r, r, r, r, r, r, r};
        ShapeDrawable mask = new ShapeDrawable(new RoundRectShape(radii, null, null));
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(MainActivity.ACC, 0x33)), content, mask);
    }

    static RippleDrawable rowRipple() {
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(MainActivity.FG, 0x20)), null,
                new ColorDrawable(0xFFFFFFFF));
    }

    static RippleDrawable circleRipple() {
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(MainActivity.FG, 0x26)), null,
                new ShapeDrawable(new OvalShape()));
    }

    static void styleSwitch(Switch sw) {
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        int offThumb = MainActivity.mixColor(MainActivity.DIM, MainActivity.FG, 0.30f);
        int offTrack = withAlpha(MainActivity.FG, 0x32);
        sw.setThumbTintList(new ColorStateList(states, new int[]{MainActivity.ACC, offThumb}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{withAlpha(MainActivity.ACC, 0x78), offTrack}));
    }

    static void styleSeekBar(SeekBar sb) {
        ColorStateList acc = ColorStateList.valueOf(MainActivity.ACC);
        sb.setProgressTintList(acc);
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(MainActivity.TRACK));
        sb.setThumbTintList(acc);
    }

    static void styleProgressBar(ProgressBar pb) {
        pb.setIndeterminateTintList(ColorStateList.valueOf(MainActivity.ACC));
    }

    static void styleEditText(EditText e) {
        e.setTextColor(MainActivity.FG);
        e.setHintTextColor(MainActivity.DIM);
        e.setHighlightColor(withAlpha(MainActivity.ACC, 0x55));
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_focused},
                new int[]{}
        };
        e.setBackgroundTintList(new ColorStateList(states, new int[]{MainActivity.ACC, MainActivity.LINE}));
    }

    static void styleButton(Button b, boolean primary) {
        Context c = b.getContext();
        b.setAllCaps(false);
        b.setTextColor(primary ? MainActivity.ACC : MainActivity.FG);
        b.setBackground(rectRipple(c, MainActivity.mixColor(MainActivity.CARD, MainActivity.FG, 0.08f),
                10, primary ? withAlpha(MainActivity.ACC, 0x66) : MainActivity.LINE, 1));
        b.setPadding(dp(c, 14), dp(c, 6), dp(c, 14), dp(c, 6));
    }

    static TextView label(Context c, String text, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Wraps a password/token EditText with a minimal show/hide eye toggle, preserving cursor position. */
    static LinearLayout secretRow(Context c, final EditText e, final int baseType) {
        e.setInputType(baseType | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setTypeface(Typeface.DEFAULT);
        styleEditText(e);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final IconView eye = new IconView(c, "Show or hide value", IconView.EYE).setScale(0.85f);
        eye.setColor(MainActivity.DIM);
        final boolean[] shown = {false};
        eye.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shown[0] = !shown[0];
                int sel = e.getSelectionEnd();
                e.setInputType(baseType | (shown[0]
                        ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                e.setTypeface(Typeface.DEFAULT);
                if (sel >= 0 && sel <= e.length()) e.setSelection(sel);
                eye.setType(shown[0] ? IconView.EYE_OFF : IconView.EYE);
                eye.setColor(shown[0] ? MainActivity.ACC : MainActivity.DIM);
            }
        });
        row.addView(eye, new LinearLayout.LayoutParams(dp(c, 36), dp(c, 36)));
        return row;
    }

    // ------------------------------------------------------------------ stock-sized themed AlertDialog

    static Builder dialog(Context c) {
        return new Builder(c);
    }

    static final class Builder {
        private final Context ctx;
        private final AlertDialog.Builder raw;
        private View customView;

        Builder(Context c) {
            this.ctx = c;
            this.raw = new AlertDialog.Builder(c);
        }

        Builder setTitle(String t) {
            raw.setTitle(t);
            return this;
        }

        Builder setMessage(String m) {
            raw.setMessage(m);
            return this;
        }

        Builder setView(View v) {
            this.customView = v;
            raw.setView(v);
            return this;
        }

        Builder setItems(String[] list, DialogInterface.OnClickListener click) {
            raw.setItems(list, click);
            return this;
        }

        Builder setSingleChoiceItems(String[] list, int checked, DialogInterface.OnClickListener click) {
            raw.setSingleChoiceItems(list, checked, click);
            return this;
        }

        Builder setPositiveButton(String text, DialogInterface.OnClickListener click) {
            raw.setPositiveButton(text, click);
            return this;
        }

        Builder setNegativeButton(String text, DialogInterface.OnClickListener click) {
            raw.setNegativeButton(text, click);
            return this;
        }

        Builder setNeutralButton(String text, DialogInterface.OnClickListener click) {
            raw.setNeutralButton(text, click);
            return this;
        }

        Builder setCancelable(boolean cancelable) {
            raw.setCancelable(cancelable);
            return this;
        }

        AlertDialog create() {
            final AlertDialog dlg = raw.create();
            Window w = dlg.getWindow();
            if (w != null) {
                w.setWindowAnimations(0);
            }
            dlg.setOnShowListener(new DialogInterface.OnShowListener() {
                @Override
                public void onShow(DialogInterface d) {
                    applyShown(dlg);
                }
            });
            return dlg;
        }

        AlertDialog show() {
            AlertDialog dlg = create();
            dlg.show();
            return dlg;
        }

        private void applyShown(AlertDialog dlg) {
            Window w = dlg.getWindow();
            if (w != null) {
                View decor = w.getDecorView();
                Rect pad = new Rect();
                Drawable orig = decor != null ? decor.getBackground() : null;
                if (orig != null) orig.getPadding(pad);
                int ix = Math.max(dp(ctx, 16), pad.left);
                int iy = Math.max(dp(ctx, 16), pad.top);
                w.setBackgroundDrawable(new InsetDrawable(
                        roundBg(ctx, MainActivity.CARD, 12, MainActivity.LINE, 1), ix, iy, ix, iy));
                w.setDimAmount(0.58f);
                if (decor != null) tintChrome(decor);
            }
            Button pos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            if (pos != null) {
                pos.setTextColor(MainActivity.ACC);
                pos.setAllCaps(false);
            }
            Button neg = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (neg != null) {
                neg.setTextColor(MainActivity.DIM);
                neg.setAllCaps(false);
            }
            Button neu = dlg.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (neu != null) {
                neu.setTextColor(MainActivity.ACC);
                neu.setAllCaps(false);
            }
        }

        private void tintChrome(View v) {
            if (v == null || v == customView) return;
            if (v instanceof ListView) {
                final ListView lv = (ListView) v;
                lv.setSelector(rowRipple());
                for (int i = 0; i < lv.getChildCount(); i++) {
                    tintListRow(lv.getChildAt(i));
                }
                lv.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                    @Override
                    public void onChildViewAdded(View parent, View child) {
                        tintListRow(child);
                    }

                    @Override
                    public void onChildViewRemoved(View parent, View child) {
                    }
                });
                return;
            }
            if (v instanceof Button) return;
            if (v instanceof TextView) {
                TextView tv = (TextView) v;
                if (tv.getId() == android.R.id.message) {
                    tv.setTextColor(MainActivity.mixColor(MainActivity.FG, MainActivity.DIM, 0.14f));
                } else {
                    tv.setTextColor(MainActivity.FG);
                }
                return;
            }
            if (v instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) v;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    tintChrome(vg.getChildAt(i));
                }
            }
        }

        private void tintListRow(View v) {
            if (v == null) return;
            if (v instanceof CheckedTextView) {
                CheckedTextView ctv = (CheckedTextView) v;
                ctv.setCheckMarkTintList(ColorStateList.valueOf(MainActivity.ACC));
                ctv.setTextColor(ctv.isChecked() ? MainActivity.ACC : MainActivity.FG);
            } else if (v instanceof TextView) {
                ((TextView) v).setTextColor(MainActivity.FG);
            } else if (v instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) v;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    tintListRow(vg.getChildAt(i));
                }
            }
        }
    }
}
