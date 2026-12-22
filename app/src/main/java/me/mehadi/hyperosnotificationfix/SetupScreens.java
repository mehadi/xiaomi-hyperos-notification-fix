package me.mehadi.hyperosnotificationfix;

import android.app.Activity;
import android.app.AppOpsManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;

/** Shortcuts to the system screens where Thaw's own permissions are set. */
final class SetupScreens {
    /** Xiaomi's own app-op for autostart; scripts/install.sh sets the same one. */
    private static final int OP_AUTO_START = 10008;

    private SetupScreens() {
    }

    static Intent appInfo(Context c) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + c.getPackageName()));
    }

    static Intent writeSettings(Context c) {
        return new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:" + c.getPackageName()));
    }

    static Intent notifications(Context c) {
        if (Build.VERSION.SDK_INT < 26) {
            return appInfo(c);
        }
        return new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
    }

    /** The switch for the always-on notification alone. Needs Android 8. */
    static Intent guardNotification(Context c) {
        return new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, GuardService.CHANNEL);
    }

    /** Xiaomi's battery page for this app. Not a public screen, so it may be missing. */
    static Intent battery(Context c) {
        return new Intent().setClassName("com.miui.securitycenter",
                        "com.miui.powercenter.legacypowerrank.PowerDetailActivity")
                .putExtra("package_name", c.getPackageName());
    }

    /** Xiaomi's autostart list. Not a public screen, so it may be missing. */
    static Intent autostart() {
        return new Intent().setClassName("com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity");
    }

    /** Whether Xiaomi's autostart is on for this app. False if it's off or can't be read. */
    static boolean isAutostartOn(Context c) {
        try {
            Object result = AppOpsManager.class
                    .getMethod("checkOpNoThrow", int.class, int.class, String.class)
                    .invoke(c.getSystemService(Context.APP_OPS_SERVICE),
                            OP_AUTO_START, Process.myUid(), c.getPackageName());
            return Integer.valueOf(AppOpsManager.MODE_ALLOWED).equals(result);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false; // not a Xiaomi phone, or the check was blocked
        }
    }

    /** Opens the first screen that exists and lets us in. */
    static void openFirst(Activity from, Intent... screens) {
        for (Intent screen : screens) {
            try {
                from.startActivity(screen);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                // Try the next one.
            }
        }
    }
}
