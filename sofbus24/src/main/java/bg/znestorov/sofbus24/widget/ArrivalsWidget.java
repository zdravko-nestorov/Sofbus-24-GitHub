package bg.znestorov.sofbus24.widget;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.LanguageChange;

/**
 * A home screen widget with the next arrivals at one station. While the phone is used (the
 * screen is on and unlocked), the minutes are counted down without internet and the old arrivals
 * are loaded again. The times are in {@link ArrivalsWidgetData}. They are shorter for an hour in
 * the live mode of {@link ArrivalsWidgetLive}. Otherwise nothing is loaded.
 * <p>
 * The arrivals are loaded in another thread, so the saved data is changed and drawn only with the
 * lock of this class. It is never held during a load, so nobody waits for the network and the lock
 * of the database is never taken together with it.
 */
public class ArrivalsWidget extends AppWidgetProvider {

    private static final String ACTION_TICK = "bg.znestorov.sofbus24.widget.TICK";
    private static final String ACTION_LOAD = "bg.znestorov.sofbus24.widget.LOAD";
    private static final String ACTION_WAIT = "bg.znestorov.sofbus24.widget.WAIT";
    private static final String ACTION_SCREEN_OFF = "bg.znestorov.sofbus24.widget.SCREEN_OFF";
    private static final String ACTION_SCREEN_ON = "bg.znestorov.sofbus24.widget.SCREEN_ON";
    private static final String ACTION_REFRESH = "bg.znestorov.sofbus24.widget.REFRESH";
    private static final String ACTION_LIVE_ON = "bg.znestorov.sofbus24.widget.LIVE_ON";
    private static final String ACTION_LIVE_OFF = "bg.znestorov.sofbus24.widget.LIVE_OFF";
    /**
     * If the user asked for the load, so it is always done and an error is shown
     */
    private static final String EXTRA_IS_USER_REFRESH = "IS USER REFRESH";
    /**
     * The arrivals that are older than this are loaded, even if it is not yet time for them
     */
    private static final String EXTRA_MAX_AGE = "MAX AGE";
    /**
     * If the phone was not used when this check was planned
     */
    private static final String EXTRA_WAS_NOT_USED = "WAS NOT USED";
    /**
     * The values of the oldest arrivals that are not loaded before their time
     */
    private static final long ANY_AGE = Long.MAX_VALUE;
    private static final long NO_LOAD = -1;
    /**
     * After an unlock the user looks at the widget, so older arrivals are loaded at once
     */
    private static final long UNLOCK_MAX_AGE_MS = TimeUnit.MINUTES.toMillis(1);
    private static final long MINUTE_MS = TimeUnit.MINUTES.toMillis(1);
    /**
     * Android delays the alarms with up to 75%, so the minutes are right after at most a minute
     */
    private static final long TICK_MS = TimeUnit.SECONDS.toMillis(34);
    /**
     * The shortest time of an alarm. It is also the time to the next check while the screen is on,
     * but the phone is still locked.
     */
    private static final long MIN_TICK_MS = TimeUnit.SECONDS.toMillis(5);
    /**
     * The time to the next check, when the lock screen is shown for more than a minute
     */
    private static final long LONG_LOCK_TICK_MS = TimeUnit.SECONDS.toMillis(20);
    /**
     * After a longer time without a check the screen was off, because Android holds the checks then. It is
     * longer than {@link #LONG_LOCK_TICK_MS} with the longest delay.
     */
    private static final long LOCK_GAP_MS = TimeUnit.SECONDS.toMillis(40);
    /**
     * Android delays only the alarms that are later than this
     */
    private static final long EXACT_ALARM_MS = TimeUnit.SECONDS.toMillis(10);
    /**
     * The time to the next check while the screen is off. If the device sleeps, the check is right
     * after the screen is turned on. Music or navigation may keep it awake, so Android should not
     * delay this alarm.
     */
    private static final long SCREEN_OFF_TICK_MS = TimeUnit.SECONDS.toMillis(9);
    /**
     * How long a message waits for the screen. It ends after the time of the next check. Android holds that one
     * until the screen is turned on, so there is always one of the two.
     */
    private static final long SCREEN_LIMIT_MS = SCREEN_OFF_TICK_MS + 500;
    private static final long SCREEN_CHECK_MS = TimeUnit.SECONDS.toMillis(1);
    /**
     * How long a check waits for the unlock. It ends before the next check.
     */
    private static final long UNLOCK_LIMIT_MS = 4500;
    private static final long UNLOCK_CHECK_MS = 200;
    /**
     * Around the unlock Android may say that the phone is unlocked, and some milliseconds later again that it is
     * locked. So the first answer is true for this time.
     */
    private static final long UNLOCK_ANSWER_MS = TimeUnit.SECONDS.toMillis(1);
    /**
     * A second tap on the refresh button is ignored for this time
     */
    private static final long TAP_LIMIT_MS = TimeUnit.SECONDS.toMillis(5);
    /**
     * The taps during a load may wait for its end, so they are received right after it
     */
    private static final long WAITING_TAP_LIMIT_MS = TimeUnit.SECONDS.toMillis(1);

