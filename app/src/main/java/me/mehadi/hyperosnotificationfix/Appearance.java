package me.mehadi.hyperosnotificationfix;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

/** The light or dark choice made in Thaw. Follows the phone until the user picks one. */
final class Appearance {
    static final int SYSTEM = 0;
    static final int LIGHT = 1;
    static final int DARK = 2;

    private static final String PREF = "appearance";

    private Appearance() {
    }

    static int get(Context c) {
        return Guard.prefs(c).getInt(PREF, SYSTEM);
    }

    static void set(Context c, int choice) {
        Guard.prefs(c).edit().putInt(PREF, choice).apply();
    }

    /** Call from attachBaseContext, before the activity loads any resources. */
    static void apply(Activity activity) {
        int choice = get(activity);
        if (choice == SYSTEM) {
            return;
        }
        Configuration override = new Configuration();
        override.fontScale = 0; // not set here, so the phone's text size still applies
        override.uiMode = choice == DARK
                ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        activity.applyOverrideConfiguration(override);
    }
}
