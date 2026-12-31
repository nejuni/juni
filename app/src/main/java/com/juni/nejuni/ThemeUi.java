package com.juni.nejuni;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.graphics.drawable.shapes.RoundRectShape;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Shared theme helper: applies the active palette (BG, CARD, FG, DIM, ACC, LINE, SEL, TRACK)
 * uniformly across windows, system bars, dialogs, inputs, switches, sliders and buttons.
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

    // ------------------------------------------------------------------ themed AlertDialog builder

    static Builder dialog(Context c) {
        return new Builder(c);
    }

    static final class Builder {
        private final Context ctx;
        private final AlertDialog.Builder raw;
        private String title;
        private String message;
        private View customView;
        private String[] items;
        private DialogInterface.OnClickListener itemsClick;
        private boolean singleChoice;
        private int checkedItem = -1;

        Builder(Context c) {
            this.ctx = c;
            this.raw = new AlertDialog.Builder(c, android.R.style.Theme_Material_Dialog_Alert);
        }

        Builder setTitle(String t) {
            this.title = t;
            return this;
        }

        Builder setMessage(String m) {
            this.message = m;
            return this;
        }

        Builder setView(View v) {
            this.customView = v;
            return this;
        }

        Builder setItems(String[] list, DialogInterface.OnClickListener click) {
            this.items = list;
            this.itemsClick = click;
            this.singleChoice = false;
            return this;
        }

        Builder setSingleChoiceItems(String[] list, int checked, DialogInterface.OnClickListener click) {
            this.items = list;
            this.checkedItem = checked;
            this.itemsClick = click;
            this.singleChoice = true;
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
            if (title != null && !title.isEmpty()) {
                TextView tv = label(ctx, title, 18, MainActivity.FG, true);
                tv.setPadding(dp(ctx, 22), dp(ctx, 18), dp(ctx, 22), dp(ctx, 6));
                raw.setCustomTitle(tv);
            }
            final AlertDialog[] holder = new AlertDialog[1];
            View content = buildContent(holder);
            if (content != null) raw.setView(content);

            final AlertDialog dlg = raw.create();
            holder[0] = dlg;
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

        private View buildContent(final AlertDialog[] holder) {
            if (items != null) {
                ListView lv = new ListView(ctx);
                lv.setDivider(new ColorDrawable(withAlpha(MainActivity.LINE, 0x88)));
                lv.setDividerHeight(1);
                lv.setPadding(0, dp(ctx, 6), 0, dp(ctx, 6));
                lv.setAdapter(new BaseAdapter() {
                    @Override
                    public int getCount() {
                        return items.length;
                    }

                    @Override
                    public Object getItem(int position) {
                        return items[position];
                    }

                    @Override
                    public long getItemId(int position) {
                        return position;
                    }

                    @Override
                    public View getView(int position, View convertView, ViewGroup parent) {
                        LinearLayout row;
                        TextView tv;
                        RadioDot dot = null;
                        if (convertView == null) {
                            row = new LinearLayout(ctx);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(dp(ctx, 22), dp(ctx, 12), dp(ctx, 22), dp(ctx, 12));
                            if (singleChoice) {
                                dot = new RadioDot(ctx);
                                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20));
                                dlp.rightMargin = dp(ctx, 14);
                                row.addView(dot, dlp);
                            }
                            tv = label(ctx, "", 15, MainActivity.FG, false);
                            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                            row.setTag(new Object[]{tv, dot});
                        } else {
                            row = (LinearLayout) convertView;
                            Object[] tag = (Object[]) row.getTag();
                            tv = (TextView) tag[0];
                            dot = (RadioDot) tag[1];
                        }
                        boolean sel = singleChoice && position == checkedItem;
                        row.setBackgroundColor(sel ? MainActivity.SEL : 0);
                        tv.setText(items[position]);
                        tv.setTextColor(sel ? MainActivity.ACC : MainActivity.FG);
                        tv.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                        if (dot != null) dot.setChecked(sel);
                        return row;
                    }
                });
                lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                    @Override
                    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                        AlertDialog dlg = holder[0];
                        if (!singleChoice && dlg != null) dlg.dismiss();
                        if (itemsClick != null) itemsClick.onClick(dlg, position);
                    }
                });
                return lv;
            }

            if (message != null && customView != null) {
                LinearLayout wrap = new LinearLayout(ctx);
                wrap.setOrientation(LinearLayout.VERTICAL);
                TextView msg = label(ctx, message, 14, MainActivity.DIM, false);
                msg.setPadding(dp(ctx, 22), dp(ctx, 8), dp(ctx, 22), dp(ctx, 4));
                msg.setLineSpacing(dp(ctx, 2), 1.15f);
                wrap.addView(msg);
                wrap.addView(customView);
                return wrap;
            }

            if (message != null) {
                ScrollView sv = new ScrollView(ctx);
                TextView msg = label(ctx, message, 14, MainActivity.mixColor(MainActivity.FG, MainActivity.DIM, 0.15f), false);
                msg.setPadding(dp(ctx, 22), dp(ctx, 10), dp(ctx, 22), dp(ctx, 12));
                msg.setLineSpacing(dp(ctx, 2), 1.18f);
                msg.setTextIsSelectable(true);
                sv.addView(msg);
                return sv;
            }

            return customView;
        }

        private void applyShown(AlertDialog dlg) {
            Window w = dlg.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(roundBg(ctx, MainActivity.CARD, 18, MainActivity.LINE, 1));
                w.setDimAmount(0.62f);
            }
            Button pos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            if (pos != null) {
                pos.setTextColor(MainActivity.ACC);
                pos.setTypeface(Typeface.DEFAULT_BOLD);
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
    }

    private static final class RadioDot extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean checked;

        RadioDot(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(2f * d);
            dot.setStyle(Paint.Style.FILL);
            dot.setColor(MainActivity.ACC);
        }

        void setChecked(boolean ch) {
            if (checked != ch) {
                checked = ch;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) * 0.78f;
            ring.setColor(checked ? MainActivity.ACC : MainActivity.DIM);
            cv.drawCircle(cx, cy, r, ring);
            if (checked) cv.drawCircle(cx, cy, r * 0.52f, dot);
        }
    }
}