    /**
     * Android gives the messages one by one, so this is the longest time that a widget waits because
     * of the load of another one. After 5 seconds some versions make the next messages wait more.
     */
    private static final long MESSAGE_LIMIT_MS = TimeUnit.SECONDS.toMillis(3);

    /**
     * The last load of each widget until its end. The same widget is never loaded twice at once.
     */
    private static final Map<Integer, Thread> LOADS = new ConcurrentHashMap<>();
    /**
     * The time until which the taps on each widget are ignored
     */
    private static final Map<Integer, Long> IGNORED_TAPS = new ConcurrentHashMap<>();
    /**
     * Receives that the phone is unlocked and that the screensaver is started or stopped. The
     * manifest can't be used for them on Android 8+.
     */
    private static BroadcastReceiver unlockReceiver;
    /**
     * The first and the last check with the screen on, while the phone is not used. The last one is 0 if there
     * are none.
     */
    private static volatile long checksStartedAt;
    private static volatile long lastCheckAt;
    /**
     * If there is already a message that waits for the screen. It is one for all widgets.
     */
    private static volatile boolean isWaitingForScreen;
    /**
     * When Android has last said that the phone is unlocked, or 0 if the screen was off after that
     */
    private static volatile long unlockedAt;
    /**
     * If the screensaver is on. The screen is on and may be unlocked, but nobody sees the widget.
     * Android can't be asked for it, so a new process doesn't know it until the next message.
     */
    private static volatile boolean isScreensaverOn;

    /**
     * Get the saved {@link ArrivalsWidgetData} of all widgets. The keys are the ids of the widgets.
     */
    static SharedPreferences getSettings(Context context) {
        return context.getSharedPreferences("arrivals_widget", Context.MODE_PRIVATE);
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
        return createIntent(context, ACTION_REFRESH, widgetId);
    }

    /**
     * The intent of the sign of the live mode
     */
    static Intent createLiveIntent(Context context, int widgetId, boolean isLive) {
        return createIntent(context, isLive ? ACTION_LIVE_ON : ACTION_LIVE_OFF, widgetId);
    }

    private static Intent createIntent(Context context, String action, int widgetId) {
        return new Intent(context, ArrivalsWidget.class).setAction(action)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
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
     *
     * @param setting the key of the setting or null if all of them are changed
     */
    public static void onSettingChanged(Context context, String setting) {
        boolean isLanguage = setting == null || Constants.PREFERENCE_KEY_APP_LANGUAGE.equals(setting);
        boolean isTimeType = setting == null || Constants.PREFERENCE_KEY_TIME_TYPE.equals(setting);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);

        // It is null on the devices without widgets
        if (manager == null || !isLanguage && !isTimeType) {
            return;
        }

        for (int widgetId : getWidgetIds(context, manager)) {
            if (isLanguage) {
                loadOnNextDraw(context, widgetId);
            }
            draw(context, manager, widgetId);
        }
    }

