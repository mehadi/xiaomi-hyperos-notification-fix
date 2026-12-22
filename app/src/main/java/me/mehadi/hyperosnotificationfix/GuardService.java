package me.mehadi.hyperosnotificationfix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.ArrayDeque;

/**
 * Watches MILLET_NO_RESTRICT_APP and repairs it the moment PowerKeeper rewrites it.
 * Runs as a minimal foreground service so the process stays alive to observe changes.
 */
public class GuardService extends Service {
    /** The always-on notification. Users can turn this channel off without stopping the guard. */
    static final String CHANNEL = "guard";
    private static final String ALERT_CHANNEL = "alerts";
    private static final int ALERT_ID = 2;

    /** Waits before retrying a failed repair; the last one repeats. */
    private static final long[] RETRY_MS = {1000, 5000, 30000, 300000};
    /** Failed repairs in a row before alerting, so a one-off clash stays quiet. */
    private static final int ALERT_AFTER = 3;
    /** If the list needs this many repairs within a minute, pause before the next one. */
    private static final int BURST_LIMIT = 10;
    private static final long BURST_WINDOW_MS = 60000;
    private static final long BURST_PAUSE_MS = 10000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Long> recentWrites = new ArrayDeque<Long>();
    private final Runnable recheck = new Runnable() {
        @Override
        public void run() {
            check("retry");
        }
    };
    private long pausedUntil;
    private int failures;
    private ContentObserver observer;

    static void start(Context c, String why) {
        Intent i = new Intent(c, GuardService.class).putExtra("why", why);
        if (Build.VERSION.SDK_INT >= 26) {
            c.startForegroundService(i);
        } else {
            c.startService(i);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        goForeground();
        observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                check("list changed");
            }
        };
        getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Guard.KEY), false, observer);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String why = intent != null ? intent.getStringExtra("why") : null;
        check(why != null ? why : "service restart");
        return START_STICKY;
    }

    /**
     * Repairs the list at once in the normal case. Retries failures with growing waits, and
     * pauses briefly if something keeps rewriting the list so the two don't loop non-stop.
     */
    private void check(String why) {
        long now = SystemClock.elapsedRealtime();
        if (now < pausedUntil) {
            return; // recheck is already scheduled for the end of the pause
        }
        handler.removeCallbacks(recheck);

        String result = Guard.ensure(this, why);
        long delay = 0;
        if (Guard.failed(result)) {
            delay = RETRY_MS[Math.min(failures, RETRY_MS.length - 1)];
            failures++;
            if (failures >= ALERT_AFTER) {
                showAlert(result);
            }
        } else {
            failures = 0;
            notifications().cancel(ALERT_ID);
        }

        if (!Guard.ALREADY_PRESENT.equals(result)) {
            recentWrites.add(now);
            while (now - recentWrites.peek() > BURST_WINDOW_MS) {
                recentWrites.remove();
            }
            if (recentWrites.size() >= BURST_LIMIT) {
                recentWrites.clear();
                pausedUntil = now + BURST_PAUSE_MS;
                delay = BURST_PAUSE_MS;
            }
        }
        if (delay > 0) {
            handler.postDelayed(recheck, delay);
        }
    }

    private void showAlert(String result) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            notifications().createNotificationChannel(new NotificationChannel(
                    ALERT_CHANNEL, "Repair failures", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(this, ALERT_CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        int flags = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        b.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Notifications may be delayed")
                .setContentText("Thaw couldn't repair the exemption list")
                .setStyle(new Notification.BigTextStyle().bigText(
                        "Thaw couldn't repair the exemption list and will keep trying.\n" + result))
                .setContentIntent(PendingIntent.getActivity(
                        this, 0, new Intent(this, MainActivity.class), flags))
                .setOnlyAlertOnce(true);
        notifications().notify(ALERT_ID, b.build());
    }

    private NotificationManager notifications() {
        return (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(recheck);
        if (observer != null) {
            getContentResolver().unregisterContentObserver(observer);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void goForeground() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "Background guard", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            notifications().createNotificationChannel(ch);
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this).setPriority(Notification.PRIORITY_MIN);
        }
        b.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Thaw is keeping notifications alive")
                .setOngoing(true);
        if (Build.VERSION.SDK_INT >= 31) {
            // Android otherwise waits 10 seconds to show this. If the user turns the channel off
            // before it was ever shown, Android turns it back on at the next start.
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        startForeground(1, b.build());
    }
}
