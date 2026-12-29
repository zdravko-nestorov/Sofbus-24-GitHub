package bg.znestorov.sofbus24.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.widget.RemoteViews;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.LanguageChange;

/**
 * A home screen widget with the next arrivals at one station. It is updated by the system on
 * every 30 minutes and when the user taps on the refresh button. While the screen is on, the
 * minutes are counted down without internet and the old arrivals are loaded again.
 */
public class ArrivalsWidget extends AppWidgetProvider {

    static final String ACTION_TICK = "bg.znestorov.sofbus24.widget.TICK";
    private static final String ACTION_REFRESH = "bg.znestorov.sofbus24.widget.REFRESH";
    /**
     * Android delays the alarms with up to 75%, so the minutes are right after at most a minute
     */
    private static final long TICK_MS = TimeUnit.SECONDS.toMillis(34);
    /**
     * Android stops the application if a background broadcast takes 60 seconds. Android 15+ stops
     * also its internet soon after the end of the broadcast, so do not hurry if the site is slow.
     */
    private static final long BROADCAST_MS = TimeUnit.SECONDS.toMillis(30);
    /**
     * The widgets that wait for the site, which may be slow, and the number of their updates. It
     * is also the lock for the settings.
     */
    private static final Map<Integer, Integer> UPDATING = new ConcurrentHashMap<>();

    /**
     * Get the saved {@link ArrivalsWidgetData} of all widgets. The keys are the ids of the widgets.
     */
    static SharedPreferences getSettings(Context context) {
        return context.getSharedPreferences("arrivals_widget", Context.MODE_PRIVATE);
    }

    static void save(Context context, int widgetId, ArrivalsWidgetData data) {
        synchronized (UPDATING) {
            getSettings(context).edit().putString(String.valueOf(widgetId), data.toJson()).apply();
        }
    }