    /**
     * Update all widgets after the application is started. Android removes the alarms and the
     * actions of the buttons when the application is stopped from the settings of the phone. The
     * update is after some seconds, so it doesn't slow the start.
     */
    public static void onApplicationStarted(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);

        // It is null on the devices without widgets
        if (manager == null) {
            return;
        }

        for (int widgetId : getWidgetIds(context, manager)) {
            scheduleTick(context, widgetId, MIN_TICK_MS);
        }
    }

    /**
     * Update all widgets after the settings of the application are restored from a file. Only a new
     * process reads them, and the application starts it after 3 seconds, so wait for it.
     */
    public static void onSettingsRestored(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);

        // It is null on the devices without widgets
        if (manager == null) {
            return;
        }

        for (int widgetId : getWidgetIds(context, manager)) {
            loadOnNextDraw(context, widgetId);
            scheduleTick(context, widgetId, MIN_TICK_MS);
        }
    }

    /**
     * Turn the live mode of a widget on or off and draw it. When it is turned on, the arrivals are
     * loaded at once, if they were not loaded a moment ago. When it is turned off, nothing is
     * loaded.
     */
    static void setLive(Context context, int widgetId, boolean isLive) {
        if (isLive) {
            ArrivalsWidgetLive.turnOn(context, widgetId);
        } else {
            ArrivalsWidgetLive.turnOff(context, widgetId);
        }
        draw(context, AppWidgetManager.getInstance(context), widgetId, isLive ? TAP_LIMIT_MS : NO_LOAD);
    }

    static synchronized void save(Context context, int widgetId, ArrivalsWidgetData data) {
        getSettings(context).edit().putString(String.valueOf(widgetId), data.toJson()).apply();
    }

    /**
     * Check if the widget is still on the home screen. It may be removed while its settings are open.
     */
    static boolean isAdded(Context context, int widgetId) {
        for (int addedId : getWidgetIds(context, AppWidgetManager.getInstance(context))) {
            if (addedId == widgetId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Save the loaded data, if the widget is not deleted or changed during the load
     *
     * @param json the data before the load
     */
    private static synchronized void saveLoaded(Context context, int widgetId, String json,
                                                ArrivalsWidgetData data) {
        if (json.equals(getSettings(context).getString(String.valueOf(widgetId), null))) {
            save(context, widgetId, data);
        }
    }

    /**
     * The names of the stations are saved in the old language, so they should be loaded again
     */
    private static synchronized void loadOnNextDraw(Context context, int widgetId) {
        String json = getSettings(context).getString(String.valueOf(widgetId), null);
        if (json != null) {
            ArrivalsWidgetData data = ArrivalsWidgetData.fromJson(json);
            data.checkedAt = 0;
            save(context, widgetId, data);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        registerUnlockReceiver(context);

        String action = intent.getAction();
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (ACTION_TICK.equals(action)) {
            int widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
            // Nobody sees the widget while the screen is off, but in the battery saver this alarm can be
            // the last one
            if (isScreenOn(context) && !isScreensaverOn || areAlarmsHeldBack(context)) {
                // On the lock screen too, so the minutes are right at the moment of the unlock. The
                // unlock may also be missed, if the process was stopped.
                // The unlock may come while the widget is drawn, so ask before that
                boolean isUsed = isPhoneUsed(context);
                draw(context, manager, widgetId,
                        intent.getBooleanExtra(EXTRA_WAS_NOT_USED, false) ? UNLOCK_MAX_AGE_MS : ANY_AGE);
                if (!isUsed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    waitForUnlock(context);
                }
            } else {
                scheduleCheck(context, widgetId);
            }
        } else if (ACTION_REFRESH.equals(action)) {
            int widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
            if (isSavingBattery(context)) {
                // The widget was drawn before the start of the battery saver. Now its arrow opens the arrivals.
                draw(context, manager, widgetId);
            } else if (!isTapIgnored(widgetId)) {
                sendLoad(context, widgetId, true, ANY_AGE);
            }
        } else if (ACTION_LIVE_ON.equals(action) || ACTION_LIVE_OFF.equals(action)) {
            setLive(context, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0),
                    ACTION_LIVE_ON.equals(action));
        } else if (ACTION_LOAD.equals(action)) {
            loadInBackground(context, manager, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0),
                    intent.getBooleanExtra(EXTRA_IS_USER_REFRESH, false),
                    intent.getLongExtra(EXTRA_MAX_AGE, ANY_AGE));
        } else if (ACTION_SCREEN_OFF.equals(action)) {
            waitForScreen(context);
        } else if (ACTION_SCREEN_ON.equals(action)) {
            drawAll(context, UNLOCK_MAX_AGE_MS);
            waitForUnlock(context);
        } else if (ACTION_WAIT.equals(action)) {
            waitForLoad(context, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0));
        } else {
            super.onReceive(context, intent);
        }
    }

    /**
     * Load the arrivals at once when the phone is unlocked or the screensaver is stopped, and draw the
     * widgets when the battery saver is turned on or off. The receiver lives as long as the process. If
     * it is stopped, the tick starts it when the screen is turned on. Android 14+ holds these messages
     * back, so see {@link #waitForUnlock} too.
     */
    private static synchronized void registerUnlockReceiver(Context context) {
        if (unlockReceiver == null) {
            unlockReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(intent.getAction())) {
                        // Android sends this before it gives the internet back, so the next tick loads
                        drawAll(context, NO_LOAD);
                        return;
                    }
                    isScreensaverOn = Intent.ACTION_DREAMING_STARTED.equals(intent.getAction());
                    drawAll(context, UNLOCK_MAX_AGE_MS);
                }
            };
            IntentFilter filter = new IntentFilter(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_DREAMING_STARTED);
            filter.addAction(Intent.ACTION_DREAMING_STOPPED);
            filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            context.getApplicationContext().registerReceiver(unlockReceiver, filter);
        }
    }

    /**
     * A check that finds the screen off a moment before it is turned on would miss the unlock, because the next
     * one is seconds later. Android 14+ doesn't tell a process that does nothing that the screen is on, so there is
     * a message until the next check. It only listens, and it doesn't keep the device awake as the one of
     * the alarm does. The messages of the screen wait for the end of this one, but the changes of the display don't.
     * <p>
     * The time of the handler stops while the device sleeps, and the time of the next check doesn't. This check
     * keeps the device awake until its turn comes, so after a sleep the message ends at the next look at the clock.
     */
    private void waitForScreen(Context context) {
        PendingResult pendingResult = goAsync();
        long end = SystemClock.elapsedRealtime() + SCREEN_LIMIT_MS;
        Handler handler = new Handler(Looper.getMainLooper());
        DisplayManager manager = (DisplayManager) context.getApplicationContext()
                .getSystemService(Context.DISPLAY_SERVICE);

        class ScreenListener implements DisplayManager.DisplayListener, Runnable {

            private boolean isEnded;

            @Override
            public void onDisplayAdded(int displayId) {
            }

            @Override
            public void onDisplayRemoved(int displayId) {
            }

            @Override
            public void onDisplayChanged(int displayId) {
                if (!isEnded && isScreenOn(context)) {
                    context.sendBroadcast(new Intent(context, ArrivalsWidget.class).setAction(ACTION_SCREEN_ON));
                    end();
                }
            }

            @Override
            public void run() {
                long left = end - SystemClock.elapsedRealtime();
                if (left > 0) {
                    handler.postDelayed(this, Math.min(left, SCREEN_CHECK_MS));
                } else {
                    end();
                }
            }

            private void end() {
                isEnded = true;
                isWaitingForScreen = false;
                handler.removeCallbacks(this);
                manager.unregisterDisplayListener(this);
                pendingResult.finish();
            }
        }

        ScreenListener listener = new ScreenListener();
        manager.registerDisplayListener(listener, handler);
        listener.run();
        // The screen may be turned on before the listener is ready
        listener.onDisplayChanged(Display.DEFAULT_DISPLAY);
    }

    /**
     * Load the old arrivals at once when the phone is unlocked. Android 14+ doesn't give the message
     * for the unlock to a process that does nothing, so ask for it while the lock screen is shown.
     * The next check goes on with it.
     */
    private void waitForUnlock(Context context) {
        PendingResult pendingResult = goAsync();
        Handler handler = new Handler(Looper.getMainLooper());
        long end = SystemClock.elapsedRealtime() + UNLOCK_LIMIT_MS;
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isPhoneUsed(context)) {
                    drawAll(context, UNLOCK_MAX_AGE_MS);
                } else if (isScreenOn(context) && SystemClock.elapsedRealtime() < end) {
                    handler.postDelayed(this, UNLOCK_CHECK_MS);
                    return;
                }
                pendingResult.finish();
            }
        }, UNLOCK_CHECK_MS);
    }

    /**
     * Draw all widgets. While the phone is not used, nothing is loaded.
     *
     * @param maxAge see {@link #draw(Context, AppWidgetManager, int, long)}
     */
    private static void drawAll(Context context, long maxAge) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int widgetId : getWidgetIds(context, manager)) {
            draw(context, manager, widgetId, maxAge);
        }
    }

    private static boolean isScreenOn(Context context) {
        return ((PowerManager) context.getSystemService(Context.POWER_SERVICE)).isInteractive();
    }

    private static boolean isPhoneUsed(Context context) {
        if (!isScreenOn(context)) {
            unlockedAt = 0;
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        if (!((KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE)).isKeyguardLocked()) {
            unlockedAt = now;
        }
        return !isScreensaverOn && unlockedAt != 0 && now - unlockedAt < UNLOCK_ANSWER_MS;
    }

    /**
     * Check if the battery saver of the phone is on. Then the widget has no internet, and from Android 9
     * its alarms come after the end of the saver. So it loads nothing by itself and shows hours, because
     * the minutes would soon be wrong. The same is true all the time if the user has restricted the battery
     * of the application.
     */
    static boolean isSavingBattery(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && ((ActivityManager)
                context.getApplicationContext().getSystemService(Context.ACTIVITY_SERVICE)).isBackgroundRestricted()) {
            return true;
        }
        PowerManager manager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return manager.isPowerSaveMode() && !manager.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    private static boolean areAlarmsHeldBack(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isSavingBattery(context);
    }

    private static int[] getWidgetIds(Context context, AppWidgetManager manager) {
        return manager.getAppWidgetIds(new ComponentName(context, ArrivalsWidget.class));
    }

    /**
     * Android delays the alarms after 10 or more seconds with up to 75%. Such an alarm is planned
     * earlier, and the next one is for the rest of the time.
     */
    static long getAlarmDelay(long time) {
        return time < EXACT_ALARM_MS ? time : time * 4 / 7;
    }

    /**
     * Draw the widget again after some time. This type of alarm doesn't wake the device. If its
     * time comes while the device sleeps, it is received when the screen is turned on.
     * <p>
     * The battery saver may start before its time. Android 12+ then still gives an alarm that is allowed
     * while the device is idle, so the widget is drawn once more. The older versions delay every such
     * alarm after the last one, also when there is no saver. During the saver the usual alarm is better,
     * because it comes right after its end.
     */
    private static void scheduleTick(Context context, int widgetId, long delay) {
        scheduleTick(context, widgetId, delay, false);
    }

    private static void scheduleTick(Context context, int widgetId, long delay, boolean wasNotUsed) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        long time = SystemClock.elapsedRealtime() + delay;
        PendingIntent tick = createTick(context, widgetId, wasNotUsed);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isSavingBattery(context)) {
            manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, time, tick);
        } else {
            manager.set(AlarmManager.ELAPSED_REALTIME, time, tick);
        }
    }

    /**
     * Check later if the phone is used. The unlock is usually soon after the screen is turned on, so the
     * checks are quick only in the first minute. The lock screen or the screensaver may stay for hours.
     */
    private static void scheduleCheck(Context context, int widgetId) {
        long delay = SCREEN_OFF_TICK_MS;
        if (isScreenOn(context)) {
            long now = SystemClock.elapsedRealtime();
            if (lastCheckAt == 0 || now - lastCheckAt > LOCK_GAP_MS) {
                checksStartedAt = now;
            }
            lastCheckAt = now;
            delay = isScreensaverOn ? MINUTE_MS
                    : now - checksStartedAt < MINUTE_MS ? MIN_TICK_MS : LONG_LOCK_TICK_MS;
        } else {
            lastCheckAt = 0;
        }
        scheduleTick(context, widgetId, delay, true);
        if (delay == SCREEN_OFF_TICK_MS && !isWaitingForScreen && !isSavingBattery(context)
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            isWaitingForScreen = true;
            context.sendBroadcast(new Intent(context, ArrivalsWidget.class).setAction(ACTION_SCREEN_OFF));
        }
    }

    private static PendingIntent createTick(Context context, int widgetId, boolean wasNotUsed) {
        return PendingIntent.getBroadcast(context, widgetId, createIntent(context, ACTION_TICK, widgetId)
                        .putExtra(EXTRA_WAS_NOT_USED, wasNotUsed),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * The system calls it on every 30 minutes, also while the phone is not used. The arrivals are
     * loaded only if they are old and the phone is used.
     */
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        for (int widgetId : widgetIds) {
            draw(context, manager, widgetId);
        }
    }

    /**
     * Load the arrivals in a separate message. The one of a tap is with a high priority, so Android
     * stops the application if it takes more than 10 seconds. The limit of this one is 60 seconds.
     */
    private static void sendLoad(Context context, int widgetId, boolean isUserRefresh, long maxAge) {
        context.sendBroadcast(createIntent(context, ACTION_LOAD, widgetId)
                .putExtra(EXTRA_IS_USER_REFRESH, isUserRefresh)
                .putExtra(EXTRA_MAX_AGE, maxAge));
    }

    private void loadInBackground(Context context, AppWidgetManager manager, int widgetId,
                                  boolean isUserRefresh, long maxAge) {
        Thread lastLoad = LOADS.get(widgetId);
        Thread load = new Thread(() -> {
            if (lastLoad != null) {
                join(lastLoad, 0);
            }

            long startedAt = SystemClock.elapsedRealtime();
            if (isUserRefresh) {
                IGNORED_TAPS.put(widgetId, startedAt + ArrivalsWidgetData.LOAD_LIMIT_MS);
            }

            try {
                load(context, manager, widgetId, isUserRefresh, maxAge);
            } finally {
                if (isUserRefresh) {
                    IGNORED_TAPS.put(widgetId, Math.max(startedAt + TAP_LIMIT_MS,
                            SystemClock.elapsedRealtime() + WAITING_TAP_LIMIT_MS));
                }
                LOADS.remove(widgetId, Thread.currentThread());
            }
        }, "ArrivalsWidget");

        // Otherwise there is already a message that waits for the last one
        boolean isFirst = LOADS.put(widgetId, load) == null;
        load.start();
        if (isFirst) {
            waitForLoad(context, widgetId);
        }
    }

    /**
     * Android may stop the process if it has no message, so there is one until the end of the load.
     * It is a new one on every {@link #MESSAGE_LIMIT_MS}, so the messages of the other widgets that
     * came meanwhile are before it.
     */
    private void waitForLoad(Context context, int widgetId) {
        Thread load = LOADS.get(widgetId);
        if (load == null) {
            return;
        }

        PendingResult pendingResult = goAsync();
        new Thread(() -> {
            join(load, MESSAGE_LIMIT_MS);
            if (LOADS.containsKey(widgetId)) {
                context.sendBroadcast(createIntent(context, ACTION_WAIT, widgetId));
            }
            pendingResult.finish();
        }, "ArrivalsWidget").start();
    }

    /**
     * Wait for the end of a thread
     *
     * @param limit the longest time in milliseconds or 0 if there is no limit
     */
    private static void join(Thread thread, long limit) {
        try {
            thread.join(limit);
        } catch (InterruptedException ignored) {
            // Nobody stops these threads
        }
    }

    /**
     * Check if the last tap was a moment ago or its load is not ready. Otherwise the next ones are
     * ignored until the end of its load.
     */
    private static boolean isTapIgnored(int widgetId) {
        long now = SystemClock.elapsedRealtime();
        Long ignoredUntil = IGNORED_TAPS.get(widgetId);
        if (ignoredUntil != null && now < ignoredUntil) {
            return true;
        }

        // The load may first wait for the last one of the same widget
        IGNORED_TAPS.put(widgetId, now + 2 * ArrivalsWidgetData.LOAD_LIMIT_MS);
        return false;
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int widgetId,
                                          Bundle options) {
        draw(context, manager, widgetId);
    }

    /**
     * Draw the other widgets for different stops with the same name, because the number of their stop
     * may get a place in them or lose it. Nothing is loaded for that.
     *
     * @param widgetId the changed widget
     * @param changed  its old and its new data. Each can be null.
     */
    static void drawSameName(Context context, int widgetId, String... changed) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        Set<Integer> sameNameIds = new HashSet<>();
        for (String json : changed) {
            if (json != null) {
                sameNameIds.addAll(getSameNameIds(context, manager, widgetId, ArrivalsWidgetData.fromJson(json)));
            }
        }
        for (int sameNameId : sameNameIds) {
            draw(context, manager, sameNameId, NO_LOAD);
        }
    }

    /**
     * Get the other widgets on the home screen that are for different stops with the same name
     */
    private static List<Integer> getSameNameIds(Context context, AppWidgetManager manager, int widgetId,
                                                ArrivalsWidgetData data) {
        List<Integer> sameNameIds = new ArrayList<>();
        Context localizedContext = createLocalizedContext(context);
        for (int otherId : getWidgetIds(context, manager)) {
            String json = getSettings(context).getString(String.valueOf(otherId), null);
            if (otherId != widgetId && json != null
                    && data.hasSameName(localizedContext, ArrivalsWidgetData.fromJson(json))) {
                sameNameIds.add(otherId);
            }
        }
        return sameNameIds;
    }

    @Override
    public void onDeleted(Context context, int[] widgetIds) {
        String[] deleted = new String[widgetIds.length];
        synchronized (ArrivalsWidget.class) {
            SharedPreferences.Editor editor = getSettings(context).edit();
            for (int i = 0; i < widgetIds.length; i++) {
                int widgetId = widgetIds[i];
                deleted[i] = getSettings(context).getString(String.valueOf(widgetId), null);
                editor.remove(String.valueOf(widgetId));
                ArrivalsWidgetLive.remove(editor, widgetId);
                ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE))
                        .cancel(createTick(context, widgetId, false));
            }
            editor.apply();
        }
        // They have no saved data any more, so none of them is drawn
        drawSameName(context, AppWidgetManager.INVALID_APPWIDGET_ID, deleted);
    }

    private static void load(Context context, AppWidgetManager manager, int widgetId,
                             boolean isUserRefresh, long maxAge) {
        String key = String.valueOf(widgetId);
        String json = getSettings(context).getString(key, null);

        // They may be just loaded, or the phone may be locked meanwhile
        if (json == null || !isUserRefresh
                && !isLoadNeeded(context, widgetId, ArrivalsWidgetData.fromJson(json), maxAge)) {
            return;
        }

        ArrivalsWidgetData data = ArrivalsWidgetData.load(createLocalizedContext(context), json,
                isUserRefresh, ArrivalsWidgetData.LOAD_LIMIT_MS);

        // The widget may be deleted or changed meanwhile. The changed one is loaded again.
        saveLoaded(context, widgetId, json, data);
        if (getSettings(context).contains(key)) {
            draw(context, manager, widgetId);
            // The home screen may keep the old picture after an unlock, so draw the same once more. This is the
            // only alarm of the widget, so the next drawing, load or unlock replaces it.
            if (maxAge == UNLOCK_MAX_AGE_MS && isPhoneUsed(context) && !isSavingBattery(context)) {
                scheduleTick(context, widgetId, MIN_TICK_MS);
            }
            // The name may be new, for example after a change of the language
            if (!data.station.getName().equals(ArrivalsWidgetData.fromJson(json).station.getName())) {
                drawSameName(context, widgetId, data.toJson());
            }
        }
    }

    private static boolean isLoadNeeded(Context context, int widgetId, ArrivalsWidgetData data,
                                        long maxAge) {
        long now = System.currentTimeMillis();
        boolean isLive = ArrivalsWidgetLive.getTimeLeft(context, widgetId, data) > 0;
        return (data.getTimeToLoad(now, isLive) == 0 || data.getAge(now) > maxAge) && isPhoneUsed(context)
                && !isSavingBattery(context);
    }

    /**
     * Draw the last loaded arrivals and load new ones if they are old. With the lock the last sent
     * views are from the last saved data.
     */
    private static void draw(Context context, AppWidgetManager manager, int widgetId) {
        draw(context, manager, widgetId, ANY_AGE);
    }

    /**
     * @param maxAge the age of the arrivals after which they are loaded before their time, or
     *               {@link #NO_LOAD}
     */
    private static synchronized void draw(Context context, AppWidgetManager manager, int widgetId,
                                          long maxAge) {
        String json = getSettings(context).getString(String.valueOf(widgetId), null);

        // The settings are not copied to a new phone, but the launcher may keep its widgets
        if (json == null) {
            manager.updateAppWidget(widgetId, ArrivalsWidgetRenderer.createChooseViews(
                    createLocalizedContext(context), widgetId));
            return;
        }

        // If the drawing fails once, the next one still comes
        ArrivalsWidgetData data = ArrivalsWidgetData.fromJson(json);
        scheduleNextDraw(context, widgetId, data, maxAge);

        Context localizedContext = createLocalizedContext(context);
        Bundle options = manager.getAppWidgetOptions(widgetId);
        ArrivalsWidgetRenderer portrait = new ArrivalsWidgetRenderer(localizedContext, data, options, true);
        ArrivalsWidgetRenderer landscape = new ArrivalsWidgetRenderer(localizedContext, data, options, false);
        boolean isNumberImportant = !getSameNameIds(context, manager, widgetId, data).isEmpty();
        portrait.isNumberImportant = isNumberImportant;
        landscape.isNumberImportant = isNumberImportant;
        manager.updateAppWidget(widgetId, new RemoteViews(
                landscape.createViews(widgetId), portrait.createViews(widgetId)));
    }

    /**
     * Plan the next drawing, when the shown minutes change, and load the arrivals if they are old
     */
    private static void scheduleNextDraw(Context context, int widgetId, ArrivalsWidgetData data,
                                         long maxAge) {
        if (!isPhoneUsed(context)) {
            scheduleCheck(context, widgetId);
            return;
        }
        lastCheckAt = 0;
        if (isSavingBattery(context)) {
            scheduleTick(context, widgetId, TICK_MS);
            return;
        }

        // All vehicles come at whole minutes, so the shown minutes change together
        long now = System.currentTimeMillis();
        long delay = Math.min(TICK_MS, MINUTE_MS - now % MINUTE_MS);
        long liveLeft = ArrivalsWidgetLive.getTimeLeft(context, widgetId, data);
        long timeToLoad = data.getTimeToLoad(now, liveLeft > 0);
        if (maxAge != NO_LOAD && (timeToLoad == 0 || data.getAge(now) > maxAge)) {
            sendLoad(context, widgetId, false, maxAge);
        } else if (maxAge == UNLOCK_MAX_AGE_MS) {
            // The second drawing after an unlock, see the end of the load. Without a load the minutes may be new.
            delay = MIN_TICK_MS;
        } else {
            delay = Math.min(delay, getAlarmDelay(timeToLoad));
        }
        // The widget should be drawn when the live mode ends and when its dot is not true anymore
        if (liveLeft > 0) {
            delay = Math.min(delay, getAlarmDelay(liveLeft));
            long dotLeft = data.updatedAt + ArrivalsWidgetRenderer.LIVE_DOT_MS - now;
            if (dotLeft > 0) {
                delay = Math.min(delay, getAlarmDelay(dotLeft));
            }
        }
        scheduleTick(context, widgetId, Math.max(MIN_TICK_MS, delay));
    }

}
