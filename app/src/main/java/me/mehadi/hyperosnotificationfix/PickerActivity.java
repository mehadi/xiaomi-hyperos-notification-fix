package me.mehadi.hyperosnotificationfix;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Picks an app to protect. Shows apps from the home screen first; searching covers every
 * installed package. A full package name can also be typed, because HyperOS may hide
 * the list of installed apps.
 */
public class PickerActivity extends Activity {
    private static final class App {
        final String pkg;
        final String label;
        final boolean launchable;
        final ApplicationInfo info; // null for a typed package name

        App(String pkg, String label, boolean launchable, ApplicationInfo info) {
            this.pkg = pkg;
            this.label = label;
            this.launchable = launchable;
            this.info = info;
        }
    }

    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private final LruCache<String, Drawable> icons = new LruCache<String, Drawable>(100);
    private final Adapter adapter = new Adapter();
    private List<App> all; // null while loading
    private List<App> visible = new ArrayList<App>();
    private Set<String> onList;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        Appearance.apply(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_picker);
        onList = Guard.currentList(this);

        findViewById(R.id.back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        ((EditText) findViewById(R.id.search)).addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                filter();
            }
        });
        ListView list = (ListView) findViewById(R.id.list);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                add(visible.get(position));
            }
        });

        background.execute(new Runnable() {
            @Override
            public void run() {
                final List<App> loaded = load();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        all = loaded;
                        findViewById(R.id.progress).setVisibility(View.GONE);
                        filter();
                    }
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        background.shutdownNow();
        super.onDestroy();
    }

    /** Every installed package that isn't protected yet, sorted by name. */
    private List<App> load() {
        PackageManager pm = getPackageManager();
        Set<String> launchable = new HashSet<String>();
        for (ResolveInfo r : pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            launchable.add(r.activityInfo.packageName);
        }
        Set<String> targets = Guard.targets(this);
        List<App> apps = new ArrayList<App>();
        for (ApplicationInfo info : pm.getInstalledApplications(0)) {
            if (!targets.contains(info.packageName)) {
                apps.add(new App(info.packageName, info.loadLabel(pm).toString(),
                        launchable.contains(info.packageName), info));
            }
        }
        final Collator collator = Collator.getInstance();
        Collections.sort(apps, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                int byLabel = collator.compare(a.label, b.label);
                return byLabel != 0 ? byLabel : a.pkg.compareTo(b.pkg);
            }
        });
        return apps;
    }

    private void filter() {
        if (all == null) {
            return;
        }
        String typed = ((EditText) findViewById(R.id.search)).getText().toString().trim();
        String query = typed.toLowerCase(Locale.getDefault());
        List<App> matches = new ArrayList<App>();
        boolean exact = Guard.targets(this).contains(typed);
        for (App app : all) {
            exact |= app.pkg.equals(typed);
            if (query.isEmpty() ? app.launchable
                    : app.label.toLowerCase(Locale.getDefault()).contains(query)
                    || app.pkg.toLowerCase(Locale.ROOT).contains(query)) {
                matches.add(app);
            }
        }
        if (!exact && typed.matches("[A-Za-z]\\w*(\\.[A-Za-z]\\w*)+")) {
            matches.add(new App(typed, typed, false, null));
        }
        visible = matches;
        adapter.notifyDataSetChanged();
        findViewById(R.id.empty).setVisibility(matches.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void add(App app) {
        Set<String> one = new LinkedHashSet<String>();
        one.add(app.pkg);
        String result = Guard.add(this, one);
        GuardService.start(this, "app added"); // retries if the write failed
        Toast.makeText(this, getString(
                Guard.failed(result) ? R.string.add_failed : R.string.added_app, app.label),
                Toast.LENGTH_LONG).show();
        finish();
    }

    private void showIcon(final ImageView view, final App app) {
        view.setTag(app.pkg);
        Drawable cached = icons.get(app.pkg);
        view.setImageDrawable(cached);
        if (cached != null) {
            return;
        }
        if (app.info == null) {
            view.setImageDrawable(getPackageManager().getDefaultActivityIcon());
            return;
        }
        background.execute(new Runnable() {
            @Override
            public void run() {
                final Drawable icon = app.info.loadIcon(getPackageManager());
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        icons.put(app.pkg, icon);
                        if (app.pkg.equals(view.getTag())) {
                            view.setImageDrawable(icon);
                        }
                    }
                });
            }
        });
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return visible.size();
        }

        @Override
        public App getItem(int position) {
            return visible.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View reuse, ViewGroup parent) {
            View row = reuse != null ? reuse : getLayoutInflater().inflate(R.layout.row, parent, false);
            // Only a hint: the whole row is the button, so the icon must not take taps or focus.
            ImageButton add = (ImageButton) row.findViewById(R.id.row_action);
            add.setVisibility(View.VISIBLE);
            add.setImageResource(R.drawable.ic_add);
            add.setBackground(null);
            add.setClickable(false);
            add.setFocusable(false);
            add.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            App app = getItem(position);
            ((TextView) row.findViewById(R.id.row_title)).setText(app.label);
            ((TextView) row.findViewById(R.id.row_subtitle)).setText(
                    app.info == null ? getString(R.string.picker_add_package)
                            : onList.contains(app.pkg) ? getString(R.string.picker_on_list) : app.pkg);
            showIcon((ImageView) row.findViewById(R.id.row_icon), app);
            return row;
        }
    }
}