    static Intent createUpdateIntent(Context context, int widgetId) {
        return new Intent(context, ArrivalsWidget.class)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{widgetId});
    }

    /**
     * The intent of the refresh button
     */
    static Intent createRefreshIntent(Context context, int widgetId) {
        return createUpdateIntent(context, widgetId).setAction(ACTION_REFRESH);
    }

    /**
     * Get a context with the language that is chosen in the application. It may differ from the
     * system one.
     */
    static Context createLocalizedContext(Context context) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocale(new Locale(LanguageChange.getUserLocale(context)));
        return context.createConfigurationContext(configuration);
    }

    /**
     * Update all widgets, if they depend on the changed setting of the application
     */
    public static void onSettingChanged(Context context, String key) {
        boolean isLanguage = Constants.PREFERENCE_KEY_APP_LANGUAGE.equals(key);
        boolean isTimeType = Constants.PREFERENCE_KEY_TIME_TYPE.equals(key);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);

        // It is null on the devices without widgets
        if (manager == null || !isLanguage && !isTimeType) {
            return;
        }

        for (int widgetId : manager.getAppWidgetIds(new ComponentName(context, ArrivalsWidget.class))) {
            if (isLanguage) {
                // The names of the stations are saved in the old language
                context.sendBroadcast(createUpdateIntent(context, widgetId));
            } else {
                draw(context, manager, widgetId);
            }
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (ACTION_TICK.equals(intent.getAction())) {
            int widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
            // Nobody sees the widget while the screen is off
            if (((PowerManager) context.getSystemService(Context.POWER_SERVICE)).isInteractive()) {
                draw(context, manager, widgetId);
            } else if (getSettings(context).contains(String.valueOf(widgetId))) {
                scheduleTick(context, widgetId, TICK_MS);
            }
        } else if (ACTION_REFRESH.equals(intent.getAction())
                && (intent.getFlags() & Intent.FLAG_RECEIVER_FOREGROUND) != 0) {
            // The tap on the button sends a foreground broadcast, which may take only 10 seconds.
            // The site may be slower, so send a background one
            context.sendBroadcast(intent.setFlags(0));
        } else if (ACTION_REFRESH.equals(intent.getAction())) {
            updateInBackground(context, manager,
                    intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS), true);
        } else {
            super.onReceive(context, intent);
        }
    }

    /**
     * Draw the widget again after some time. This type of alarm doesn't wake the device. If its
     * time comes while the device sleeps, it is received when the screen is turned on.
     */
    private static void scheduleTick(Context context, int widgetId, long delay) {
        PendingIntent tick = PendingIntent.getBroadcast(context, widgetId,
                new Intent(context, ArrivalsWidget.class).setAction(ACTION_TICK)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE)).set(
                AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delay, tick);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        // The time for an update is limited and the site may be slow, so update them separately
        if (widgetIds.length > 1) {
            for (int widgetId : widgetIds) {
                context.sendBroadcast(createUpdateIntent(context, widgetId));
            }
            return;
        }

        updateInBackground(context, manager, widgetIds, false);
    }

    private void updateInBackground(Context context, AppWidgetManager manager, int[] widgetIds,
                                    boolean isUserRefresh) {
        PendingResult pendingResult = goAsync();
        Thread update = new Thread(() -> {
            for (int widgetId : widgetIds) {
                countUpdates(widgetId, 1);
                try {
                    update(context, manager, widgetId, isUserRefresh);
                } finally {
                    countUpdates(widgetId, -1);
                }
            }
        });
        update.start();

        // If the site is too slow, the update continues after the end of the broadcast
        new Thread(() -> {
            try {
                update.join(BROADCAST_MS);
            } catch (InterruptedException e) {
                // Nobody interrupts this thread
            } finally {
                pendingResult.finish();
            }
        }).start();
    }

    private static void countUpdates(int widgetId, int change) {
        synchronized (UPDATING) {
            Integer count = UPDATING.get(widgetId);
            int newCount = (count == null ? 0 : count) + change;
            if (newCount == 0) {
                UPDATING.remove(widgetId);
            } else {
                UPDATING.put(widgetId, newCount);
            }
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int widgetId,
                                          Bundle options) {
        draw(context, manager, widgetId);
    }

    @Override
    public void onDeleted(Context context, int[] widgetIds) {
        synchronized (UPDATING) {
            SharedPreferences.Editor editor = getSettings(context).edit();
            for (int widgetId : widgetIds) {
                editor.remove(String.valueOf(widgetId));
            }
            editor.apply();
        }
    }

    private static void update(Context context, AppWidgetManager manager, int widgetId,
                               boolean isUserRefresh) {
        String key = String.valueOf(widgetId);
        String json = getSettings(context).getString(key, null);

        // The widget may be updated before the station is chosen
        if (json == null) {
            return;
        }

        long startedAt = System.currentTimeMillis();
        ArrivalsWidgetData data = ArrivalsWidgetData.fromJson(json);
        data.load(createLocalizedContext(context), isUserRefresh);

        synchronized (UPDATING) {
            // The widget may be deleted, changed or updated meanwhile. The user waits for the
            // refresh, so it is ignored only if there is already something newer
            String newJson = getSettings(context).getString(key, null);
            if (newJson == null || !newJson.equals(json)
                    && !(isUserRefresh && data.canReplace(ArrivalsWidgetData.fromJson(newJson), startedAt))) {
                return;
            }
            save(context, widgetId, data);
        }
        draw(context, manager, widgetId);
    }

    /**
     * Draw the last loaded arrivals and load new ones if they are old
     */
    private static void draw(Context context, AppWidgetManager manager, int widgetId) {
        String json = getSettings(context).getString(String.valueOf(widgetId), null);
        ArrivalsWidgetData data = json == null ? null : ArrivalsWidgetData.fromJson(json);

        // The arrivals are still not loaded
        if (data == null || data.updatedAt == 0) {
            return;
        }

        long now = System.currentTimeMillis();
        long maxAge = data.getMaxAge(now);
        // A message has no minutes for counting down
        scheduleTick(context, widgetId, data.message == null ? Math.min(TICK_MS, maxAge) : maxAge);

        Context localizedContext = createLocalizedContext(context);
        Bundle options = manager.getAppWidgetOptions(widgetId);
        ArrivalsWidgetRenderer portrait = new ArrivalsWidgetRenderer(localizedContext, data, options, true);
        ArrivalsWidgetRenderer landscape = new ArrivalsWidgetRenderer(localizedContext, data, options, false);
        // If all vehicles have left, wait for the new ones
        if (data.message != null || !portrait.isEmpty()) {
            manager.updateAppWidget(widgetId, new RemoteViews(
                    landscape.createViews(widgetId), portrait.createViews(widgetId)));
        }
        if (data.isOld(now) && !UPDATING.containsKey(widgetId)) {
            context.sendBroadcast(createUpdateIntent(context, widgetId));
        }
    }

}
