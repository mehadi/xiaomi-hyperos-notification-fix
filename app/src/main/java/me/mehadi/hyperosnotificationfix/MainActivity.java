package me.mehadi.hyperosnotificationfix;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.DateUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Status screen: overall state, protected apps, permissions and details for bug reports. */
public class MainActivity extends Activity {
    /** Lets the guard finish an instant repair first, so the screen doesn't flash a warning. */
    private static final long RENDER_DELAY_MS = 300;

    private PopupWindow themeMenu;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable render = new Runnable() {
        @Override
        public void run() {
            render();
        }
    };
    private final ContentObserver listObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            renderSoon();
        }
    };
    // Held in a field because SharedPreferences only keeps a weak reference to it.
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
                    renderSoon();
                }
            };
    // What each section shows now. Only a section that changed is rebuilt, so screen reader
    // focus and text selection survive the guard's regular checks.
    private String shownStatus;
    private String shownApps;
    private String shownPermissions;
    private String shownDetails;
    private Boolean wasGood;
    /** Null until tapped: then the section opens by itself when something is missing. */
    private Boolean permissionsOpen;
    /** Whether every required permission was allowed at the last render. */
    private Boolean wasReady;
    private boolean detailsOpen;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        Appearance.apply(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        ((TextView) findViewById(R.id.app_bar)).setText(appBarText());
        setUpThemeButton();
        for (int card : new int[] {R.id.hero, R.id.always, R.id.apps, R.id.permissions, R.id.details}) {
            findViewById(card).setClipToOutline(true); // keeps ripples inside the round corners
        }
        View permissionsHeader = findViewById(R.id.permissions_header);
        fillRow(permissionsHeader, null, getString(R.string.permissions), "");
        makeTappable(permissionsHeader, R.drawable.ic_expand, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                permissionsOpen = findViewById(R.id.permissions_body).getVisibility() != View.VISIBLE;
                render();
            }
        });
        View detailsHeader = findViewById(R.id.details_header);
        fillRow(detailsHeader, glyph(R.drawable.ic_details, R.color.text_secondary),
                getString(R.string.details), getString(R.string.details_summary));
        makeTappable(detailsHeader, R.drawable.ic_expand, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                detailsOpen = !detailsOpen;
                render();
            }
        });
        findViewById(R.id.copy).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                        .setPrimaryClip(ClipData.newPlainText("Thaw report", report()));
                toast(getString(R.string.report_copied));
            }
        });
        if (savedInstanceState != null) {
            wasReady = (Boolean) savedInstanceState.getSerializable("was_ready");
            permissionsOpen = (Boolean) savedInstanceState.getSerializable("permissions_open");
            detailsOpen = savedInstanceState.getBoolean("details_open");
        }
    }

    /** The large app name followed by the author, as one text so it wraps at large text sizes. */
    private CharSequence appBarText() {
        SpannableStringBuilder text = new SpannableStringBuilder(getString(R.string.app_name));
        int end = text.length();
        text.setSpan(new RelativeSizeSpan(1.75f), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(getResources().getColor(R.color.text)),
                0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text.append("  ").append(getString(R.string.byline));
    }

    private void setUpThemeButton() {
        final int[] names = {R.string.theme_system, R.string.theme_light, R.string.theme_dark};
        int[] icons = {R.drawable.ic_theme_system, R.drawable.ic_theme_light, R.drawable.ic_theme_dark};
        final int current = Appearance.get(this);
        ImageButton button = (ImageButton) findViewById(R.id.theme);
        button.setImageResource(icons[current]);
        button.setContentDescription(getString(R.string.theme_button, getString(names[current])));
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showThemeMenu(v, names, current);
            }
        });
    }

    /** Our own menu: HyperOS draws the system's PopupMenu without any padding. */
    private void showThemeMenu(View button, int[] names, final int current) {
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setBackgroundResource(R.drawable.card);
        choices.setClipToOutline(true); // keeps ripples inside the round corners
        for (int i = 0; i < names.length; i++) {
            final int choice = i;
            CheckedTextView row = (CheckedTextView) getLayoutInflater()
                    .inflate(R.layout.theme_choice, choices, false);
            row.setText(names[i]);
            row.setChecked(i == current);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    themeMenu.dismiss();
                    if (choice != current) {
                        Appearance.set(MainActivity.this, choice);
                        recreate();
                    }
                }
            });
            choices.addView(row);
        }
        // Needs a real width: with WRAP_CONTENT it can't line up with the button's end.
        choices.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        themeMenu = new PopupWindow(choices, choices.getMeasuredWidth(),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        themeMenu.setBackgroundDrawable(getResources().getDrawable(R.drawable.card));
        themeMenu.setElevation(dp(8));
        themeMenu.showAsDropDown(button, -dp(4), 0, Gravity.END);
    }

    @Override
    protected void onDestroy() {
        if (themeMenu != null) {
            themeMenu.dismiss();
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putSerializable("permissions_open", permissionsOpen);
        outState.putBoolean("details_open", detailsOpen);
        outState.putSerializable("was_ready", wasReady);
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Guard.KEY), false, listObserver);
        Guard.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        repair("app opened"); // also covers coming back from allowing a permission
        render();
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(listObserver);
        Guard.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener);
        handler.removeCallbacks(render);
        super.onStop();
    }

    private String repair(String why) {
        String result = Guard.ensure(this, why);
        GuardService.start(this, why);
        return result;
    }

    private void renderSoon() {
        handler.removeCallbacks(render);
        handler.postDelayed(render, RENDER_DELAY_MS);
    }

    private void render() {
        Set<String> list = Guard.currentList(this);
        Set<String> targets = Guard.targets(this);
        boolean canWrite = Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(this);
        boolean alerts = Build.VERSION.SDK_INT < 24
                || ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).areNotificationsEnabled();
        boolean guardShown = alerts && isGuardNotificationOn();
        boolean battery = Guard.isBatteryUnrestricted(this);
        boolean autostart = SetupScreens.isAutostartOn(this);
        boolean ready = canWrite && battery && autostart;
        if (wasReady != null && wasReady != ready) {
            permissionsOpen = null; // something was granted or broke: decide afresh
        }
        wasReady = ready;
        boolean showPermissions = permissionsOpen != null ? permissionsOpen : !ready;
        boolean allOnList = list.containsAll(targets);
        Set<String> missing = new LinkedHashSet<String>(targets);
        missing.removeAll(list);

        List<Permission> all = permissions(canWrite, alerts, guardShown, battery, autostart);
        String status = allOnList + "|" + canWrite + "|" + battery + "|" + autostart;
        String apps = targets + "|" + missing;
        String permissions = canWrite + "|" + alerts + "|" + guardShown + "|" + battery + "|" + autostart
                + "|" + showPermissions;
        String details = String.valueOf(detailsOpen);
        boolean first = shownStatus == null;
        boolean statusChanged = !status.equals(shownStatus);
        boolean appsChanged = !apps.equals(shownApps);
        boolean permissionsChanged = !permissions.equals(shownPermissions);
        boolean detailsChanged = !details.equals(shownDetails);
        ViewGroup content = (ViewGroup) findViewById(R.id.content);
        if (!first && (statusChanged || appsChanged || permissionsChanged || detailsChanged)) {
            TransitionManager.beginDelayedTransition(content, new TransitionSet()
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .addTransition(new ChangeBounds())
                    .addTransition(new Fade())
                    .setDuration(200));
        }

        if (statusChanged) {
            renderStatus(allOnList, canWrite, all);
            shownStatus = status;
        }
        if (appsChanged) {
            renderAlwaysProtected(targets, list);
            renderApps(targets, list);
            shownApps = apps;
        }
        if (permissionsChanged) {
            renderPermissions(all, showPermissions);
            shownPermissions = permissions;
        }
        setTextIfChanged(content, R.id.stat_check, lastCheckShort());
        setTextIfChanged(content, R.id.stat_repairs, NumberFormat.getIntegerInstance()
                .format(Guard.prefs(this).getInt("fix_count", 0)));
        renderDetails(details(list));
        shownDetails = details;

        // Unfinished permissions come before both app sections, right under the status.
        View section = findViewById(R.id.permissions_section);
        int position = content.indexOfChild(findViewById(R.id.hero)) + (ready ? 3 : 1);
        if (content.indexOfChild(section) != position) {
            content.removeView(section);
            content.addView(section, position);
        }
    }

    private void renderStatus(boolean allOnList, final boolean canWrite, List<Permission> all) {
        int required = 0;
        int done = 0;
        Permission firstMissing = null;
        for (Permission p : all) {
            if (p.required) {
                required++;
                if (p.done) {
                    done++;
                } else if (firstMissing == null) {
                    firstMissing = p;
                }
            }
        }
        final Permission next = firstMissing;
        boolean ready = next == null;
        boolean good = allOnList && canWrite;
        findViewById(R.id.hero).setBackgroundTintList(ColorStateList.valueOf(
                getResources().getColor(good ? R.color.hero : R.color.hero_bad)));
        if (wasGood == null || wasGood != good) {
            ImageView icon = (ImageView) findViewById(R.id.status_icon);
            icon.setImageResource(good ? R.drawable.status_good : R.drawable.status_bad);
            // Only when protection comes back, and never if the phone has animations off.
            if (good && wasGood != null && Settings.Global.getFloat(
                    getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1) > 0) {
                ((Animatable) icon.getDrawable()).start();
            }
            wasGood = good;
        }
        ((TextView) findViewById(R.id.status_title)).setText(!good ? R.string.status_bad
                : ready ? R.string.status_good : R.string.status_unfinished);
        ((TextView) findViewById(R.id.status_detail)).setText(
                !canWrite ? R.string.status_bad_permission
                        : !allOnList ? R.string.status_bad_missing
                        : ready ? R.string.status_good_detail : R.string.status_good_unfinished);

        // One thing at a time: figures when all is well, otherwise the next step.
        final boolean settingUp = good && !ready;
        findViewById(R.id.stats).setVisibility(good && ready ? View.VISIBLE : View.GONE);
        findViewById(R.id.setup).setVisibility(settingUp ? View.VISIBLE : View.GONE);
        if (settingUp) {
            ProgressBar progress = (ProgressBar) findViewById(R.id.setup_progress);
            progress.setMax(required);
            progress.setProgress(done);
            ((TextView) findViewById(R.id.setup_text)).setText(
                    getString(R.string.setup_progress, done, required, getString(next.title)));
        }

        Button fix = (Button) findViewById(R.id.fix);
        fix.setVisibility(good && ready ? View.GONE : View.VISIBLE);
        fix.setText(settingUp ? R.string.continue_setup
                : canWrite ? R.string.repair_now : R.string.fix_permission);
        fix.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (settingUp) {
                    openPermission(next);
                    return;
                }
                if (!canWrite) {
                    SetupScreens.openFirst(MainActivity.this,
                            SetupScreens.writeSettings(MainActivity.this),
                            SetupScreens.appInfo(MainActivity.this));
                    return;
                }
                String result = repair("repair button");
                toast(getString(Guard.failed(result) ? R.string.repair_failed : R.string.repaired));
                render();
            }
        });
    }

    /** The built-in apps side by side, or as rows when large text wouldn't fit in columns. */
    private void renderAlwaysProtected(Set<String> targets, Set<String> list) {
        ViewGroup card = (ViewGroup) findViewById(R.id.always);
        card.removeAllViews();
        boolean columns = getResources().getConfiguration().fontScale <= 1.3f;
        LinearLayout tiles = new LinearLayout(this);
        if (columns) {
            tiles.setBaselineAligned(false);
            tiles.setPadding(dp(8), dp(20), dp(8), dp(20));
            card.addView(tiles);
        }
        for (String pkg : targets) {
            if (!Guard.isBuiltIn(this, pkg)) {
                continue;
            }
            boolean onList = list.contains(pkg);
            if (!columns) {
                View row = addRow(card, icon(pkg), label(pkg),
                        onList ? null : getString(R.string.not_on_list));
                ((TextView) row.findViewById(R.id.row_subtitle))
                        .setTextColor(getResources().getColor(R.color.bad));
                continue;
            }
            View tile = getLayoutInflater().inflate(R.layout.app_tile, tiles, false);
            ((ImageView) tile.findViewById(R.id.tile_icon)).setImageDrawable(icon(pkg));
            ((TextView) tile.findViewById(R.id.tile_name)).setText(label(pkg));
            tile.findViewById(R.id.tile_problem).setVisibility(onList ? View.GONE : View.VISIBLE);
            tiles.addView(tile);
        }
    }

    private void renderApps(Set<String> targets, Set<String> list) {
        ViewGroup apps = (ViewGroup) findViewById(R.id.apps);
        apps.removeAllViews();
        for (final String pkg : targets) {
            if (Guard.isBuiltIn(this, pkg)) {
                continue;
            }
            boolean onList = list.contains(pkg);
            final String label = label(pkg);
            View row = addRow(apps, icon(pkg), label, getString(
                    onList ? R.string.on_list : R.string.not_on_list));
            if (!onList) {
                ((TextView) row.findViewById(R.id.row_subtitle))
                        .setTextColor(getResources().getColor(R.color.bad));
            }
            ImageButton remove = (ImageButton) row.findViewById(R.id.row_action);
            remove.setVisibility(View.VISIBLE);
            remove.setImageResource(R.drawable.ic_close);
            remove.setContentDescription(getString(R.string.remove_app, label));
            remove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    remove(pkg, label);
                }
            });
        }
        View add = addRow(apps, glyph(R.drawable.ic_add, R.color.accent), getString(R.string.add_app),
                getString(R.string.add_app_hint));
        ((TextView) add.findViewById(R.id.row_title)).setTextColor(getResources().getColor(R.color.accent));
        makeTappable(add, 0, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, PickerActivity.class));
            }
        });
    }

    private void remove(String pkg, String label) {
        Set<String> one = new LinkedHashSet<String>();
        one.add(pkg);
        String result = Guard.remove(this, one);
        int message = Guard.failed(result) ? R.string.remove_failed
                : Guard.currentList(this).contains(pkg) ? R.string.removed_but_kept
                : R.string.removed_app;
        toast(getString(message, label));
        render();
    }

    private static final class Permission {
        final int icon;
        final int title;
        final int why;
        final boolean required;
        final boolean done;
        final int state;
        final Intent screen;

        Permission(int icon, int title, int why, boolean required, boolean done, int state, Intent screen) {
            this.icon = icon;
            this.title = title;
            this.why = why;
            this.required = required;
            this.done = done;
            this.state = state;
            this.screen = screen;
        }
    }

    private List<Permission> permissions(
            boolean canWrite, boolean alerts, boolean guardShown, boolean battery, boolean autostart) {
        List<Permission> all = new ArrayList<Permission>();
        if (Build.VERSION.SDK_INT >= 23) {
            all.add(new Permission(R.drawable.ic_system_settings, R.string.permission_write,
                    R.string.permission_write_why, true, canWrite,
                    canWrite ? R.string.state_allowed : R.string.state_not_allowed,
                    SetupScreens.writeSettings(this)));
        }
        all.add(new Permission(R.drawable.ic_battery, R.string.permission_battery,
                R.string.permission_battery_why, true, battery,
                battery ? R.string.state_no_restrictions : R.string.state_set_no_restrictions,
                SetupScreens.battery(this)));
        all.add(new Permission(R.drawable.ic_autostart, R.string.permission_autostart,
                R.string.permission_autostart_why, true, autostart,
                autostart ? R.string.state_on : R.string.state_turn_on, SetupScreens.autostart()));
        all.add(new Permission(R.drawable.ic_alerts, R.string.permission_alerts,
                R.string.permission_alerts_why, false, alerts,
                alerts ? R.string.state_allowed : R.string.state_not_allowed,
                SetupScreens.notifications(this)));
        if (Build.VERSION.SDK_INT >= 26) {
            all.add(new Permission(R.drawable.ic_notification, R.string.permission_guard,
                    R.string.permission_guard_why, false, true,
                    guardShown ? R.string.state_shown : R.string.state_hidden,
                    SetupScreens.guardNotification(this)));
        }
        return all;
    }

    /** Whether the always-on notification's own channel is on. */
    private boolean isGuardNotificationOn() {
        if (Build.VERSION.SDK_INT < 26) {
            return true;
        }
        NotificationChannel channel = ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                .getNotificationChannel(GuardService.CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private void renderPermissions(List<Permission> all, boolean open) {
        int missing = 0;
        for (Permission p : all) {
            if (p.required && !p.done) {
                missing++;
            }
        }
        View header = findViewById(R.id.permissions_header);
        fillRow(header, missing == 0 ? glyph(R.drawable.ic_permissions, R.color.text_secondary)
                        : glyph(R.drawable.ic_bad, R.color.bad),
                getString(R.string.permissions),
                missing == 0 ? getString(R.string.permissions_done)
                        : getResources().getQuantityString(R.plurals.permissions_missing, missing, missing));
        showOpen(header, open);
        ViewGroup parent = (ViewGroup) findViewById(R.id.permissions_body);
        parent.setVisibility(open ? View.VISIBLE : View.GONE);
        parent.removeAllViews();
        if (!open) {
            return;
        }
        // Anything required and missing goes first.
        for (int pass = 0; pass < 2; pass++) {
            for (Permission p : all) {
                if ((p.required && !p.done) == (pass == 0)) {
                    addPermission(parent, p);
                }
            }
        }
        TextView note = new TextView(this);
        note.setText(R.string.permissions_note);
        note.setTextColor(getResources().getColor(R.color.text_secondary));
        note.setTextSize(14);
        int side = dp(24);
        note.setPadding(side, dp(8), side, dp(20));
        parent.addView(note);
    }

    private void addPermission(ViewGroup parent, final Permission p) {
        boolean problem = p.required && !p.done;
        View row = addRow(parent, glyph(p.icon, problem ? R.color.bad : R.color.text_secondary),
                getString(p.title), getString(p.why));
        TextView state = (TextView) row.findViewById(R.id.row_state);
        state.setVisibility(View.VISIBLE);
        state.setText(getString(R.string.permission_state,
                getString(p.required ? R.string.required : R.string.optional), getString(p.state)));
        if (problem) {
            state.setTextColor(getResources().getColor(R.color.bad));
        }
        makeTappable(row, R.drawable.ic_open, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPermission(p);
            }
        });
    }

    private void openPermission(Permission p) {
        SetupScreens.openFirst(this, p.screen, SetupScreens.appInfo(this));
    }

    private void renderDetails(String details) {
        View header = findViewById(R.id.details_header);
        showOpen(header, detailsOpen);
        View body = findViewById(R.id.details_body);
        body.setVisibility(detailsOpen ? View.VISIBLE : View.GONE);
        setTextIfChanged(body, R.id.details_text, details);
    }

    private static void setTextIfChanged(View parent, int id, String text) {
        TextView view = (TextView) parent.findViewById(id);
        if (!text.contentEquals(view.getText())) {
            view.setText(text);
        }
    }

    private View addRow(ViewGroup parent, Drawable icon, String title, String subtitle) {
        View row = getLayoutInflater().inflate(R.layout.row, parent, false);
        fillRow(row, icon, title, subtitle);
        parent.addView(row);
        return row;
    }

    private static void fillRow(View row, Drawable icon, String title, String subtitle) {
        ((ImageView) row.findViewById(R.id.row_icon)).setImageDrawable(icon);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        TextView second = (TextView) row.findViewById(R.id.row_subtitle);
        second.setText(subtitle);
        second.setVisibility(subtitle == null ? View.GONE : View.VISIBLE);
    }

    /** Makes the whole row one button. The trailing icon, if any, is only a hint. */
    private void makeTappable(View row, int hintIcon, View.OnClickListener onClick) {
        row.setBackgroundResource(R.drawable.row_background);
        row.setOnClickListener(onClick);
        if (hintIcon != 0) {
            ImageButton hint = (ImageButton) row.findViewById(R.id.row_action);
            hint.setVisibility(View.VISIBLE);
            hint.setImageResource(hintIcon);
            hint.setBackground(null);
            hint.setClickable(false);
            hint.setFocusable(false);
            hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    /** Points the chevron and tells screen readers whether the section is open. */
    private void showOpen(View header, boolean open) {
        ((ImageButton) header.findViewById(R.id.row_action))
                .setImageResource(open ? R.drawable.ic_collapse : R.drawable.ic_expand);
        if (Build.VERSION.SDK_INT >= 30) {
            header.setStateDescription(getString(open ? R.string.expanded : R.string.collapsed));
        }
    }

    private Drawable glyph(int icon, int color) {
        Drawable d = getDrawable(icon).mutate();
        d.setTint(getResources().getColor(color));
        return d;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String label(String pkg) {
        PackageManager pm = getPackageManager();
        try {
            return pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private Drawable icon(String pkg) {
        PackageManager pm = getPackageManager();
        try {
            return pm.getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return pm.getDefaultActivityIcon();
        }
    }

    private String details(Set<String> list) {
        SharedPreferences p = Guard.prefs(this);
        return getString(R.string.last_check, lastCheck()) + "\n"
                + getString(R.string.repairs, p.getInt("fix_count", 0)) + "\n\n"
                + getString(R.string.full_list) + "\n"
                + (list.isEmpty() ? getString(R.string.empty_list) : Guard.join(list).replace(", ", "\n"));
    }

    /** Just the time if it was today, otherwise the date. */
    private String lastCheckShort() {
        long t = Guard.prefs(this).getLong("last_time", 0);
        return t == 0 ? getString(R.string.never) : DateUtils.formatSameDayTime(
                t, System.currentTimeMillis(), DateFormat.MEDIUM, DateFormat.SHORT).toString();
    }

    private String lastCheck() {
        long t = Guard.prefs(this).getLong("last_time", 0);
        return t == 0 ? getString(R.string.never) : DateFormat.getDateTimeInstance().format(new Date(t));
    }

    /** Plain-text report for bug reports. Kept in English whatever the phone's language. */
    private String report() {
        SharedPreferences p = Guard.prefs(this);
        Set<String> list = Guard.currentList(this);
        String version = "?";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
            // Can't happen for our own package.
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Thaw ").append(version).append('\n')
                .append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" (").append(Build.DEVICE).append(")\n")
                .append("ROM: ").append(Build.VERSION.INCREMENTAL)
                .append(", Android ").append(Build.VERSION.RELEASE).append('\n')
                .append("Last check: ").append(lastCheck())
                .append(" (").append(p.getString("last_why", "-")).append(") -> ")
                .append(p.getString("last_result", "-")).append('\n')
                .append("Repairs: ").append(p.getInt("fix_count", 0)).append('\n');
        for (String pkg : Guard.targets(this)) {
            sb.append(list.contains(pkg) ? "[on list] " : "[MISSING] ").append(pkg).append('\n');
        }
        return sb.append("Full list: ").append(Guard.join(list)).toString();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
