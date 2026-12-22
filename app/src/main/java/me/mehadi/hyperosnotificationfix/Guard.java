package me.mehadi.hyperosnotificationfix;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Keeps Google's push stack on HyperOS CN's freezer exemption list.
 *
 * HyperOS CN hard-codes com.google.android.gms onto the Greeze freezer's
 * system blacklist (ListAppsManager, removed only when ro.miui.region != CN).
 * The only exemption the freezer checks that a non-system app can influence is
 * Settings.System "MILLET_NO_RESTRICT_APP". PowerKeeper rebuilds that list from
 * its own battery-settings table on every package change, and Google Play
 * services never has a row there, so it gets dropped. This class puts it back.
 */
final class Guard {
    static final String TAG = "Thaw";
    static final String KEY = "MILLET_NO_RESTRICT_APP";
    static final String[] DEFAULT_TARGETS = {
            "com.google.android.gms",
            "com.google.android.gsf",
    };
    static final String ALREADY_PRESENT = "already present";
    static final String RE_ADDED = "re-added";
    private static final String FAILED = "write FAILED: ";
    /** The app's old name. Kept so updates don't lose saved apps. */
    private static final String PREFS = "pushguard";
    /** The list exactly as we last wrote it, to tell our writes from PowerKeeper's. */
    private static final String PREF_LAST_WRITTEN = "last_written";
    /** Packages on the list only because we put them there. */
    private static final String PREF_ADDED_BY_US = "added_by_us";

    private Guard() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Packages that must stay on the list: Google push stack, ourselves, and user extras. */
    static Set<String> targets(Context c) {
        Set<String> t = new LinkedHashSet<String>();
        for (String p : DEFAULT_TARGETS) {
            t.add(p);
        }
        t.add(c.getPackageName());
        t.addAll(prefs(c).getStringSet("extra", new LinkedHashSet<String>()));
        return t;
    }

    static Set<String> extras(Context c) {
        return new LinkedHashSet<String>(prefs(c).getStringSet("extra", new LinkedHashSet<String>()));
    }

    static void setExtras(Context c, Set<String> extras) {
        prefs(c).edit().putStringSet("extra", new LinkedHashSet<String>(extras)).apply();
    }

    /** Always protected, so it can't be removed. */
    static boolean isBuiltIn(Context c, String pkg) {
        return Arrays.asList(DEFAULT_TARGETS).contains(pkg) || c.getPackageName().equals(pkg);
    }

    /** Starts protecting extra packages and puts them on the list. */
    static synchronized String add(Context c, Set<String> packages) {
        Set<String> extras = extras(c);
        extras.addAll(packages);
        setExtras(c, extras);
        return ensure(c, "app added");
    }

    /**
     * Whether battery is set to "No restrictions" for this app. HyperOS then puts us on the
     * list itself, so being there without having added ourselves means it's set.
     */
    static boolean isBatteryUnrestricted(Context c) {
        return currentList(c).contains(c.getPackageName())
                && !addedByUs(c).contains(c.getPackageName());
    }

    static Set<String> currentList(Context c) {
        return parse(Settings.System.getString(c.getContentResolver(), KEY));
    }

    /** Adds any missing target to the list. Returns a short human-readable result. */
    static synchronized String ensure(Context c, String why) {
        SharedPreferences p = prefs(c);
        String raw = Settings.System.getString(c.getContentResolver(), KEY);
        Set<String> list = parse(raw);
        Set<String> missing = targets(c);
        missing.removeAll(list);

        // If someone else wrote the list since our last write, everything on it now is theirs.
        Set<String> ours = String.valueOf(raw).equals(p.getString(PREF_LAST_WRITTEN, null))
                ? addedByUs(c) : new LinkedHashSet<String>();

        String result = ALREADY_PRESENT;
        if (!missing.isEmpty()) {
            list.addAll(missing);
            String error = write(c, list);
            result = error == null ? RE_ADDED : FAILED + error;
            if (error == null) {
                ours.addAll(missing);
            }
        }

        Log.i(TAG, why + " -> " + result);
        SharedPreferences.Editor ed = p.edit()
                .putStringSet(PREF_ADDED_BY_US, ours)
                .putLong("last_time", System.currentTimeMillis())
                .putString("last_why", why)
                .putString("last_result", result);
        if (RE_ADDED.equals(result)) {
            ed.putInt("fix_count", p.getInt("fix_count", 0) + 1);
        }
        ed.apply();
        return result;
    }

    /**
     * Stops protecting extra packages and takes them off the list right away, except
     * those HyperOS put there itself (battery set to "No restrictions").
     */
    static synchronized String remove(Context c, Set<String> packages) {
        Set<String> extras = extras(c);
        extras.removeAll(packages);
        setExtras(c, extras);

        String raw = Settings.System.getString(c.getContentResolver(), KEY);
        Set<String> list = parse(raw);
        Set<String> drop = new LinkedHashSet<String>(packages);
        drop.removeAll(targets(c));
        drop.retainAll(list);

        Set<String> ours = String.valueOf(raw).equals(prefs(c).getString(PREF_LAST_WRITTEN, null))
                ? addedByUs(c) : new LinkedHashSet<String>();
        Set<String> kept = new LinkedHashSet<String>(drop);
        kept.removeAll(ours);
        drop.retainAll(ours);

        String result = "removed";
        if (!drop.isEmpty()) {
            list.removeAll(drop);
            String error = write(c, list);
            if (error == null) {
                ours.removeAll(drop);
                prefs(c).edit().putStringSet(PREF_ADDED_BY_US, ours).apply();
            } else {
                result = FAILED + error;
            }
        }
        if (!kept.isEmpty()) {
            result += "; left on the system list (not added by Thaw): " + join(kept);
        }
        Log.i(TAG, "remove " + join(packages) + " -> " + result);
        return result;
    }

    static boolean failed(String result) {
        return result.startsWith(FAILED);
    }

    /** Writes the list and reads it back. Returns null on success, otherwise the reason. */
    private static String write(Context c, Set<String> list) {
        ContentResolver r = c.getContentResolver();
        String value = join(list);
        try {
            if (!Settings.System.putString(r, KEY, value)) {
                return "write returned false";
            }
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        if (!parse(Settings.System.getString(r, KEY)).equals(list)) {
            return "the change did not stick";
        }
        prefs(c).edit().putString(PREF_LAST_WRITTEN, value).apply();
        return null;
    }

    private static Set<String> addedByUs(Context c) {
        return new LinkedHashSet<String>(
                prefs(c).getStringSet(PREF_ADDED_BY_US, new LinkedHashSet<String>()));
    }

    static Set<String> parse(String value) {
        Set<String> out = new LinkedHashSet<String>();
        if (value == null) {
            return out;
        }
        for (String s : value.split(",")) {
            String t = s.trim();
            if (t.length() > 0) {
                out.add(t);
            }
        }
        return out;
    }

    static String join(Set<String> items) {
        StringBuilder sb = new StringBuilder();
        for (String s : items) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(s);
        }
        return sb.toString();
    }
}
