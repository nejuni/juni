package com.juni.nejuni;

import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;

/** When the lock screen player comes up, its preferences and the access it needs. */
final class LockScreen {
    static final String ON = "lockPlayer", LARGE = "lockLargeClock", PAUSED = "lockWhenPaused",
            QUICK = "lockQuickActions", AWAKE = "lockKeepAwake";

    static volatile boolean visible;
    /** Swiped or backed away during this lock: don't bring it back until the next one. */
    static volatile boolean dismissed;

    private LockScreen() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("p", Context.MODE_PRIVATE);
    }

    static void onScreenOff(Context c) {
        dismissed = false;
        launch(c);
    }

    static void onScreenOn(Context c) {
        if (dismissed || visible) return;
        KeyguardManager k = c.getSystemService(KeyguardManager.class);
        if (k != null && k.isKeyguardLocked()) launch(c);
    }

    private static void launch(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(ON, false) || !granted(c) || Player.cur() == null) return;
        if (Player.paused && !p.getBoolean(PAUSED, false)) return;
        try {
            c.startActivity(new Intent(c, LockScreenActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                            | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ access

    static boolean granted(Context c) {
        return canOverlay(c) && miuiAllows(c);
    }

    private static boolean canOverlay(Context c) {
        return Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(c);
    }

    private static boolean miuiAllows(Context c) {
        String m = Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT);
        if (!m.equals("xiaomi") && !m.equals("redmi") && !m.equals("poco")) return true;
        // MIUI/HyperOS private app-ops: show on lock screen, start from background
        return miuiOp(c, 10020) && miuiOp(c, 10021);
    }

    private static boolean miuiOp(Context c, int op) {
        try {
            AppOpsManager ops = c.getSystemService(AppOpsManager.class);
            Object r = AppOpsManager.class.getMethod("checkOpNoThrow", int.class, int.class, String.class)
                    .invoke(ops, op, Process.myUid(), c.getPackageName());
            return (Integer) r == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return true;
        }
    }

    /** Opens the system page for the first switch still off. */
    static void requestAccess(Context c) {
        Uri pkg = Uri.fromParts("package", c.getPackageName(), null);
        if (!canOverlay(c)) {
            if (open(c, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg))) return;
        } else if (open(c, new Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter",
                        "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", c.getPackageName()))) {
            return;
        }
        open(c, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
    }

    private static boolean open(Context c, Intent i) {
        try {
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
