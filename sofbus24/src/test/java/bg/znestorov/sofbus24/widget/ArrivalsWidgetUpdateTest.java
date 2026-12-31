package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.XmlResourceParser;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.PreferenceManager;
import android.text.TextUtils;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Switch;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nostra13.universalimageloader.core.ImageLoader;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowAppWidgetManager;
import org.robolectric.shadows.ShadowBroadcastPendingResult;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowKeyguardManager;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.util.ReflectionHelpers;
import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.lang.reflect.Proxy;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.backup.ExportDataAsync;
import bg.znestorov.sofbus24.backup.ImportDataAsync;
import bg.znestorov.sofbus24.databases.Sofbus24SQLite;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.Preferences;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.preferences.PreferencesFragment;
import bg.znestorov.sofbus24.preferences.ResetSettingsDialog;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.virtualboards.FakeTransportSite;

/**
 * When the arrivals widget is drawn again and when it asks the transport site
 */
@RunWith(RobolectricTestRunner.class)
public class ArrivalsWidgetUpdateTest {

    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");
    private static final VehicleEntity LINE = new VehicleEntity("94", VehicleTypeEnum.BUS, "");
    private static final String INTERNET_ERROR = "Възникна грешка при извличането на информацията."
            + " Моля, проверете вашата интернет връзка и опитайте отново.";
    private static final String SITE_ERROR =
            "Сайтът на ЦГМ не отговаря в момента. Моля, опитайте пак по-късно.";

    private Activity activity;
    private ShadowAppWidgetManager widgets;
    private int widgetId;
    /**
     * The real time of the last second in {@link #passTime}
     */
    private long lastSecondMs;

    @Before
    public void setUp() throws Exception {
        TestSupport.waitForTheMinute(5000);
        // The receiver of the last test belongs to another application
        ReflectionHelpers.setStaticField(ArrivalsWidget.class, "unlockReceiver", null);
        ReflectionHelpers.setStaticField(ArrivalsWidget.class, "isScreensaverOn", false);
        ReflectionHelpers.setStaticField(ArrivalsWidget.class, "lastCheckAt", 0L);
        ReflectionHelpers.setStaticField(ArrivalsWidget.class, "unlockedAt", 0L);
        ReflectionHelpers.setStaticField(ArrivalsWidget.class, "isWaitingForScreen", false);
        ReflectionHelpers.<Map<?, ?>>getStaticField(ArrivalsWidget.class, "IGNORED_TAPS").clear();
        ReflectionHelpers.<Map<?, ?>>getStaticField(ArrivalsWidget.class, "LOADS").clear();
        FakeTransportSite.install();
        FakeTransportSite.reset();
        SkgtCookiesCacheUtils.clearCookiesCache();
        ShadowAlarmManager.setAutoSchedule(true);

        activity = TestSupport.createActivityWithStationsDb();
        widgets = shadowOf(AppWidgetManager.getInstance(activity));
        widgetId = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
    }

    @Test
    public void loadInterval() {
        double random = 0;
        assertEquals(30, getInterval(true, 0, 0, random));
        assertEquals(30, getInterval(true, 3, 0, random));
        assertEquals(30000, ArrivalsWidgetData.getLoadInterval(true, 180000L, 0, random, true));
        assertEquals(60000, ArrivalsWidgetData.getLoadInterval(true, 180001L, 0, random, true));
        assertEquals(60, getInterval(true, 4, 0, random));
        assertEquals(60, getInterval(true, 10, 0, random));
        assertEquals(60000, ArrivalsWidgetData.getLoadInterval(true, 600000L, 0, random, true));
        assertEquals(90000, ArrivalsWidgetData.getLoadInterval(true, 600001L, 0, random, true));
        assertEquals(90, getInterval(true, 11, 0, random));
        assertEquals(40, getInterval(false, 0, 0, random));
        assertEquals(40000, ArrivalsWidgetData.getLoadInterval(false, 180000L, 0, random, true));
        assertEquals(90000, ArrivalsWidgetData.getLoadInterval(false, 180001L, 0, random, true));
        assertEquals(90, getInterval(false, 10, 0, random));
        assertEquals(90, getInterval(false, 45, 0, random));
        assertEquals(300, getInterval(true, null, 0, random));
        assertEquals(300, getInterval(false, null, 0, random));
        // After an error it does not matter if there are vehicles
        assertEquals(120, getInterval(true, 1, 1, random));
        assertEquals(300, getInterval(true, 1, 2, random));
        assertEquals(300, getInterval(false, null, 50, random));
        assertEquals(140, getInterval(true, 1, 1, 1));
        assertEquals(310, getInterval(true, 1, 2, 0.5));
    }

    @Test
    public void timeToLoad() {
        assertEquals(60, getTimeToLoad(LINE, 0, 0, 5, 30));
        assertEquals(20, getTimeToLoad(LINE, 40, 0, 5, 30));
        assertEquals(0, getTimeToLoad(LINE, 60, 0, 5, 30));
        assertEquals(90, getTimeToLoad(null, 0, 0, 5, 30));
        assertEquals(90, getTimeToLoad(null, 0, 0, 12, 30));
        assertEquals(40, getTimeToLoad(null, 0, 0, 3, 30));
        assertEquals(30, getTimeToLoad(LINE, 0, 0, 3, 30));
        assertEquals(300, getTimeToLoad(null, 0, 0));
        // The first vehicle has left, so the next one matters
        assertEquals(90, getTimeToLoad(LINE, 0, 0, -3, 30));
        // All vehicles have left
        assertEquals(30, getTimeToLoad(LINE, 0, 0, -3));
        // The clock is moved back
        assertEquals(0, getTimeToLoad(LINE, -60, 0, 5));
    }

    @Test
    public void tick_theMinutesGoDownWithoutInternet() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        save(createData(null, 6, 9));
        // The alarm may be some seconds late, because the clock of the computer does not move
        shiftData(36);
        update();
        assertEquals("6", getText(R.id.arrivals_widget_minutes));

        // The first vehicle is shown for a minute more, and then the second one is the next
        for (int minutes : new int[]{5, 4, 3, 2, 1, 0, 2, 1}) {
            passTime(60);
            assertEquals(String.valueOf(minutes), getText(R.id.arrivals_widget_minutes));
        }
        passTime(120);
        assertNull(getText(R.id.arrivals_widget_minutes));
        assertEquals(INTERNET_ERROR, getText(R.id.arrivals_widget_text));
    }

    @Test
    public void tick_comesAlsoAfterAnErrorInTheDrawing() {
        JsonObject broken = JsonParser.parseString(createData(LINE, 5).toJson()).getAsJsonObject();
        broken.remove("station");
        save(ArrivalsWidgetData.fromJson(broken.toString()));
        try {
            new ArrivalsWidget().onUpdate(activity, AppWidgetManager.getInstance(activity), new int[]{widgetId});
            fail("The widget is drawn without a stop");
        } catch (NullPointerException ignored) {
        }

        save(createData(LINE, 5));
        passTime(35);
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
    }

    /**
     * Android delays an alarm with up to 75%
     */
    @Test
    public void tick_isAlwaysPlannedForTheNextMinute() {
        for (Integer[] minutes : new Integer[][]{{}, {5}, {50}, {-5}}) {
            save(createData(null, minutes));
            update();

            long delay = getAlarmDelay();
            long toNextMinute = 60000 - System.currentTimeMillis() % 60000;
            assertTrue("Delay: " + delay, delay <= 34000 && delay <= Math.max(5000, toNextMinute + 1000));
        }
    }

    @Test
    public void phoneIsUsed_theOldArrivalsAreLoaded() {
        turnOn();
        assertLoads(LINE, 5, 60);
        // The arrival is a whole minute, so after 6 minutes it is still more than 3 minutes away
        assertLoads(null, 6, 90);
        assertLoads(LINE, 30, 90);
        assertLoads(null, 30, 90);
        assertLoads(LINE, 2, 30);
        assertLoads(null, 2, 40);
    }

    /**
     * Without other alarms Android gives an alarm after 10 or more seconds at its latest moment
     */
    @Test
    public void load_isOnTimeAlsoWithTheLongestDelayOfTheAlarms() {
        FakeTransportSite.answer(200, createAnswer(2));
        ShadowAlarmManager.setAutoSchedule(false);
        for (VehicleEntity line : new VehicleEntity[]{LINE, null}) {
            for (int minutes : new int[]{2, 8, 30}) {
                FakeTransportSite.REQUESTS.clear();
                save(createData(line, minutes));
                turnOn();
                update();
                long interval = getInterval(line != null, minutes, 0, 0);
                long passed = 0;
                // The clock of the computer does not move with the alarms, so at the end of a minute all of them
                // are after 5 seconds
                for (int alarms = 0; getLoads() == 0 && alarms < 20; alarms++) {
                    ShadowAlarmManager.ScheduledAlarm alarm = getAlarms().peekNextScheduledAlarm();
                    long delay = alarm.getTriggerAtMs() - SystemClock.elapsedRealtime();
                    delay = delay < 10000 ? delay : delay * 7 / 4;
                    passed += delay;
                    ShadowSystemClock.advanceBy(Duration.ofMillis(delay));
                    shiftDataMs(delay);
                    getAlarms().fireAlarm(alarm);
                    waitForLoads();
                }
                String result = line + ", " + minutes + ": " + passed / 1000 + " s for " + interval;
                assertEquals(result, 1, getLoads());
                assertTrue(result, passed <= (interval + 5) * 1000);
            }
        }
    }

    /**
     * A load can take 45 seconds, that is more than the time between two loads
     */
    @Test
    public void slowSite_theNextLoadComesAfterAPause() {
        FakeTransportSite.answer(200, createAnswer(2));
        FakeTransportSite.beforeAnswer(() -> {
            FakeTransportSite.beforeAnswer(null);
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        save(createData(LINE, 2));
        turnOn();
        shiftData(60);
        update();

        ArrivalsWidgetData data = getData();
        assertEquals(1, getLoads());
        assertTrue(data.checkedAt - data.updatedAt >= 1500);
        assertEquals(30000, data.getTimeToLoad(data.checkedAt, true));
        assertEquals(1, getAlarms().getScheduledAlarms().size());
    }

    @Test
    public void noVehicles_areLoadedOnFiveMinutes() {
        FakeTransportSite.answer(200, "{}");
        save(createData(null));
        update();
        for (int i = 0; i < 2; i++) {
            assertSecondsToLoad(300, 300);
            assertEquals("В момента не се очакват превозни средства.", getText(R.id.arrivals_widget_text));
        }
    }

    @Test
    public void error_isTriedAgainLater() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        save(createData(LINE, 100));
        turnOn();
        update();
        assertSecondsToLoad(90, 90);
        // The arrivals are still useful
        assertTrue(Arrays.asList("98", "99").contains(getText(R.id.arrivals_widget_minutes)));
        assertSecondsToLoad(120, 140);
        assertSecondsToLoad(300, 320);
        assertSecondsToLoad(300, 320);
        assertEquals(4, getData().errors);

        FakeTransportSite.reset();
        FakeTransportSite.answer(200, createAnswer(5));
        assertSecondsToLoad(300, 320);
        assertEquals(0, getData().errors);
        assertNull(getData().message);
        assertSecondsToLoad(60, 60);
    }

    @Test
    public void screenIsOff_nothingIsLoaded() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        setScreenOn(false);

        assertNothingIsLoadedForAnHour();
    }

    @Test
    public void phoneIsLocked_nothingIsLoaded() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        setLocked(true);

        assertNothingIsLoadedForAnHour();
    }

    /**
     * The process lives, so the message for the unlock is received
     */
    @Test
    public void unlock_theOldArrivalsAreLoadedAtOnce() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        setLocked(true);
        update();
        passTime(600);
        assertEquals(0, getLoads());

        setLocked(false);
        activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        waitForLoads();
        assertEquals(1, getLoads());
        assertEquals("5", getText(R.id.arrivals_widget_minutes));

        // They are not old any more
        activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        waitForLoads();
        assertEquals(1, getLoads());
    }

    /**
     * On a dock without a lock the screen is on and unlocked during the whole night
     */
    @Test
    public void screensaver_nothingIsLoadedByItself() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        update();
        activity.sendBroadcast(new Intent(Intent.ACTION_DREAMING_STARTED));
        assertNothingIsLoadedForAnHour();

        // A tap of the user always loads
        activity.sendBroadcast(ArrivalsWidget.createRefreshIntent(activity, widgetId));
        waitForLoads();
        assertEquals(1, getLoads());

        // After it the old arrivals are loaded at once
        shiftData(300);
        activity.sendBroadcast(new Intent(Intent.ACTION_DREAMING_STOPPED));
        waitForLoads();
        assertEquals(2, getLoads());
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
    }

    /**
     * The process was stopped meanwhile, so only the alarm is left
     */
    @Test
    public void unlockWithoutAMessage_theOldArrivalsAreLoadedAfterSeconds() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        shiftData(300);
        setLocked(true);
        update();
        passTime(40);
        assertEquals(5000, getAlarmDelay(), 1000);
        setLocked(false);
        passTime(5);
        assertEquals(1, getLoads());

        // The lock screen was shown for a long time, and Android may delay this alarm with up to 75%
        setLocked(true);
        update();
        passTime(600);
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() <= 20000);
        setLocked(false);
        passTime(20);
        assertEquals(2, getLoads());
    }

    /**
     * Android 14+ gives the message for the unlock only to a process that does something
     */
    @Test
    public void unlockWithoutAMessage_isNoticedAtOnceByACheck() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        setLocked(true);
        update();
        shiftData(300);

        // The first check is on the 5th second, and it goes on with the next one
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(13000));
        waitForLoads();
        assertEquals(0, getLoads());
        setLocked(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        waitForLoads();
        assertEquals(1, getLoads());
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
    }

    /**
     * They are seen at the moment of the unlock, before the new ones are loaded
     */
    @Test
    public void lockScreen_theMinutesGoDownWithoutInternet() {
        save(createData(LINE, 5));
        setLocked(true);
        update();
        shiftData(120);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        assertEquals("3", getText(R.id.arrivals_widget_minutes));
        assertEquals(0, getLoads());
    }

    @Test
    public void veryOldArrivals_areNotShown() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5, 30));
        setLocked(true);
        shiftData(380);
        update();
        assertEquals("24", getText(R.id.arrivals_widget_minutes));

        shiftData(20);
        update();
        assertNull(getText(R.id.arrivals_widget_minutes));
        assertEquals("Зареждане…", getText(R.id.arrivals_widget_text));

        setLocked(false);
        update();
        assertEquals("5", getText(R.id.arrivals_widget_minutes));

        // Without internet they are still useful
        ArrivalsWidgetData data = createData(LINE, 30);
        data.errors = 1;
        save(data);
        shiftData(400);
        setLocked(true);
        update();
        assertEquals("24", getText(R.id.arrivals_widget_minutes));
    }

    /**
     * Music or navigation may keep the device awake for hours
     */
    @Test
    public void screenIsOff_theChecksAreNotOften() {
        for (boolean isLocked : new boolean[]{true, false}) {
            save(createData(LINE, 5));
            setLocked(isLocked);
            setScreenOn(false);
            update();
            for (int i = 0; i < 3; i++) {
                assertEquals(9000, getAlarmDelay(), 500);
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(getAlarmDelay()));
            }
            assertEquals(1, getAlarms().getScheduledAlarms().size());
        }
    }

    /**
     * The battery saver of the phone stops the internet and the alarms of the widget
     */
    @Test
    public void batterySaver_hoursAreShownAndNothingIsLoaded() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        turnOn();
        update();
        assertEquals("5", getText(R.id.arrivals_widget_minutes));

        setSavingBattery(true);
        assertHoursAreShown();
        // The sign must not say that new arrivals come
        assertNull(widgets.getViewFor(widgetId).findViewById(R.id.arrivals_widget_live));
        assertEquals(View.GONE,
                widgets.getViewFor(widgetId).findViewById(R.id.arrivals_widget_live_dot).getVisibility());
        assertTrue(getTimeLeft() > 0);
        assertNothingIsLoadedForAnHour();
        // There is no "Loading", because nothing is loaded
        assertEquals("Докоснете за пристиганията", getText(R.id.arrivals_widget_text));
    }

    @Test
    public void batterySaver_theArrowOpensTheArrivals() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        update();
        shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE)).setIsPowerSaveMode(true);

        // The widget is not drawn yet, so the first tap is the one of a load
        tapRefresh();
        assertHoursAreShown();
        shadowOf(activity.getApplication()).clearNextStartedActivities();
        tapRefresh();
        assertEquals(ArrivalsWidgetStationActivity.class.getName(),
                shadowOf(activity.getApplication()).getNextStartedActivity().getComponent().getClassName());
        assertHoursAreShown();
        assertEquals(0, getLoads());
    }

    @Test
    public void batterySaver_afterItsEndTheMinutesComeBackWithoutATap() {
        for (boolean isProcessStopped : new boolean[]{false, true}) {
            FakeTransportSite.reset();
            FakeTransportSite.answer(200, createAnswer(5));
            save(createData(LINE, 5));
            setSavingBattery(true);
            shiftData(300);
            if (isProcessStopped) {
                // Only the alarm is left, Android gives it after the end of the saver
                shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE)).setIsPowerSaveMode(false);
                passTime(35);
            } else {
                // Android sends the message before it gives the internet back, so the load is a little later
                setSavingBattery(false);
                assertEquals(0, getLoads());
                passTime(6);
            }
            waitForLoads();
            assertEquals(1, getLoads());
            assertEquals("5", getText(R.id.arrivals_widget_minutes));
        }
    }

    /**
     * Nothing new comes in the battery saver, so the hour of a vehicle is shown until it leaves
     */
    @Test
    public void batterySaver_theHoursStayUntilTheVehiclesLeave() {
        save(createData(LINE, 20, 40));
        setSavingBattery(true);

        SimpleDateFormat format = new SimpleDateFormat("HH:mm", Locale.ENGLISH);
        int[] minutes = {7, 16};
        for (int i = 0; i < minutes.length; i++) {
            shiftData(minutes[i] * 60);
            update();
            assertEquals(format.format(new Date(getData().arrivals.get(i).time)),
                    getText(R.id.arrivals_widget_minutes));
        }
        shiftData(20 * 60);
        update();
        assertEquals("Докоснете за пристиганията", getText(R.id.arrivals_widget_text));
        assertEquals(0, getLoads());
    }

    /**
     * The battery saver may last for hours, and the internet may be back since long ago
     */
    @Test
    public void batterySaver_anErrorFromBeforeItIsNotShown() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        save(createData(LINE));
        shiftData(600);
        update();
        String error = getText(R.id.arrivals_widget_text);
        assertTrue(error, error.contains("интернет"));

        setSavingBattery(true);
        assertEquals("Докоснете за пристиганията", getText(R.id.arrivals_widget_text));
    }

    /**
     * The saver starts while the arrivals that the user asked for are loaded
     */
    @Test
    public void batterySaver_startsDuringALoad() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        save(createData(LINE));
        FakeTransportSite.beforeAnswer(() -> shadowOf((PowerManager) activity.getSystemService(
                Context.POWER_SERVICE)).setIsPowerSaveMode(true));
        tapRefresh();
        FakeTransportSite.beforeAnswer(null);
        setSavingBattery(true);

        assertTrue(getData().errors > 0);
        assertEquals("Докоснете за пристиганията", getText(R.id.arrivals_widget_text));
    }

    /**
     * The arrow opens the arrivals in the battery saver, so TalkBack must not say "refresh"
     */
    @Test
    public void batterySaver_talkBackSaysWhatTheArrowDoes() {
        save(createData(LINE, 5));
        update();
        for (boolean isSaving : new boolean[]{true, false}) {
            setSavingBattery(isSaving);
            String said = widgets.getViewFor(widgetId).findViewById(R.id.arrivals_widget_refresh)
                    .getContentDescription().toString();
            assertTrue(said, said.startsWith(isSaving ? "Пристигания, " : "Обнови, "));
        }
    }

    /**
     * An application that the user has freed from the optimisation of the battery has internet and alarms
     */
    @Test
    public void batterySaver_aFreedApplicationWorksAsUsual() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(activity.getPackageName(), true);
        setSavingBattery(true);
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
        shiftData(300);
        update();
        assertEquals(1, getLoads());
    }

    /**
     * When the saver starts, Android 12+ gives one more alarm of this type, so the hours are drawn then. During
     * the saver it holds the usual alarm back until its end
     */
    @Test
    public void batterySaver_theAlarmBeforeItComesAndTheNextOneIsAfterIt() {
        int sdk = Build.VERSION.SDK_INT;
        try {
            for (int version : new int[]{Build.VERSION_CODES.R, Build.VERSION_CODES.S, sdk}) {
                ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", version);
                assertAlarmsBeforeAndInTheSaver(version >= Build.VERSION_CODES.S, true);
                assertAlarmsBeforeAndInTheSaver(version >= Build.VERSION_CODES.S, false);
            }
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdk);
        }
    }

    private void assertAlarmsBeforeAndInTheSaver(boolean isAllowedWhileIdle, boolean isScreenOn) {
        save(createData(LINE, 5));
        setScreenOn(isScreenOn);
        setSavingBattery(false);
        update();
        assertEquals(isAllowedWhileIdle, getAlarms().peekNextScheduledAlarm().isAllowWhileIdle());

        shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE)).setIsPowerSaveMode(true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(getAlarmDelay()));
        // Also when the screen is off, because no other alarm comes when it is turned on
        assertHoursAreShown();
        assertFalse(getAlarms().peekNextScheduledAlarm().isAllowWhileIdle());
    }

    private void assertHoursAreShown() {
        String hour = getText(R.id.arrivals_widget_minutes);
        assertTrue(hour, hour.matches("\\d{2}:\\d{2}"));
    }

    /**
     * Turn the battery saver of the phone on or off, while the process of the widget runs
     */
    private void setSavingBattery(boolean isSaving) {
        shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE)).setIsPowerSaveMode(isSaving);
        activity.sendBroadcast(new Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED));
        waitForLoads();
    }

    /**
     * The process was stopped while the screen was off, so only the alarm is left. Android gives
     * it when the screen is turned on.
     */
    @Test
    public void screenIsTurnedOn_theOldArrivalsAreLoadedSecondsAfterTheUnlock() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        setLocked(true);
        setScreenOn(false);
        update();
        passTime(600);

        setScreenOn(true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(getAlarmDelay()));
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() <= 5000);
        // The checks are quick in the first minute after the turning on, and 5 seconds of it are gone
        passTime(50);
        assertEquals(0, getLoads());

        setLocked(false);
        passTime(5);
        assertEquals(1, getLoads());
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
    }

    @Test
    public void severalChecks_startASingleLoad() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        shiftData(300);
        update();
        activity.sendBroadcast(new Intent(activity, ArrivalsWidget.class)
                .setAction("bg.znestorov.sofbus24.widget.LOAD")
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        waitForLoads();

        assertEquals(1, getLoads());
    }

    @Test
    public void refresh_severalQuickTapsAreOne() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        tapRefresh();
        assertEquals(1, getLoads());
        tapRefresh();
        ShadowSystemClock.advanceBy(Duration.ofMillis(4900));
        tapRefresh();
        assertEquals(1, getLoads());

        ShadowSystemClock.advanceBy(Duration.ofMillis(200));
        tapRefresh();
        assertEquals(2, getLoads());
    }

    /**
     * Android gives the taps during a load to the widget after its end
     */
    @Test
    public void refresh_tapsDuringASlowLoadAreIgnored() {
        FakeTransportSite.answer(200, createAnswer(5));
        FakeTransportSite.beforeAnswer(() -> ShadowSystemClock.advanceBy(Duration.ofSeconds(10)));
        save(createData(LINE, 5));
        tapRefresh();
        tapRefresh();
        assertEquals(1, getLoads());

        ShadowSystemClock.advanceBy(Duration.ofMillis(1100));
        tapRefresh();
        assertEquals(2, getLoads());
    }

    /**
     * The older versions of Android give them to the widget during the load
     */
    @Test
    public void refresh_tapsReceivedDuringALoadAreIgnored() {
        FakeTransportSite.answer(200, createAnswer(5));
        FakeTransportSite.beforeAnswer(() -> {
            FakeTransportSite.beforeAnswer(null);
            ShadowSystemClock.advanceBy(Duration.ofSeconds(10));
            new ArrivalsWidget().onReceive(activity, ArrivalsWidget.createRefreshIntent(activity, widgetId));
        });
        save(createData(LINE, 5));
        tapRefresh();
        assertEquals(1, getLoads());
    }

    /**
     * The last load of the widget may be slow
     */
    @Test
    public void refresh_tapsBeforeTheLoadStartsAreIgnored() {
        save(createData(LINE, 5));
        assertEquals(1, receive(ArrivalsWidget.createRefreshIntent(activity, widgetId)).size());
        ShadowSystemClock.advanceBy(Duration.ofSeconds(40));
        assertEquals(0, receive(ArrivalsWidget.createRefreshIntent(activity, widgetId)).size());
    }

    /**
     * Android gives only 10 seconds to a message with this flag. The ones for a tap always have it.
     */
    @Test
    public void refresh_isLoadedInAMessageWithMoreTime() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        save(createData(LINE, 5));
        List<Intent> loads = receive(ArrivalsWidget.createRefreshIntent(activity, widgetId));
        assertEquals(1, loads.size());
        assertTrue(loads.get(0).getBooleanExtra("IS USER REFRESH", false));

        // The arrivals are new, but the user waits, so they are loaded and the error is shown
        waitForLoads();
        assertEquals(1, getData().errors);
        assertEquals(INTERNET_ERROR, getText(R.id.arrivals_widget_text));
    }

    /**
     * A new widget, saved settings, the update of the system and the tick
     */
    @Test
    public void otherMessages_areLoadedInAMessageWithMoreTime() {
        FakeTransportSite.answer(200, createAnswer(5));
        for (Intent intent : new Intent[]{ArrivalsWidget.createUpdateIntent(activity, widgetId),
                ArrivalsWidget.createRefreshIntent(activity, widgetId).setAction(
                        "bg.znestorov.sofbus24.widget.TICK")}) {
            save(new ArrivalsWidgetData(STATION, TestSupport.toLines(LINE)));
            List<Intent> loads = receive(intent);
            assertEquals(1, loads.size());
            assertFalse(loads.get(0).getBooleanExtra("IS USER REFRESH", true));
            waitForLoads();
            assertEquals("5", getText(R.id.arrivals_widget_minutes));
        }
        assertEquals(2, getLoads());
    }

    /**
     * Give a message with a limit of 10 seconds to the widget, and check that it does not load by itself
     *
     * @return the messages for a load that the widget sends
     */
    private List<Intent> receive(Intent intent) {
        shadowOf(activity.getApplication()).clearBroadcastIntents();
        new ArrivalsWidget().onReceive(activity, intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            assertFalse("ArrivalsWidget".equals(thread.getName()));
        }

        List<Intent> loads = shadowOf(activity.getApplication()).getBroadcastIntents();
        for (Intent load : loads) {
            assertEquals("bg.znestorov.sofbus24.widget.LOAD", load.getAction());
            assertEquals(0, load.getFlags() & Intent.FLAG_RECEIVER_FOREGROUND);
        }
        return loads;
    }

    @Test
    public void refresh_isAllowedForTheOtherWidget() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        tapRefresh();
        widgetId = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        save(createData(LINE, 5));
        tapRefresh();

        assertEquals(2, getLoads());
    }

    /**
     * Android gives a message to the widget only after the end of the last one
     */
    @Test
    public void slowLoad_doesNotStopTheOtherWidget() throws Exception {
        FakeTransportSite.answer(200, createAnswer(5));
        CountDownLatch siteAnswers = stopTheFirstRequest();
        int slowId = widgetId;
        save(createData(LINE, 50));
        int otherId = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        widgetId = otherId;
        save(createData(LINE, 50));

        BlockingQueue<Intent> messages = new LinkedBlockingQueue<>();
        messages.add(createLoadIntent(slowId, true));
        messages.add(createLoadIntent(otherId, true));
        for (int i = 0; i < 2; i++) {
            giveMessage(messages);
        }
        assertEquals("5", getText(R.id.arrivals_widget_minutes));

        // There is always a message for the slow one, so the process is not stopped
        widgetId = slowId;
        assertNotEquals("5", getText(R.id.arrivals_widget_minutes));
        assertEquals(1, messages.size());
        giveMessage(messages);
        assertEquals(1, messages.size());

        // And its arrivals are not lost
        siteAnswers.countDown();
        giveMessage(messages);
        waitForLoads();
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
        assertEquals(2, getLoads());
        assertTrue(messages.isEmpty());
    }

    @Test
    public void slowLoad_theSameWidgetIsNotLoadedTwiceAtOnce() throws Exception {
        FakeTransportSite.answer(200, createAnswer(5));
        CountDownLatch siteAnswers = stopTheFirstRequest();
        save(createData(LINE, 50));
        shiftData(300);

        // The arrivals are old, and then the user taps the button
        BlockingQueue<Intent> messages = new LinkedBlockingQueue<>();
        messages.add(createLoadIntent(widgetId, false));
        messages.add(createLoadIntent(widgetId, true));
        for (int i = 0; i < 3; i++) {
            giveMessage(messages);
        }
        assertEquals(1, FakeTransportSite.REQUESTS.size());
        assertEquals(1, messages.size());

        siteAnswers.countDown();
        while (!messages.isEmpty()) {
            giveMessage(messages);
        }
        waitForLoads();
        assertEquals(2, getLoads());
    }

    /**
     * The site does not answer the first request until the test allows it
     */
    private static CountDownLatch stopTheFirstRequest() {
        CountDownLatch siteAnswers = new CountDownLatch(1);
        FakeTransportSite.beforeAnswer(() -> {
            FakeTransportSite.beforeAnswer(null);
            try {
                assertTrue(siteAnswers.await(40, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        return siteAnswers;
    }

    private Intent createLoadIntent(int widgetId, boolean isUserRefresh) {
        return new Intent(activity, ArrivalsWidget.class).setAction("bg.znestorov.sofbus24.widget.LOAD")
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra("IS USER REFRESH", isUserRefresh);
    }

    /**
     * Give the first message to the widget and wait for its end. The new ones are added at the end.
     */
    private void giveMessage(BlockingQueue<Intent> messages) throws Exception {
        BroadcastReceiver.PendingResult message = ReflectionHelpers.callStaticMethod(
                ShadowBroadcastPendingResult.class, "create", from(int.class, 0), from(String.class, null),
                from(Bundle.class, null), from(boolean.class, false));
        ArrivalsWidget widget = new ArrivalsWidget();
        ReflectionHelpers.callInstanceMethod(widget, "setPendingResult",
                from(BroadcastReceiver.PendingResult.class, message));
        widget.onReceive(new ContextWrapper(activity) {
            @Override
            public void sendBroadcast(Intent intent) {
                messages.add(intent);
            }
        }, messages.remove());

        // Without it the message ends at once
        if (ReflectionHelpers.callInstanceMethod(widget, "getPendingResult") == null) {
            shadowOf(message).getFuture().get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    public void twoWidgets_haveTheirAlarmsAndButtons() {
        FakeTransportSite.answer(200, createAnswer(5));
        int[] widgetIds = {widgetId, widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget)};
        for (int id : widgetIds) {
            widgetId = id;
            save(createData(LINE, 5));
            update();
        }
        assertEquals(2, getAlarms().getScheduledAlarms().size());

        // Every alarm draws its widget
        for (int id : widgetIds) {
            widgetId = id;
            save(createData(LINE, 6 + id));
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(35));
        for (int id : widgetIds) {
            widgetId = id;
            assertEquals(String.valueOf(6 + id), getText(R.id.arrivals_widget_minutes));
        }

        // Every button loads its widget
        for (int id : widgetIds) {
            widgetId = id;
            ArrivalsWidgetData data = createData(null, 6);
            data.station = new StationEntity("1", id == widgetIds[0] ? "1287" : "0682", "", "", "",
                    VehicleTypeEnum.BTT, "");
            save(data);
        }
        for (int id : widgetIds) {
            widgetId = id;
            tapRefresh();
            assertEquals("{\"stop\":\"" + getData().station.getNumber() + "\"}", FakeTransportSite.lastBody.toString());
            assertEquals("5", getText(R.id.arrivals_widget_minutes));
        }
        assertEquals(2, getLoads());

        // The other one stays after the first one is deleted
        new ArrivalsWidget().onDeleted(activity, new int[]{widgetIds[0]});
        assertEquals(1, getAlarms().getScheduledAlarms().size());
        save(createData(LINE, 9));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(35));
        assertEquals("9", getText(R.id.arrivals_widget_minutes));
    }

    @Test
    public void newStation_showsThatItIsLoading() {
        save(createData(LINE, 5));
        update();
        assertEquals("5", getText(R.id.arrivals_widget_minutes));

        save(new ArrivalsWidgetData(new StationEntity(
                "2", "0682", "ДРУГА СПИРКА", "", "", VehicleTypeEnum.BTT, ""), Collections.emptyList()));
        activity.sendBroadcast(ArrivalsWidget.createUpdateIntent(activity, widgetId));
        FakeTransportSite.answer(200, createAnswer(7));
        String[] duringTheLoad = new String[4];
        FakeTransportSite.beforeAnswer(() -> {
            duringTheLoad[0] = getText(R.id.arrivals_widget_station);
            duringTheLoad[1] = getText(R.id.arrivals_widget_text);
            duringTheLoad[2] = getText(R.id.arrivals_widget_minutes);
            duringTheLoad[3] = getText(R.id.arrivals_widget_refresh);
        });
        waitForLoads();

        assertEquals(Arrays.asList("ДРУГА СПИРКА", "Зареждане…", null, ""), Arrays.asList(duringTheLoad));
        assertEquals("7", getText(R.id.arrivals_widget_minutes));
        assertNull(getText(R.id.arrivals_widget_text));
    }

    /**
     * The settings are saved while the old station is still loading
     */
    @Test
    public void newStationDuringALoad_isLoadedAfterIt() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        FakeTransportSite.beforeAnswer(() -> {
            FakeTransportSite.beforeAnswer(null);
            save(new ArrivalsWidgetData(new StationEntity(
                    "2", "0682", "ДРУГА СПИРКА", "", "", VehicleTypeEnum.BTT, ""), Collections.emptyList()));
        });
        tapRefresh();

        assertEquals("0682", getData().station.getNumber());
        assertTrue(getData().updatedAt > 0);
        assertEquals("{\"stop\":\"0682\"}", FakeTransportSite.lastBody.toString());
    }

    /**
     * The new choice is saved right before the load of the old one writes its arrivals
     */
    @Test
    public void newChoiceAtTheEndOfALoad_isNotLost() throws Exception {
        ActivityController<ArrivalsWidgetActivity> controller = Robolectric.buildActivity(
                ArrivalsWidgetActivity.class, new Intent());
        widgetId = shadowOf(AppWidgetManager.getInstance(controller.get()))
                .createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        controller.get().getIntent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        save(createData(LINE, 5));
        Activity settings = controller.setup().get();
        settings.findViewById(R.id.arrivals_widget_setup_all_lines).performClick();

        changeAtTheEndOfALoad(() -> settings.findViewById(R.id.arrivals_widget_setup_save).performClick());
        assertTrue(getData().lines.isEmpty());
    }

    @Test
    public void newLanguageAtTheEndOfALoad_isNotLost() throws Exception {
        save(createData(LINE, 5));
        changeAtTheEndOfALoad(() -> {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
            ArrivalsWidget.onSettingChanged(activity, Constants.PREFERENCE_KEY_APP_LANGUAGE);
        });
        assertEquals("PL. ORLOV MOST", getText(R.id.arrivals_widget_station));
    }

    @Test
    public void deletedAtTheEndOfALoad_isNotSavedAgain() throws Exception {
        save(createData(LINE, 5));
        changeAtTheEndOfALoad(() -> new ArrivalsWidget().onDeleted(activity, new int[]{widgetId}));
        assertNull(getJson());
        assertTrue(getAlarms().getScheduledAlarms().isEmpty());
    }

    @Test
    public void slowDrawingOfOldData_isNotTheLastOne() throws Exception {
        save(createData(LINE, 5));
        AppWidgetManager manager = AppWidgetManager.getInstance(activity);
        changeDuring(() -> {
            save(createData(LINE, 7));
            new ArrivalsWidget().onUpdate(activity, manager, new int[]{widgetId});
        }, "draw", 1, from(AppWidgetManager.class, manager), from(int.class, widgetId));
        assertEquals("7", getText(R.id.arrivals_widget_minutes));
    }

    @Test
    public void newLanguageDuringASave_doesNotRestoreTheOldData() throws Exception {
        save(createData(LINE, 5));
        changeDuring(() -> ArrivalsWidget.save(activity, widgetId, createData(null, 7)),
                "loadOnNextDraw", 1, from(int.class, widgetId));
        assertTrue(getData().lines.isEmpty());
    }

    private void changeAtTheEndOfALoad(Runnable change) throws Exception {
        FakeTransportSite.answer(200, createAnswer(5));
        shiftData(300);
        // The data is read before the load, and again to check if it is changed
        changeDuring(change, "load", 2, from(AppWidgetManager.class, AppWidgetManager.getInstance(activity)),
                from(int.class, widgetId), from(boolean.class, false), from(long.class, Long.MAX_VALUE));
        waitForLoads();
    }

    /**
     * Run a method of the widget in another thread, and change the widget right after this thread
     * reads the saved data. The change may have to wait for the end of the method.
     */
    private void changeDuring(Runnable change, String method, int readNumber,
                              ReflectionHelpers.ClassParameter<?>... parameters) throws Exception {
        CountDownLatch isRead = new CountDownLatch(1);
        CountDownLatch isChanged = new CountDownLatch(1);
        AtomicInteger reads = new AtomicInteger();
        SharedPreferences settings = ArrivalsWidget.getSettings(activity);
        Object slowSettings = Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SharedPreferences.class}, (proxy, called, arguments) -> {
                    Object result = called.invoke(settings, arguments);
                    if ("getString".equals(called.getName()) && reads.incrementAndGet() == readNumber) {
                        isRead.countDown();
                        isChanged.await(300, TimeUnit.MILLISECONDS);
                    }
                    return result;
                });
        Context slowContext = new ContextWrapper(activity) {
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return "arrivals_widget".equals(name)
                        ? (SharedPreferences) slowSettings : super.getSharedPreferences(name, mode);
            }
        };

        List<ReflectionHelpers.ClassParameter<?>> all = new ArrayList<>(Arrays.asList(parameters));
        all.add(0, from(Context.class, slowContext));
        Thread thread = new Thread(() -> ReflectionHelpers.callStaticMethod(
                ArrivalsWidget.class, method, all.toArray(new ReflectionHelpers.ClassParameter<?>[0])));
        thread.start();
        assertTrue(isRead.await(20, TimeUnit.SECONDS));
        change.run();
        isChanged.countDown();
        thread.join();
    }

    @Test
    public void siteError_isTriedTwiceOnlyIfThereIsTime() {
        FakeTransportSite.answer(500, "error");
        save(createData(LINE, 5));
        FakeTransportSite.beforeAnswer(() -> ShadowSystemClock.advanceBy(Duration.ofSeconds(7)));
        tapRefresh();
        assertEquals(2, getLoads());

        FakeTransportSite.REQUESTS.clear();
        SkgtCookiesCacheUtils.clearCookiesCache();
        FakeTransportSite.beforeAnswer(() -> ShadowSystemClock.advanceBy(Duration.ofSeconds(8)));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10));
        tapRefresh();
        assertEquals(1, getLoads());
        assertEquals(SITE_ERROR, getText(R.id.arrivals_widget_text));
    }

    /**
     * Android stops the process of a widget that needs more than a minute
     */
    @Test
    public void siteDoesNotAnswer_theLoadEndsBeforeTheLimit() throws Exception {
        assertTrue(ArrivalsWidgetData.LOAD_LIMIT_MS <= 50000);
        assertTrue(ArrivalsWidgetData.RETRY_LIMIT_MS <= 15000);

        CountDownLatch end = new CountDownLatch(1);
        FakeTransportSite.answer(200, createAnswer(5));
        FakeTransportSite.beforeAnswer(() -> {
            try {
                end.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        String json = createData(LINE, 5).toJson();
        long startedAt = System.nanoTime();
        ArrivalsWidgetData background = ArrivalsWidgetData.load(activity, json, false, 300);
        ArrivalsWidgetData refreshed = ArrivalsWidgetData.load(activity, json, true, 300);
        assertTrue(System.nanoTime() - startedAt < 10_000_000_000L);

        // The late answer does not change them
        end.countDown();
        Thread.sleep(300);
        assertEquals(1, background.arrivals.size());
        assertEquals(1, background.errors);
        assertTrue(refreshed.arrivals.isEmpty());
        assertEquals(1, refreshed.errors);
        assertNotNull(refreshed.message);
    }

    /**
     * The launcher may put its widgets on a new phone, but they have no settings there
     */
    @Test
    public void noSettings_theStationCanBeChosen() {
        save(createData(LINE, 5));
        update();
        ArrivalsWidget.getSettings(activity).edit().clear().commit();
        update();

        assertEquals("Изберете спирка", getText(R.id.arrivals_widget_text));
        assertNull(getText(R.id.arrivals_widget_station));
        assertNull(getText(R.id.arrivals_widget_minutes));
        List<Intent> intents = tapWidget();
        assertEquals(1, intents.size());
        Intent intent = intents.get(0);
        assertEquals(ArrivalsWidgetActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(widgetId, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0));
        assertEquals(0, getLoads());
    }

    /**
     * Android looks for the opened application with the intent of its icon. If it is another one,
     * or the task is cleared, then the home screen is started again and loads its data again.
     */
    @Test
    public void tap_theHomeScreenIsUnderTheArrivals() {
        Intent icon = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(activity, HomeScreenSelect.class));
        save(createData(LINE, 5));
        update();

        List<Intent> intents = tapWidget();
        assertEquals("Screens: " + intents, 2, intents.size());
        assertTrue("Home: " + intents.get(0), icon.filterEquals(intents.get(0)));
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, intents.get(0).getFlags());
        assertEquals(ArrivalsWidgetStationActivity.class.getName(), intents.get(1).getComponent().getClassName());
    }

    /**
     * The icon of the application then shows the home screen that is under the arrivals. They have
     * to be in the same task, because otherwise there is nothing under them. The arrivals that are
     * opened in the application stay.
     */
    @Test
    public void tap_theArrivalsAreClosedByTheIconOfTheApplication() throws Exception {
        save(createData(LINE, 5));
        update();
        List<Intent> intents = tapWidget();
        assertEquals(0, intents.get(1).getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);

        PackageManager manager = activity.getPackageManager();
        ActivityInfo home = manager.getActivityInfo(intents.get(0).getComponent(), 0);
        ActivityInfo arrivals = manager.getActivityInfo(intents.get(1).getComponent(), 0);
        assertTrue((arrivals.flags & ActivityInfo.FLAG_FINISH_ON_TASK_LAUNCH) != 0);
        assertEquals(home.taskAffinity, arrivals.taskAffinity);
        assertEquals(ActivityInfo.LAUNCH_MULTIPLE, arrivals.launchMode);
        assertEquals(0, manager.getActivityInfo(new ComponentName(activity, VirtualBoardsTime.class), 0).flags
                & ActivityInfo.FLAG_FINISH_ON_TASK_LAUNCH);
    }

    @Test
    public void tap_theArrivalsAreLoadedOnTheirScreen() {
        // Do not download the picture of the stop
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        update();
        assertEquals(0, getLoads());

        List<Intent> intents = tapWidget();
        Activity screen = Robolectric.buildActivity(
                ArrivalsWidgetStationActivity.class, intents.get(intents.size() - 1)).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, getLoads());
        assertEquals("{\"stop\":\"1287\"}", FakeTransportSite.lastBody.toString());
        ListView list = screen.findViewById(android.R.id.list);
        assertEquals(1, list.getCount());
        assertEquals("94", ((VehicleEntity) list.getItemAtPosition(0)).getNumber());
        assertEquals("ПЛ. ОРЛОВ МОСТ (1287)",
                ((TextView) screen.findViewById(R.id.vb_time_station_caption)).getText().toString());
    }

    /**
     * The application was stopped from the settings of the phone, so there are no alarms
     */
    @Test
    public void startOfTheApplication_startsTheWidgetsAgain() {
        FakeTransportSite.answer(200, createAnswer(7));
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
        int[] widgetIds = {widgetId, widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget)};
        for (int age : new int[]{10, 300}) {
            for (int id : widgetIds) {
                widgetId = id;
                save(createData(LINE, 5));
                shiftData(age);
            }
            assertTrue(getAlarms().getScheduledAlarms().isEmpty());

            // Nothing is drawn or loaded during the start
            Robolectric.buildActivity(HomeScreenSelect.class).setup();
            waitForLoads();
            assertEquals(age == 10 ? null : "5", getText(R.id.arrivals_widget_minutes));
            assertEquals(2, getAlarms().getScheduledAlarms().size());
            assertEquals(5000, getAlarmDelay(), 100);

            FakeTransportSite.REQUESTS.clear();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
            waitForLoads();
            assertEquals(age == 10 ? 0 : 2, getLoads());
            for (int id : widgetIds) {
                widgetId = id;
                assertEquals(age == 10 ? "5" : "7", getText(R.id.arrivals_widget_minutes));
            }
            assertEquals(2, getAlarms().getScheduledAlarms().size());
            new ArrivalsWidget().onDeleted(activity, widgetIds);
        }
    }

    /**
     * Under a dialog the home screen would be visible, so Android would create it at once
     */
    @Test
    @Config(qualifiers = "bg-sw800dp")
    public void tapOnATablet_theArrivalsTakeTheWholeScreen() {
        assertFalse(ActivityUtils.getGlobalContext(activity).isPhoneDevice());
        save(createData(LINE, 5));
        update();

        List<Intent> intents = tapWidget();
        assertEquals(ArrivalsWidgetStationActivity.class.getName(),
                intents.get(intents.size() - 1).getComponent().getClassName());
    }

    @Test
    public void settingInTheApplication_changesTheWidget() {
        String hour = getTime(System.currentTimeMillis(), 5);
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        update();
        assertEquals("5", getText(R.id.arrivals_widget_minutes));

        PreferencesFragment settings = (PreferencesFragment) Robolectric.buildActivity(Preferences.class)
                .setup().get().getFragmentManager().findFragmentById(android.R.id.content);
        ((ListPreference) settings.findPreference(Constants.PREFERENCE_KEY_TIME_TYPE)).setValue(
                Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL);
        assertEquals(hour, getText(R.id.arrivals_widget_minutes));
        waitForLoads();
        assertEquals(0, getLoads());

        // The name of the stop is in the old language, so it is loaded again
        ((ListPreference) settings.findPreference(Constants.PREFERENCE_KEY_APP_LANGUAGE)).setValue("en");
        waitForLoads();
        assertEquals(1, getLoads());
        assertEquals("PL. ORLOV MOST", getText(R.id.arrivals_widget_station));

        // The widget does not depend on this one
        ((CheckBoxPreference) settings.findPreference(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED)).setChecked(true);
        waitForLoads();
        assertEquals(1, getLoads());
    }

    @Test
    public void resetSettings_changesTheWidget() {
        startWithOtherSettings();

        AlertDialog dialog = ResetSettingsDialog.resetPreferences(
                activity, (ResetSettingsDialog.OnResetSettingsListener) () -> {
                });
        dialog.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        waitForLoads();

        assertEquals("5", getText(R.id.arrivals_widget_minutes));
        assertEquals("ПЛ. ОРЛОВ МОСТ", getText(R.id.arrivals_widget_station));
        assertEquals(2, getLoads());
    }

    /**
     * The application starts again after a restore, and its new process reads the restored settings
     */
    @Test
    public void restoredSettings_changeTheWidgetAfterTheRestart() {
        startWithOtherSettings();
        FragmentActivity screen = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        Uri file = Uri.fromFile(new File(activity.getCacheDir(), "test.sofbus24"));
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        new ExportDataAsync(screen, file).execute();
        new ImportDataAsync(screen, file).execute();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3500));
        assertEquals(HomeScreenSelect.class.getName(),
                shadowOf(activity.getApplication()).getNextStartedActivity().getComponent().getClassName());
        assertEquals(1, getLoads());
        PreferenceManager.getDefaultSharedPreferences(activity).edit().clear().commit();

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2000));
        waitForLoads();
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
        assertEquals("ПЛ. ОРЛОВ МОСТ", getText(R.id.arrivals_widget_station));
        assertEquals(2, getLoads());
    }

    /**
     * The long messages do not fit in the smallest size
     */
    @Test
    public void smallestSize_hasShortMessages() {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 74);
        AppWidgetManager.getInstance(activity).updateAppWidgetOptions(widgetId, options);

        FakeTransportSite.answer(200, "{}");
        assertMessage("Няма превозни средства", STATION, null);
        assertMessage("94: Няма превозни средства", STATION, LINE);
        save(new ArrivalsWidgetData(STATION, Arrays.asList(LINE, new VehicleEntity("11", VehicleTypeEnum.BUS, ""),
                new VehicleEntity("11", VehicleTypeEnum.TROLLEY, ""))));
        update();
        assertEquals("Няма превозни средства", getText(R.id.arrivals_widget_text));
        assertEquals("94, 11: В момента не се очакват превозни средства.", getData().message);
        assertMessage("Номерът на спирката е променен", new StationEntity(
                "1", "9999", "ТЕСТ", "", "", VehicleTypeEnum.BTT, ""), null);
        FakeTransportSite.reset();
        FakeTransportSite.answer(500, "error");
        assertMessage("Сайтът не отговаря", STATION, LINE);
        FakeTransportSite.reset();
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        assertMessage("Няма интернет", STATION, LINE);

        // All vehicles have left, and the next load is still not needed
        save(createData(LINE, -5));
        update();
        assertEquals("Няма превозни средства", getText(R.id.arrivals_widget_text));
    }

    private void assertMessage(String message, StationEntity station, VehicleEntity line) {
        save(new ArrivalsWidgetData(station, TestSupport.toLines(line)));
        update();
        assertEquals(message, getText(R.id.arrivals_widget_text));
    }

    @Test
    public void settings_saveIfVehiclesHaveTheSameNumber() {
        for (String number : new String[]{"1050", "1287"}) {
            // Every activity has its own widgets here
            ActivityController<ArrivalsWidgetActivity> controller = Robolectric.buildActivity(
                    ArrivalsWidgetActivity.class, new Intent());
            widgetId = shadowOf(AppWidgetManager.getInstance(controller.get()))
                    .createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
            controller.get().getIntent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            save(new ArrivalsWidgetData(new StationEntity(
                    "1", number, "ТЕСТ", "", "", VehicleTypeEnum.BTT, ""), Collections.emptyList()));

            controller.setup().get().findViewById(R.id.arrivals_widget_setup_save).performClick();

            assertEquals(number, getData().station.getNumber());
            assertEquals(number, "1050".equals(number), getData().hasSameNumbers);
        }
    }

    @Test
    public void settings_theSwitchTurnsTheLiveModeOnAndOff() {
        Activity settings = openSettings(createData(LINE, 5));
        Switch live = settings.findViewById(R.id.arrivals_widget_setup_live);
        assertEquals(View.VISIBLE, live.getVisibility());
        assertFalse(live.isChecked());
        assertEquals("На живо за един час\nПо-чести обновявания.\nСпират сами.", live.getText().toString());

        live.performClick();
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertTrue(getTimeLeft() > 0);

        // Saved again after 10 minutes, so its hour does not start again
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10));
        settings = openSettings(getData());
        live = settings.findViewById(R.id.arrivals_widget_setup_live);
        assertTrue(live.isChecked());
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertTrue("Left: " + getTimeLeft(), getTimeLeft() <= Duration.ofMinutes(50).toMillis());
        assertTrue(getTimeLeft() > 0);

        settings = openSettings(getData());
        settings.findViewById(R.id.arrivals_widget_setup_live).performClick();
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals(0, getTimeLeft());
    }

    /**
     * A tap adds a line or removes it, and without the last one all lines are chosen
     */
    @Test
    public void settings_severalLinesCanBeChosen() {
        Activity settings = openSettings(createData(null, 5));
        assertChosen(settings, "all");
        assertTrue("The stop has few lines", getLineViews(settings).size() > 3);

        View first = getLineViews(settings).get(0);
        first.performClick();
        assertSame("The tapped button is made again", first, getLineViews(settings).get(0));
        assertChosen(settings, "0");
        getLineViews(settings).get(2).performClick();
        assertChosen(settings, "0 2");
        first.performClick();
        assertChosen(settings, "2");
        getLineViews(settings).get(2).performClick();
        assertChosen(settings, "all");

        getLineViews(settings).get(2).performClick();
        getLineViews(settings).get(1).performClick();
        settings.findViewById(R.id.arrivals_widget_setup_all_lines).performClick();
        assertChosen(settings, "all");
        // A tap on it when it is chosen changes nothing
        settings.findViewById(R.id.arrivals_widget_setup_all_lines).performClick();
        assertChosen(settings, "all");

        // Every line one by one is still a choice of lines
        StringBuilder every = new StringBuilder();
        for (int i = 0; i < getLineViews(settings).size(); i++) {
            getLineViews(settings).get(i).performClick();
            every.append(i == 0 ? "" : " ").append(i);
        }
        assertChosen(settings, every.toString());
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals(getLineViews(settings).size(), getData().lines.size());
    }

    @Test
    public void settings_theChosenLinesAreSavedAndShownAgain() {
        FakeTransportSite.answer(200, createAnswer(5));
        Activity settings = openSettings(createData(null, 5));
        getLineViews(settings).get(2).performClick();
        getLineViews(settings).get(0).performClick();
        String[] numbers = {getNumber(settings, 0), getNumber(settings, 2)};
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();

        // In the order of the buttons, and with one question to the site
        assertEquals(1, getLoads());
        assertEquals(2, getData().lines.size());
        assertEquals(numbers[0], getData().lines.get(0).number);
        assertEquals(numbers[1], getData().lines.get(1).number);

        settings = openSettings(getData());
        assertChosen(settings, "0 2");
        // The same choice keeps its arrivals
        long updatedAt = getData().updatedAt;
        assertTrue(updatedAt > 0);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals(1, getLoads());
    }

    @Test
    public void settings_theChosenLinesStayAfterARotation() {
        ActivityController<ArrivalsWidgetActivity> controller = createSettings(createData(null, 5));
        Activity settings = controller.setup().get();
        getLineViews(settings).get(1).performClick();
        getLineViews(settings).get(3).performClick();
        Bundle state = new Bundle();
        controller.saveInstanceState(state).pause().stop().destroy();

        assertChosen(createSettings(getData()).setup(state).get(), "1 3");
    }

    /**
     * The database may be newer than the widget. The other lines stay, and without any it shows all lines
     */
    @Test
    public void settings_aLineThatIsNotAtTheStopIsLeftOut() {
        VehicleEntity gone = new VehicleEntity("999", VehicleTypeEnum.BUS, "");
        Activity settings = openSettings(new ArrivalsWidgetData(STATION, Arrays.asList(gone,
                new VehicleEntity("4", VehicleTypeEnum.TROLLEY, ""))));
        assertEquals(1, countChosen(settings));
        assertFalse(settings.findViewById(R.id.arrivals_widget_setup_all_lines).isActivated());

        assertChosen(openSettings(new ArrivalsWidgetData(STATION, Collections.singletonList(gone))), "all");
    }

    /**
     * A widget is by number until the user changes it. The new order needs no new arrivals.
     */
    @Test
    public void settings_theOrderIsSavedAndShownAgain() {
        FakeTransportSite.answer(200, createAnswer(5));
        ArrivalsWidgetData old = ArrivalsWidgetData.fromJson(
                createData(null, 5).toJson().replace("\"isByTime\":false,", ""));
        Activity settings = openSettings(old);
        assertOrder(settings, false);
        for (boolean isByTime : new boolean[]{true, false}) {
            settings.findViewById(isByTime ? R.id.arrivals_widget_setup_by_time
                    : R.id.arrivals_widget_setup_by_number).performClick();
            assertOrder(settings, isByTime);
            settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
            waitForLoads();
            assertEquals(isByTime, getData().isByTime);
            assertEquals("5", getText(R.id.arrivals_widget_minutes));
            settings = openSettings(getData());
            assertOrder(settings, isByTime);
        }
        assertEquals(0, getLoads());
    }

    @Test
    public void settings_theOrderStaysAfterARotationAndANewStop() {
        FakeTransportSite.answer(200, createAnswer(5));
        ActivityController<ArrivalsWidgetActivity> controller = createSettings(createData(null, 5));
        controller.setup().get().findViewById(R.id.arrivals_widget_setup_by_time).performClick();
        Bundle state = new Bundle();
        controller.saveInstanceState(state).pause().stop().destroy();

        Activity settings = createSettings(getData()).setup(state).get();
        assertOrder(settings, true);
        settings.findViewById(R.id.arrivals_widget_setup_change).performClick();
        chooseStation(settings, new StationEntity("1", "1050", "ТЕСТ", "", "", VehicleTypeEnum.BTT, ""));
        assertOrder(settings, true);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals("1050", getData().station.getNumber());
        assertTrue(getData().isByTime);

        // A load saves it too
        tapRefresh();
        assertTrue(getData().isByTime);
    }

    /**
     * There is nothing to order with a single line. The choice stays for the next lines.
     */
    @Test
    public void settings_aSingleLineHasNoOrder() {
        Activity settings = openSettings(createData(null, 5));
        View order = settings.findViewById(R.id.arrivals_widget_setup_order);
        settings.findViewById(R.id.arrivals_widget_setup_by_time).performClick();
        assertEquals(View.VISIBLE, order.getVisibility());
        getLineViews(settings).get(0).performClick();
        assertEquals(View.GONE, order.getVisibility());
        getLineViews(settings).get(1).performClick();
        assertEquals(View.VISIBLE, order.getVisibility());
        assertOrder(settings, true);

        String station = TestSupport.query(activity, "SELECT STAT_NUMBER FROM SOF_STAT JOIN SOF_VEST"
                + " ON FK_VEST_STAT_ID = PK_STAT_ID WHERE STAT_NUMBER NOT LIKE '3%' GROUP BY STAT_NUMBER"
                + " HAVING COUNT(DISTINCT FK_VEST_VEHI_ID) = 1 LIMIT 1").get(0);
        settings.findViewById(R.id.arrivals_widget_setup_change).performClick();
        chooseStation(settings, new StationEntity("1", station, "ТЕСТ", "", "", VehicleTypeEnum.BTT, ""));
        assertEquals(View.GONE, order.getVisibility());
    }

    /**
     * A screen reader says one of two buttons with both of its rows, and which one is chosen
     */
    @Test
    public void settings_aScreenReaderSaysTheOrder() {
        Activity settings = openSettings(createData(null, 5));
        RadioButton byNumber = settings.findViewById(R.id.arrivals_widget_setup_by_number);
        RadioButton byTime = settings.findViewById(R.id.arrivals_widget_setup_by_time);
        assertSame(byNumber.getParent(), byTime.getParent());
        assertTrue(byNumber.getParent() instanceof RadioGroup);
        assertEquals("По номер\nПо вид транспорт и номер на линията.",
                byNumber.createAccessibilityNodeInfo().getText().toString());
        assertEquals("По време на идване\nПърво е това, което идва първо.",
                byTime.createAccessibilityNodeInfo().getText().toString());
        assertEquals(RadioButton.class.getName(), byTime.createAccessibilityNodeInfo().getClassName().toString());
        for (RadioButton tapped : new RadioButton[]{byTime, byNumber}) {
            tapped.performClick();
            assertEquals(tapped == byTime, byTime.createAccessibilityNodeInfo().isChecked());
            assertEquals(tapped == byNumber, byNumber.createAccessibilityNodeInfo().isChecked());
        }
    }

    private static void assertOrder(Activity settings, boolean isByTime) {
        assertEquals(isByTime, ((RadioButton) settings.findViewById(R.id.arrivals_widget_setup_by_time)).isChecked());
        assertEquals(!isByTime, ((RadioButton) settings.findViewById(R.id.arrivals_widget_setup_by_number)).isChecked());
    }

    @Test
    public void settings_aScreenReaderSaysWhatIsChosen() {
        Activity settings = openSettings(createData(null, 5));
        View all = settings.findViewById(R.id.arrivals_widget_setup_all_lines);
        View line = getLineViews(settings).get(1);
        for (boolean isLineChosen : new boolean[]{false, true, false}) {
            assertEquals(isLineChosen, isChecked(line));
            assertEquals(!isLineChosen, isChecked(all));
            line.performClick();
        }
        assertTrue(line.getContentDescription().toString(), line.getContentDescription().length() > 3);
    }

    private static boolean isChecked(View view) {
        AccessibilityNodeInfo info = view.createAccessibilityNodeInfo();
        assertTrue(info.isCheckable());
        AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_CLICKED);
        view.onInitializeAccessibilityEvent(event);
        assertEquals(info.isChecked(), event.isChecked());
        return info.isChecked();
    }

    /**
     * Check the chosen buttons by their places, or "all" for all lines
     */
    private static void assertChosen(Activity settings, String places) {
        List<String> chosen = new ArrayList<>();
        List<View> views = getLineViews(settings);
        for (int i = 0; i < views.size(); i++) {
            if (views.get(i).isActivated()) {
                chosen.add(String.valueOf(i));
            }
        }
        boolean isAll = settings.findViewById(R.id.arrivals_widget_setup_all_lines).isActivated();
        assertEquals(chosen.isEmpty(), isAll);
        assertEquals(places, isAll ? "all" : String.join(" ", chosen));
    }

    private static int countChosen(Activity settings) {
        int chosen = 0;
        for (View view : getLineViews(settings)) {
            chosen += view.isActivated() ? 1 : 0;
        }
        return chosen;
    }

    private static String getNumber(Activity settings, int place) {
        return ((TextView) getLineViews(settings).get(place).findViewById(R.id.arrivals_widget_setup_line_number))
                .getText().toString();
    }

    /**
     * The buttons of the lines, without the empty views at the end of the last row
     */
    private static List<View> getLineViews(Activity settings) {
        ViewGroup grid = settings.findViewById(R.id.arrivals_widget_setup_station_lines);
        List<View> views = new ArrayList<>();
        for (int i = 0; i < grid.getChildCount(); i++) {
            if (grid.getChildAt(i).findViewById(R.id.arrivals_widget_setup_line_number) != null) {
                views.add(grid.getChildAt(i));
            }
        }
        return views;
    }

    /**
     * Only the live mode is changed, so the arrivals stay. In the battery saver no new ones would come.
     */
    @Test
    public void settings_theArrivalsOfTheSameChoiceStay() {
        Activity settings = openSettings(createData(null, 5));
        setSavingBattery(true);
        settings.findViewById(R.id.arrivals_widget_setup_live).performClick();
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();

        assertHoursAreShown();
        assertTrue(getTimeLeft() > 0);
    }

    /**
     * The next drawing is held back until the end of the saver, so the sign is there from the start
     */
    @Test
    public void batterySaver_aSmallWidgetHasASignFromTheStart() {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 74);
        AppWidgetManager.getInstance(activity).updateAppWidgetOptions(widgetId, options);
        ArrivalsWidgetData data = createData(LINE, 20);
        data.errors = 1;
        data.shortMessage = "Няма интернет";
        save(data);
        setSavingBattery(true);

        assertHoursAreShown();
        assertEquals("Информация към " + getTime(data.updatedAt, 0), widgets.getViewFor(widgetId)
                .findViewById(R.id.arrivals_widget_error).getContentDescription().toString());
    }

    /**
     * "No vehicles are expected" is true only for some minutes
     */
    @Test
    public void batterySaver_noVehiclesIsNotShown() {
        FakeTransportSite.answer(200, "{}");
        save(createData(LINE));
        shiftData(600);
        update();
        String text = getText(R.id.arrivals_widget_text);
        assertTrue(text, text.contains("не се очакват"));

        setSavingBattery(true);
        assertEquals("Докоснете за пристиганията", getText(R.id.arrivals_widget_text));
    }

    /**
     * The saver stops the internet before the answer, so the error is not a reason to lose the hours
     */
    @Test
    public void batterySaver_startsDuringALoad_theHoursStay() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        save(createData(LINE, 5));
        FakeTransportSite.beforeAnswer(() -> shadowOf((PowerManager) activity.getSystemService(
                Context.POWER_SERVICE)).setIsPowerSaveMode(true));
        tapRefresh();
        FakeTransportSite.beforeAnswer(null);
        setSavingBattery(true);

        assertHoursAreShown();
    }

    /**
     * The battery of the application is on "Restricted", so Android 9+ holds its alarms back all the time
     */
    @Test
    public void restrictedApplication_hoursAreShown() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        shadowOf((ActivityManager) activity.getApplication().getSystemService(Context.ACTIVITY_SERVICE))
                .setBackgroundRestricted(true);
        shiftData(300);
        update();
        assertHoursAreShown();
        assertEquals(0, getLoads());

        shadowOf((ActivityManager) activity.getApplication().getSystemService(Context.ACTIVITY_SERVICE))
                .setBackgroundRestricted(false);
        update();
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
    }

    /**
     * The lock screen or the screensaver may be shown for hours
     */
    @Test
    public void screenIsOnButThePhoneIsNotUsed_theChecksAreNotOften() {
        save(createData(LINE, 5));
        setLocked(true);
        assertTrue("Lock screen", countChecksInAnHour() <= 200);

        setLocked(false);
        activity.sendBroadcast(new Intent(Intent.ACTION_DREAMING_STARTED));
        waitForLoads();
        assertTrue("Screensaver", countChecksInAnHour() <= 65);
        activity.sendBroadcast(new Intent(Intent.ACTION_DREAMING_STOPPED));
        waitForLoads();

        // Each turning on of the screen starts again with quick checks
        setLocked(true);
        update();
        passTime(90);
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() > 5000);
        setScreenOn(false);
        update();
        setScreenOn(true);
        update();
        assertEquals(5000, getAlarmDelay(), 500);
    }

    /**
     * Android holds the check while the screen is off, and gives it when the screen is turned on. So no check has
     * seen the dark screen, but the unlock is again soon after the turning on.
     */
    @Test
    public void screenIsTurnedOnAfterAHeldCheck_theChecksAreQuickAgain() {
        save(createData(LINE, 5));
        setLocked(true);
        update();
        assertEquals(5000, getAlarmDelay(), 500);

        ShadowAlarmManager.setAutoSchedule(false);
        setScreenOn(false);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10));
        setScreenOn(true);
        getAlarms().fireAlarm(getAlarms().peekNextScheduledAlarm());
        waitForLoads();
        assertEquals(5000, getAlarmDelay(), 500);
    }

    private int countChecksInAnHour() {
        update();
        int checks = 0;
        for (long passed = 0; passed < Duration.ofHours(1).toMillis(); checks++) {
            long delay = getAlarmDelay();
            passed += delay;
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(delay));
        }
        return checks;
    }

    @Test
    public void settings_theMetroHasNoSwitch() {
        ArrivalsWidgetData data = new ArrivalsWidgetData(new StationEntity("1", "3009", "СЕРДИКА", "", "",
                VehicleTypeEnum.METRO1, ""), Collections.emptyList());
        Activity settings = openSettings(data);
        assertEquals(View.GONE, settings.findViewById(R.id.arrivals_widget_setup_live).getVisibility());

        // It may have been on with another station
        ArrivalsWidgetLive.turnOn(activity, widgetId);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals(0, getTimeLeft());
    }

    /**
     * Open the settings of the widget with these saved data
     */
    private Activity openSettings(ArrivalsWidgetData data) {
        return createSettings(data).setup().get();
    }

    private ActivityController<ArrivalsWidgetActivity> createSettings(ArrivalsWidgetData data) {
        ActivityController<ArrivalsWidgetActivity> controller = Robolectric.buildActivity(
                ArrivalsWidgetActivity.class, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        // Each screen has its own list of the widgets in the tests
        ReflectionHelpers.<Map<Integer, Object>>getField(
                shadowOf(AppWidgetManager.getInstance(controller.get())), "widgetInfos")
                .putAll(ReflectionHelpers.<Map<Integer, Object>>getField(widgets, "widgetInfos"));
        save(data);
        return controller;
    }

    @Test
    public void settings_theChosenNameIsWithoutOnRequest() {
        Activity settings = openSettings(new ArrivalsWidgetData(new StationEntity(
                "1", "1007", "ЛИФТА - ПО ЖЕЛАНИЕ", "", "", VehicleTypeEnum.BTT, ""), Collections.emptyList()));

        assertEquals("ЛИФТА", ((TextView) settings.findViewById(R.id.arrivals_widget_setup_station_name))
                .getText().toString());
        String number = ((TextView) settings.findViewById(R.id.arrivals_widget_setup_station_number))
                .getText().toString();
        assertTrue(number, number.matches("1007 · към .+ · по желание"));
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        // Only the shown name is shorter
        assertEquals("ЛИФТА - ПО ЖЕЛАНИЕ", getData().station.getName());
    }

    @Test
    public void settingsOfARemovedWidget_areNotSaved() {
        ActivityController<ArrivalsWidgetActivity> controller = Robolectric.buildActivity(
                ArrivalsWidgetActivity.class, new Intent());
        ShadowAppWidgetManager settingsWidgets = shadowOf(AppWidgetManager.getInstance(controller.get()));
        widgetId = settingsWidgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        controller.get().getIntent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        save(createData(LINE, 5));
        Activity settings = controller.setup().get();

        // Android calls this method after the widget is removed
        ReflectionHelpers.<Map<?, ?>>getField(settingsWidgets, "widgetInfos").remove(widgetId);
        new ArrivalsWidget().onDeleted(activity, new int[]{widgetId});
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        assertNull(getJson());

        waitForLoads();
        assertNull(getJson());
        assertTrue(getAlarms().getScheduledAlarms().isEmpty());
        assertEquals(Collections.emptyList(), FakeTransportSite.REQUESTS);
        assertEquals(Activity.RESULT_CANCELED, shadowOf(settings).getResultCode());
        assertTrue(settings.isFinishing());
    }

    /**
     * A folder in the place of the database can not be opened. A file with other content is
     * replaced by Android with an empty database.
     */
    @Test
    public void settingsWithADamagedDatabase_areOpened() throws Exception {
        File database = activity.getDatabasePath(Sofbus24SQLite.DB_NAME);
        for (boolean isFolder : new boolean[]{true, false}) {
            assertTrue(activity.deleteDatabase(Sofbus24SQLite.DB_NAME) || database.delete());
            if (isFolder) {
                assertTrue(database.mkdir());
            } else {
                Files.write(database.toPath(), new byte[5000]);
            }
            save(createData(LINE, 5));
            Activity settings = Robolectric.buildActivity(ArrivalsWidgetActivity.class, new Intent().putExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)).setup().get();

            assertFalse(settings.isFinishing());
            if (isFolder) {
                assertEquals(View.GONE, settings.findViewById(R.id.arrivals_widget_setup_chosen).getVisibility());
                assertEquals(View.VISIBLE, settings.findViewById(R.id.arrivals_widget_setup_search).getVisibility());
            }
        }
    }

    /**
     * The settings opened by a tap are not in the task of the application, so they do not become
     * its first screen
     */
    @Test
    public void settings_haveTheirOwnTask() throws Exception {
        ActivityInfo info = activity.getPackageManager().getActivityInfo(
                new ComponentName(activity, ArrivalsWidgetActivity.class), 0);
        assertTrue("Affinity: " + info.taskAffinity, TextUtils.isEmpty(info.taskAffinity));
        assertTrue((info.flags & ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0);
    }

    /**
     * The settings of the widgets are for the ids on this phone
     */
    @Test
    public void settings_areNotCopiedToANewPhone() throws Exception {
        String path = "sharedpref/arrivals_widget.xml";
        save(createData(LINE, 5));
        assertTrue(new File(activity.getDataDir(), "shared_prefs/arrivals_widget.xml").exists());

        assertTrue(getExcluded(R.xml.backup_descriptor, "full-backup-content").contains(path));
        assertTrue(getExcluded(R.xml.data_extraction_rules, "cloud-backup").contains(path));
        assertTrue(getExcluded(R.xml.data_extraction_rules, "device-transfer").contains(path));
    }

    /**
     * A site with a wrong clock may send only vehicles that have left
     */
    @Test
    public void allVehiclesHaveLeft_theSiteIsNotAskedAllTheTime() {
        save(createData(LINE, -5));
        turnOn();
        FakeTransportSite.answer(200, createAnswer(-5));
        update();
        assertEquals("В момента не се очакват превозни средства.", getText(R.id.arrivals_widget_text));
        passTime(25);
        assertEquals(0, getLoads());
        passTime(10);
        assertEquals(1, getLoads());

        // The answer has no vehicles that are still expected
        passTime(20);
        assertEquals(1, getLoads());
    }

    @Test
    public void deletedWidget_hasNoAlarm() {
        save(createData(LINE, 5));
        update();
        assertEquals(1, getAlarms().getScheduledAlarms().size());

        new ArrivalsWidget().onDeleted(activity, new int[]{widgetId});
        assertTrue(getAlarms().getScheduledAlarms().isEmpty());
        assertFalse(ArrivalsWidget.getSettings(activity).contains(String.valueOf(widgetId)));
    }

    @Test
    public void normalMode_arrivalsAreLoadedEveryThreeMinutes() {
        assertLoads(LINE, 2, 180);
        assertLoads(null, 2, 180);
        assertLoads(LINE, 30, 180);
    }

    @Test
    public void loadInterval_normalMode() {
        for (boolean isOneLine : new boolean[]{true, false}) {
            for (Long nextVehicleMs : new Long[]{0L, 180000L, 600001L}) {
                assertEquals(180000, ArrivalsWidgetData.getLoadInterval(isOneLine, nextVehicleMs, 0, 0, false));
            }
            assertEquals(300000, ArrivalsWidgetData.getLoadInterval(isOneLine, null, 0, 0, false));
            assertEquals(120000, ArrivalsWidgetData.getLoadInterval(isOneLine, 1L, 1, 0, false));
            assertEquals(300000, ArrivalsWidgetData.getLoadInterval(isOneLine, 1L, 2, 0, false));
        }
    }

    @Test
    public void normalMode_errorsAreTriedAgainAsInTheLiveMode() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        save(createData(LINE, 100));
        update();
        assertSecondsToLoad(180, 180);
        assertSecondsToLoad(120, 140);
        assertSecondsToLoad(300, 320);
    }

    @Test
    public void live_noVehiclesAreLoadedOnFiveMinutes() {
        FakeTransportSite.answer(200, "{}");
        for (boolean isLive : new boolean[]{false, true}) {
            save(createData(null));
            if (isLive) {
                turnOn();
            }
            update();
            for (int i = 0; i < 2; i++) {
                assertSecondsToLoad(300, 300);
            }
        }
    }

    /**
     * Also a new widget and one that is saved by the old application. Both have no saved end.
     */
    @Test
    public void live_isOffByDefault() {
        save(createData(LINE, 5));
        assertEquals(0, getTimeLeft());
    }

    /**
     * The clock of the computer does not move here, so only the clock since the start of the phone
     * can end the live mode. A change of the time or of the time zone does not move that clock.
     */
    @Test
    public void live_endsAfterAnHour() {
        save(createData(LINE, 5));
        turnOn();
        ShadowSystemClock.advanceBy(Duration.ofMinutes(30));
        // It is not started again
        turnOn();
        ShadowSystemClock.advanceBy(Duration.ofMinutes(29));
        TimeZone timeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
        try {
            assertEquals(60000, getTimeLeft(), 1000);
        } finally {
            TimeZone.setDefault(timeZone);
        }
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1));
        assertEquals(0, getTimeLeft());

        turnOn();
        assertEquals(ArrivalsWidgetLive.DURATION_MS, getTimeLeft(), 1000);
    }

    /**
     * The clock since the start of the phone begins again, so the same time can come once more
     */
    @Test
    public void live_isOffAfterARestartOfThePhone() {
        save(createData(LINE, 5));
        for (int minutes : new int[]{0, 30}) {
            Settings.Global.putInt(activity.getContentResolver(), Settings.Global.BOOT_COUNT, 5);
            ArrivalsWidgetLive.turnOff(activity, widgetId);
            turnOn();
            ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes));
            assertTrue(getTimeLeft() > 0);

            Settings.Global.putInt(activity.getContentResolver(), Settings.Global.BOOT_COUNT, 6);
            assertEquals(0, getTimeLeft());
        }
    }

    /**
     * After a restart the clock since the start is smaller, and the saved end may be far ahead
     */
    @Test
    public void live_isOffWithAnEndTooFarAhead() {
        save(createData(LINE, 5));
        turnOn();
        String key = "live_end_" + widgetId;
        SharedPreferences settings = ArrivalsWidget.getSettings(activity);
        settings.edit().putLong(key, settings.getLong(key, 0) + 60000).commit();

        assertEquals(0, getTimeLeft());
    }

    @Test
    public void live_isNeverOnForTheMetro() {
        ArrivalsWidgetData data = createData(null, 5);
        data.station = new StationEntity("1", "3309", "СЕРДИКА", "", "", VehicleTypeEnum.METRO1, "");
        save(data);
        turnOn();
        assertEquals(0, getTimeLeft());

        save(new ArrivalsWidgetData(STATION, TestSupport.toLines(new VehicleEntity("M1", VehicleTypeEnum.METRO1, ""))));
        assertEquals(0, getTimeLeft());
        VehicleEntity metro1 = new VehicleEntity("M1", VehicleTypeEnum.METRO1, "");
        save(new ArrivalsWidgetData(STATION, Arrays.asList(metro1,
                new VehicleEntity("M2", VehicleTypeEnum.METRO2, ""))));
        assertEquals(0, getTimeLeft());
        save(new ArrivalsWidgetData(STATION, Arrays.asList(metro1, LINE)));
        assertTrue(getTimeLeft() > 0);
        save(createData(LINE, 5));
        assertTrue(getTimeLeft() > 0);
    }

    /**
     * More lines have a close vehicle almost always, so they are not loaded as often as a single one
     */
    @Test
    public void live_severalLinesAreLoadedAsAllLines() {
        long[] seconds = new long[3];
        int place = 0;
        for (List<VehicleEntity> lines : Arrays.asList(Collections.singletonList(LINE),
                Arrays.asList(LINE, new VehicleEntity("11", VehicleTypeEnum.BUS, "")),
                Collections.<VehicleEntity>emptyList())) {
            ArrivalsWidgetData data = createData(LINE, 2);
            data.lines = new ArrivalsWidgetData(STATION, lines).lines;
            seconds[place++] = data.getTimeToLoad(data.updatedAt, true) / 1000;
        }
        assertEquals("30 40 40", seconds[0] + " " + seconds[1] + " " + seconds[2]);
    }

    @Test
    public void live_twoWidgetsDoNotChangeEachOther() {
        int first = widgetId;
        save(createData(LINE, 5));
        turnOn();
        widgetId = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        save(createData(LINE, 5));
        assertEquals(0, getTimeLeft());
        turnOn();
        ArrivalsWidgetLive.turnOff(activity, first);
        assertTrue(getTimeLeft() > 0);

        new ArrivalsWidget().onDeleted(activity, new int[]{widgetId});
        assertEquals(Collections.emptyMap(), ArrivalsWidget.getSettings(activity).getAll().keySet().stream()
                .filter(key -> key.startsWith("live_end_") || key.startsWith("live_boot_"))
                .collect(Collectors.toMap(key -> key, key -> key)));
    }

    @Test
    public void live_turningOnLoadsAtOnce() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 30));
        shiftData(3);
        ArrivalsWidget.setLive(activity, widgetId, true);
        waitForLoads();
        // They are just loaded
        assertEquals(0, getLoads());

        ArrivalsWidget.setLive(activity, widgetId, false);
        shiftData(7);
        ArrivalsWidget.setLive(activity, widgetId, true);
        waitForLoads();
        assertEquals(1, getLoads());
    }

    @Test
    public void live_manyQuickChangesStartOneLoad() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 30));
        shiftData(10);
        for (int i = 0; i < 11; i++) {
            ArrivalsWidget.setLive(activity, widgetId, i % 2 == 0);
        }
        waitForLoads();

        assertEquals(1, getLoads());
        assertTrue(getTimeLeft() > 0);
    }

    @Test
    public void live_turningOffLoadsNothing() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 30));
        turnOn();
        // Also old arrivals are not loaded at this moment
        shiftData(200);
        ArrivalsWidget.setLive(activity, widgetId, false);
        waitForLoads();

        assertEquals(0, getLoads());
        assertEquals(0, getTimeLeft());
    }

    @Test
    public void live_aChangeDuringALoadKeepsItsResult() {
        FakeTransportSite.answer(200, createAnswer(5));
        AtomicBoolean isChanged = new AtomicBoolean();
        FakeTransportSite.beforeAnswer(() -> {
            FakeTransportSite.beforeAnswer(null);
            ArrivalsWidget.setLive(activity, widgetId, true);
            isChanged.set(true);
        });
        save(createData(LINE, 30));
        shiftData(300);
        update();

        assertTrue(isChanged.get());
        assertEquals("5", getText(R.id.arrivals_widget_minutes));
        assertTrue(getTimeLeft() > 0);
        assertEquals(1, getLoads());
    }

    @Test
    public void sign_aTapTurnsTheLiveModeOnAndOff() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 30));
        setLocked(true);
        update();
        setLocked(false);
        shiftData(30);

        tapSign();
        assertTrue(getTimeLeft() > 0);
        assertEquals(1, getLoads());
        assertEquals(R.drawable.arrivals_widget_live_words_on, getSignIcon());

        tapSign();
        assertEquals(0, getTimeLeft());
        assertEquals(1, getLoads());
        assertEquals(R.drawable.arrivals_widget_live_words_off, getSignIcon());
    }

    @Test
    public void sign_tenQuickTapsMakeAtMostOneMoreLoad() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 30));
        setLocked(true);
        update();
        setLocked(false);
        shiftData(30);

        for (int i = 0; i < 10; i++) {
            tapSign();
        }

        assertEquals(1, getLoads());
        assertEquals(0, getTimeLeft());
    }

    @Test
    public void sign_theNameStaysWhenTheModeIsTurnedOn() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 30));
        update();
        String number = getText(R.id.arrivals_widget_station_number);
        tapSign();

        assertTrue(getTimeLeft() > 0);
        assertEquals(STATION.getName(), getText(R.id.arrivals_widget_station));
        assertEquals(number, getText(R.id.arrivals_widget_station_number));
        // Nothing has to be drawn again after 8 seconds
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() > 8000 || getAlarmDelay() >= getMillisToTheMinute() - 1000);
    }

    @Test
    public void live_screenIsOff_nothingIsLoaded() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        turnOn();
        setScreenOn(false);

        assertNothingIsLoadedForAnHour();
    }

    @Test
    public void live_phoneIsLocked_nothingIsLoaded() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        turnOn();
        setLocked(true);

        assertNothingIsLoadedForAnHour();
    }

    @Test
    public void live_screensaver_nothingIsLoadedByItself() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        turnOn();
        update();
        activity.sendBroadcast(new Intent(Intent.ACTION_DREAMING_STARTED));

        assertNothingIsLoadedForAnHour();
    }

    /**
     * The hour goes on while the screen is off
     */
    @Test
    public void normalMode_phoneIsNotUsed_nothingIsLoaded() {
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        update();
        FakeTransportSite.REQUESTS.clear();
        setScreenOn(false);
        assertNothingIsLoadedForAnHour();

        // The phone is locked while its screen is off. Otherwise the turning on is also an unlock.
        setLocked(true);
        setScreenOn(true);
        assertNothingIsLoadedForAnHour();

        setLocked(false);
        activity.sendBroadcast(new Intent(Intent.ACTION_DREAMING_STARTED));
        assertNothingIsLoadedForAnHour();
    }

    @Test
    public void live_endsAlsoWhileTheScreenIsOff() {
        save(createData(LINE, 5));
        turnOn();
        setScreenOn(false);
        update();
        ShadowSystemClock.advanceBy(Duration.ofMinutes(61));
        setScreenOn(true);

        assertEquals(0, getTimeLeft());
    }

    @Test
    public void live_theWidgetIsDrawnAgainAtTheEnd() throws Exception {
        TestSupport.waitForTheMinute(20000);
        turnOn();
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3580));
        save(createData(LINE, 30));
        update();

        // The alarm may be delayed with up to 75%
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() <= 20000 / 1.75);
    }

    /**
     * The unlock is received, so the arrivals that are older than a minute are loaded at once
     */
    @Test
    public void unlock_arrivalsOlderThanAMinuteAreLoaded() {
        FakeTransportSite.answer(200, createAnswer(30));
        for (boolean isLive : new boolean[]{false, true}) {
            for (int age : new int[]{59, 61}) {
                FakeTransportSite.REQUESTS.clear();
                // It is far, so the live mode doesn't load it by its time
                save(createData(LINE, 30));
                ArrivalsWidgetLive.turnOff(activity, widgetId);
                if (isLive) {
                    turnOn();
                }
                update();
                shiftData(age);
                activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
                waitForLoads();

                assertEquals(isLive + " " + age, age > 60 ? 1 : 0, getLoads());
            }
        }
    }

    /**
     * The home screen sometimes keeps the old picture after an unlock. The second drawing is an alarm, so it
     * comes also if Android stops the process meanwhile.
     */
    @Test
    public void unlock_theWidgetIsDrawnOnceMoreAfterItsLoad() throws Exception {
        TestSupport.waitForTheMinute(30000);
        loadAfterAnUnlock();
        assertEquals(5000, getAlarmDelay(), 500);

        keepTheOldPicture();
        passTime(6);
        assertEquals("30", getText(R.id.arrivals_widget_minutes));
        assertEquals(1, getLoads());
        // Only once
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() > 6000);
    }

    @Test
    public void unlock_theSecondDrawingIsOnlyWhileThePhoneIsUsed() throws Exception {
        TestSupport.waitForTheMinute(30000);
        loadAfterAnUnlock();
        keepTheOldPicture();
        setScreenOn(false);
        passTime(6);
        assertNull(getText(R.id.arrivals_widget_minutes));
        assertEquals(1, getLoads());
    }

    @Test
    public void unlock_aNewerLoadOrANewUnlockCancelsTheSecondDrawing() throws Exception {
        TestSupport.waitForTheMinute(40000);
        loadAfterAnUnlock();
        passTime(3);
        tapRefresh();
        assertEquals(2, getLoads());
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() > 6000);

        // The five seconds start again after the new unlock
        shiftData(100);
        activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        waitForLoads();
        passTime(3);
        shiftData(100);
        activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        waitForLoads();
        assertEquals(4, getLoads());
        assertEquals(5000, getAlarmDelay(), 500);
        assertEquals(1, getAlarms().getScheduledAlarms().size());
    }

    /**
     * The check may see the unlock before the message of Android for it. Then this message comes after the load.
     */
    @Test
    public void unlock_aLateMessageForItKeepsTheSecondDrawing() throws Exception {
        TestSupport.waitForTheMinute(30000);
        loadAfterAnUnlock();
        activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        waitForLoads();
        assertEquals(1, getLoads());
        assertEquals(5000, getAlarmDelay(), 500);

        keepTheOldPicture();
        passTime(6);
        assertEquals("30", getText(R.id.arrivals_widget_minutes));
        assertEquals(1, getLoads());
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() > 6000);
    }

    /**
     * The home screen may keep the old minutes also when the arrivals are too new for a load
     */
    @Test
    public void unlockWithoutALoad_theWidgetIsDrawnOnceMore() throws Exception {
        TestSupport.waitForTheMinute(30000);
        FakeTransportSite.answer(200, createAnswer(30));
        save(createData(LINE, 30));
        update();
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() > 6000);
        activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        waitForLoads();
        assertEquals(5000, getAlarmDelay(), 500);

        keepTheOldPicture();
        passTime(6);
        assertEquals("30", getText(R.id.arrivals_widget_minutes));
        assertEquals(0, getLoads());
        assertTrue("Delay: " + getAlarmDelay(), getAlarmDelay() > 6000);
    }

    private void loadAfterAnUnlock() {
        FakeTransportSite.answer(200, createAnswer(30));
        save(createData(LINE, 30));
        setLocked(true);
        update();
        shiftData(100);
        setLocked(false);
        activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        waitForLoads();
        assertEquals(1, getLoads());
        assertEquals("30", getText(R.id.arrivals_widget_minutes));
    }

    /**
     * Draw something else, as if the home screen has not shown the last drawing
     */
    private void keepTheOldPicture() {
        AppWidgetManager.getInstance(activity).updateAppWidget(widgetId,
                ArrivalsWidgetRenderer.createChooseViews(activity, widgetId));
        assertNull(getText(R.id.arrivals_widget_minutes));
    }

    /**
     * The process was stopped meanwhile, so only the alarm is left. It knows that the phone was not
     * used.
     */
    @Test
    public void unlockWithoutAMessage_arrivalsOlderThanAMinuteAreLoaded() {
        FakeTransportSite.answer(200, createAnswer(30));
        save(createData(LINE, 30));
        setLocked(true);
        update();
        shiftData(100);
        setLocked(false);
        passTime(5);
        assertEquals(1, getLoads());

        // While the phone is used all the time they are not loaded
        shiftData(100);
        passTime(35);
        assertEquals(1, getLoads());
    }

    /**
     * The arrivals are not yet old for the normal mode, but they are older than a minute
     */
    @Test
    public void unlockSeenByAWaitingCheck_arrivalsOlderThanAMinuteAreLoaded() {
        FakeTransportSite.answer(200, createAnswer(30));
        save(createData(LINE, 30));
        setLocked(true);
        update();
        shiftData(100);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5100));
        waitForLoads();
        assertEquals(0, getLoads());

        setLocked(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        waitForLoads();
        assertEquals(1, getLoads());
    }

    /**
     * The check has seen the lock screen, so it has loaded nothing. The next one is 5 seconds later.
     */
    @Test
    public void unlockWhileACheckDraws_theArrivalsAreLoadedAtOnce() {
        FakeTransportSite.answer(200, createAnswer(30));
        save(createData(LINE, 30));
        setLocked(true);
        update();
        shiftData(100);

        Intent check = shadowOf(getAlarms().peekNextScheduledAlarm().operation).getSavedIntent();
        ArrivalsWidget widget = new ArrivalsWidget();
        ReflectionHelpers.callInstanceMethod(widget, "setPendingResult",
                from(BroadcastReceiver.PendingResult.class, ReflectionHelpers.callStaticMethod(
                        ShadowBroadcastPendingResult.class, "create", from(int.class, 0), from(String.class, null),
                        from(Bundle.class, null), from(boolean.class, false))));
        widget.onReceive(new ContextWrapper(activity) {
            @Override
            public Object getSystemService(String name) {
                // The next check is planned after the look at the lock screen
                if (Context.ALARM_SERVICE.equals(name)) {
                    setLocked(false);
                }
                return super.getSystemService(name);
            }
        }, check);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        waitForLoads();
        assertEquals(1, getLoads());

        // The next check has nothing to load
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5000));
        waitForLoads();
        assertEquals(1, getLoads());
    }

    /**
     * The alarm comes at any moment around the turning on of the screen and the unlock.
     * Android 14+ may hold the message for the unlock back.
     */
    @Test
    public void unlock_isNoticedInASecondWheneverTheAlarmComes() {
        StringBuilder late = new StringBuilder();
        for (boolean isMessageOnTime : new boolean[]{true, false}) {
            for (int alarm = -3000; alarm < 4000; alarm += 250) {
                if (!isLoadedInASecond(alarm, isMessageOnTime)) {
                    late.append("\nThe alarm is ").append(alarm).append(" ms after the turning on, the message is ")
                            .append(isMessageOnTime ? "on time" : "held back");
                }
            }
        }
        assertEquals("", late.toString());
    }

    /**
     * The unlock is 3 seconds after the screen is turned on
     *
     * @param alarm the time of the alarm after the screen is turned on, in milliseconds
     */
    private boolean isLoadedInASecond(int alarm, boolean isMessageOnTime) {
        FakeTransportSite.reset();
        FakeTransportSite.answer(200, createAnswer(30));
        save(createData(LINE, 30));
        setLocked(true);
        setScreenOn(false);
        update();
        shiftData(100);
        ShadowAlarmManager.setAutoSchedule(false);
        for (int time = -3000; time < 4000; time += 50) {
            if (time == 0) {
                setScreenOn(true);
            }
            if (time == 3000) {
                setLocked(false);
                if (isMessageOnTime) {
                    activity.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
                }
            }
            if (time == alarm) {
                getAlarms().fireAlarm(getAlarms().peekNextScheduledAlarm());
                ShadowAlarmManager.setAutoSchedule(true);
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
            waitForLoads();
        }
        ShadowAlarmManager.setAutoSchedule(true);
        return getLoads() > 0;
    }

    /**
     * After an alarm with the screen off there is a message until the next alarm. Android holds this alarm until the
     * screen is turned on, so no moment between the two is lost.
     */
    @Test
    public void screenIsTurnedOnAtAnyMomentAfterAnAlarm_theUnlockIsNoticedInASecond() {
        StringBuilder late = new StringBuilder();
        for (int screenOn = 0; screenOn <= 12000; screenOn += 250) {
            FakeTransportSite.reset();
            FakeTransportSite.answer(200, createAnswer(30));
            save(createData(LINE, 30));
            setLocked(true);
            setScreenOn(false);
            ShadowAlarmManager.setAutoSchedule(false);
            update();
            shiftData(100);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(screenOn));
            waitForLoads();

            setScreenOn(true);
            if (getAlarmDelay() <= 0) {
                getAlarms().fireAlarm(getAlarms().peekNextScheduledAlarm());
            }
            ShadowAlarmManager.setAutoSchedule(true);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            waitForLoads();
            assertEquals(0, getLoads());
            setLocked(false);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            waitForLoads();
            if (getLoads() == 0) {
                late.append("\nThe screen is on ").append(screenOn).append(" ms after the alarm");
            }
        }
        assertEquals("", late.toString());
    }

    /**
     * The device sleeps while the message waits for the screen. Then the next check is long due, and it keeps the
     * device awake until the message ends. With the screen on the unlock is noticed as usual.
     */
    @Test
    public void deviceSleepsWhileAMessageWaits_theMessageEndsInASecondAfterIt() {
        for (boolean isScreenOnAfterIt : new boolean[]{false, true}) {
            FakeTransportSite.reset();
            FakeTransportSite.answer(200, createAnswer(30));
            save(createData(LINE, 30));
            setLocked(true);
            setScreenOn(false);
            ShadowAlarmManager.setAutoSchedule(false);
            update();
            shiftData(100);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            assertTrue(isWaitingForScreen());

            ShadowSystemClock.simulateDeepSleep(Duration.ofMinutes(10));
            assertTrue(getAlarmDelay() < 0);
            if (isScreenOnAfterIt) {
                setScreenOn(true);
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            waitForLoads();
            assertFalse("Screen on: " + isScreenOnAfterIt, isWaitingForScreen());
            assertEquals(0, getLoads());

            if (isScreenOnAfterIt) {
                setLocked(false);
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
                waitForLoads();
                assertEquals(1, getLoads());
            } else {
                // The check has waited for the end of the message. It plans the next one and starts a new message.
                getAlarms().fireAlarm(getAlarms().peekNextScheduledAlarm());
                waitForLoads();
                assertEquals(9000, getAlarmDelay(), 500);
                assertTrue(isWaitingForScreen());
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
                assertFalse(isWaitingForScreen());
            }
            ShadowAlarmManager.setAutoSchedule(true);
        }
    }

    @Test
    public void screenIsOff_oneMessageWaitsForAllWidgets() {
        int otherId = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        save(createData(LINE, 5));
        ArrivalsWidget.getSettings(activity).edit().putString(String.valueOf(otherId), getJson()).commit();
        setLocked(true);
        setScreenOn(false);
        ShadowAlarmManager.setAutoSchedule(false);
        int before = countScreenMessages();
        update();
        activity.sendBroadcast(ArrivalsWidget.createUpdateIntent(activity, otherId));
        waitForLoads();
        assertEquals(1, countScreenMessages() - before);
        assertTrue(isWaitingForScreen());

        // It ends by itself after the time of the next alarm, and only that one starts it again
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9));
        assertTrue(isWaitingForScreen());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertFalse(isWaitingForScreen());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5));
        assertEquals(1, countScreenMessages() - before);

        // It ends at once when the screen is turned on
        update();
        assertEquals(2, countScreenMessages() - before);
        setScreenOn(true);
        waitForLoads();
        assertFalse(isWaitingForScreen());
        assertEquals(2, countScreenMessages() - before);
        assertEquals(0, getLoads());
    }

    /**
     * The older versions give the message for the unlock, and in the battery saver nothing is loaded
     */
    @Test
    public void screenIsOff_nothingWaitsForItOnAndroid13() {
        save(createData(LINE, 5));
        setLocked(true);
        setScreenOn(false);
        int before = countScreenMessages();
        int sdk = Build.VERSION.SDK_INT;
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", Build.VERSION_CODES.TIRAMISU);
        try {
            update();
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdk);
        }
        assertEquals(before, countScreenMessages());

        update();
        assertEquals(before + 1, countScreenMessages());
    }

    @Test
    public void screenIsOffInTheBatterySaver_nothingWaitsForIt() {
        save(createData(LINE, 5));
        setSavingBattery(true);
        setLocked(true);
        setScreenOn(false);
        int before = countScreenMessages();
        update();
        assertEquals(before, countScreenMessages());
    }

    private static boolean isWaitingForScreen() {
        return ReflectionHelpers.getStaticField(ArrivalsWidget.class, "isWaitingForScreen");
    }

    private int countScreenMessages() {
        return (int) shadowOf(activity.getApplication()).getBroadcastIntents().stream()
                .filter(intent -> "bg.znestorov.sofbus24.widget.SCREEN_OFF".equals(intent.getAction())).count();
    }

    /**
     * For some milliseconds around the unlock Android 17 says that the phone is unlocked, and then again that
     * it is locked
     */
    @Test
    @Config(shadows = UnlockedForAMoment.class)
    public void unlock_isNoticedAlsoWithTwoAnswersOfAndroid() {
        // The alarm comes at any moment of the last 5 seconds before the unlock
        StringBuilder late = new StringBuilder();
        for (int alarm = 0; alarm <= 4900; alarm += 100) {
            for (int unlocked = 1; unlocked <= 4; unlocked++) {
                if (!isLoadedWithTwoAnswers(alarm, unlocked)) {
                    late.append("\nThe alarm is ").append(alarm).append(" ms before the unlock, and the answer ")
                            .append(unlocked + 1).append(" is locked");
                }
            }
        }
        assertEquals("", late.toString());
    }

    /**
     * @param unlocked the number of answers that the phone is unlocked, before the one that it is locked
     */
    private boolean isLoadedWithTwoAnswers(int alarm, int unlocked) {
        FakeTransportSite.reset();
        FakeTransportSite.answer(200, createAnswer(30));
        save(createData(LINE, 30));
        setLocked(true);
        update();
        shiftData(100);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5000 + alarm));
        waitForLoads();
        assertEquals(0, getLoads());

        UnlockedForAMoment.answers = unlocked;
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        waitForLoads();
        UnlockedForAMoment.answers = 0;
        setLocked(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700));
        waitForLoads();
        return getLoads() > 0;
    }

    /**
     * Gives the answer "unlocked" some times, and then the usual one
     */
    @Implements(KeyguardManager.class)
    public static class UnlockedForAMoment extends ShadowKeyguardManager {

        private static volatile int answers;

        @Implementation
        @Override
        protected boolean isKeyguardLocked() {
            if (answers > 0) {
                answers--;
                return false;
            }
            return super.isKeyguardLocked();
        }
    }

    /**
     * An hour with the screen on and a vehicle of the line every 10 minutes. The times of the
     * vehicles are whole minutes of the clock of the computer, so the numbers differ a little from
     * one run to the next one.
     */
    @Test
    public void oneHourOfUse() {
        for (VehicleEntity line : new VehicleEntity[]{LINE, null}) {
            int normal = countLoadsInAnHour(line, false);
            int live = countLoadsInAnHour(line, true);
            String lines = line == null ? "All lines" : "One line";
            System.out.println(lines + ": " + normal + " requests in an hour, " + live + " in the live mode");

            assertTrue(lines + ": " + normal, normal >= 18 && normal <= 21);
            assertTrue(lines + ": " + live, line == null ? live >= 40 && live <= 70 : live >= 60 && live <= 95);
        }
    }

    private int countLoadsInAnHour(VehicleEntity line, boolean isLive) {
        ArrivalsWidgetLive.turnOff(activity, widgetId);
        FakeTransportSite.reset();
        save(createData(line, 10, 20, 30));
        if (isLive) {
            turnOn();
        }
        update();
        for (int second = 1; second <= 3600; second++) {
            int minutes = (600 - second % 600 + 59) / 60;
            FakeTransportSite.clearAnswers();
            FakeTransportSite.answer(200, createAnswer(minutes, minutes + 10, minutes + 20));
            passTime(1);
        }

        return getLoads();
    }

    private void turnOn() {
        ArrivalsWidgetLive.turnOn(activity, widgetId);
    }

    private void tapSign() {
        assertTrue(widgets.getViewFor(widgetId).findViewById(R.id.arrivals_widget_live).performClick());
        waitForLoads();
    }

    private int getSignIcon() {
        ImageView sign = widgets.getViewFor(widgetId).findViewById(R.id.arrivals_widget_live_sign);
        return shadowOf(sign.getDrawable()).getCreatedFromResId();
    }

    private long getTimeLeft() {
        return ArrivalsWidgetLive.getTimeLeft(activity, widgetId, getData());
    }

    /**
     * Check that the arrivals are loaded once in every interval
     */
    private void assertLoads(VehicleEntity line, int vehicleMinutes, int seconds) {
        FakeTransportSite.reset();
        FakeTransportSite.answer(200, createAnswer(vehicleMinutes));
        save(createData(line, vehicleMinutes));
        update();
        for (int i = 0; i < 3; i++) {
            assertSecondsToLoad(seconds, seconds);
        }
    }

    /**
     * Check when the next load is. The alarms are not shorter than 5 seconds, so it may be later.
     */
    private void assertSecondsToLoad(int min, int max) {
        // The clock of the computer goes on during the test, so the seconds of the test alone are not enough
        long seconds;
        long lastAge;
        do {
            lastAge = getAge();
            passTime(1);
            seconds = lastAge / 1000 + 1;
        } while (getAge() > lastAge && seconds < 1000);
        // On a busy computer the last second of the test takes more time, and the load is somewhere in it
        long latest = seconds + lastSecondMs / 1000;
        assertTrue("Seconds: " + seconds + " to " + latest, latest >= min - 1 && seconds <= max + 6);
    }

    /**
     * Get the time from the last load
     */
    private static long getMillisToTheMinute() {
        return 60000 - System.currentTimeMillis() % 60000;
    }

    private long getAge() {
        return System.currentTimeMillis() - getData().checkedAt;
    }

    private void assertNothingIsLoadedForAnHour() {
        shiftData(24 * 60 * 60);
        for (int i = 0; i < 2; i++) {
            update();
            passTime(30 * 60);
        }
        activity.sendBroadcast(new Intent(activity, ArrivalsWidget.class)
                .setAction("bg.znestorov.sofbus24.widget.LOAD")
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        waitForLoads();

        assertEquals(Collections.emptyList(), FakeTransportSite.REQUESTS);
        // The next check is planned, so the phone may be used again
        assertEquals(1, getAlarms().getScheduledAlarms().size());
    }

    /**
     * The number of the stop may get a place in the other widget or lose it, see {@link SameNameTest}. The
     * saved minutes are changed without a drawing, so the new ones show that it is drawn. They are old
     * enough for a load.
     */
    @Test
    public void sameName_theOtherWidgetIsDrawnAtOnceAndWithoutALoad() {
        FakeTransportSite.answer(200, createAnswer(5));
        int first = widgetId;
        save(createData("0010", "14-ТИ ДКЦ", 5));
        update();

        // The second one is added
        int second = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        saveWithoutDrawing(first, 6);
        widgetId = second;
        openSettings(createData("0011", "14-ТИ ДКЦ", 5)).findViewById(R.id.arrivals_widget_setup_save)
                .performClick();
        waitForLoads();
        assertEquals("6", getMinutes(first));
        assertEquals(0, getLoads());

        // It is changed to a stop with another name
        widgetId = second;
        Activity settings = openSettings(getData());
        chooseStation(settings, STATION);
        saveWithoutDrawing(first, 7);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals("ПЛ. ОРЛОВ МОСТ", getData().station.getName());
        assertEquals("7", getMinutes(first));
        // Only the new stop is loaded
        assertEquals(1, getLoads());

        // Now their names are different, so its settings do not draw the first one
        widgetId = second;
        settings = openSettings(getData());
        saveWithoutDrawing(first, 8);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals("7", getMinutes(first));

        // It is changed to a stop with the same name, and then it is removed
        widgetId = second;
        settings = openSettings(getData());
        chooseStation(settings, createData("0011", "14-ТИ ДКЦ", 5).station);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        waitForLoads();
        assertEquals("8", getMinutes(first));
        saveWithoutDrawing(first, 9);
        new ArrivalsWidget().onDeleted(activity, new int[]{second});
        assertEquals("9", getMinutes(first));
        assertEquals(2, getLoads());
    }

    private static void chooseStation(Activity settings, StationEntity station) {
        ListView stations = settings.findViewById(R.id.arrivals_widget_setup_stations);
        stations.setAdapter(new ArrivalsWidgetStationAdapter(settings,
                ArrivalsWidgetStation.create(settings, Collections.singletonList(station)), false));
        stations.performItemClick(null, 0, 0);
    }

    /**
     * The names are in the new language after a load, and the widgets are loaded one after another
     */
    @Test
    public void sameName_isFoundAlsoAfterANewLanguage() {
        FakeTransportSite.answer(200, createAnswer(5));
        int first = widgetId;
        save(createData("0010", "14-ТИ ДКЦ", 5));
        int second = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        widgetId = second;
        save(createData("0011", "14-ТИ ДКЦ", 5));
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        for (int id : new int[]{first, second}) {
            widgetId = id;
            if (id == second) {
                saveWithoutDrawing(first, 9);
            }
            tapRefresh();
        }
        assertEquals("9", getMinutes(first));
        assertEquals(2, getLoads());
    }

    private static ArrivalsWidgetData createData(String number, String name, int minutes) {
        ArrivalsWidgetData data = createData(null, minutes);
        data.station = new StationEntity("1", number, name, "", "", VehicleTypeEnum.BTT, "");
        return data;
    }

    private void saveWithoutDrawing(int id, int minutes) {
        int lastId = widgetId;
        widgetId = id;
        StationEntity station = getData().station;
        ArrivalsWidgetData changed = createData(station.getNumber(), station.getName(), minutes);
        changed.checkedAt -= 240 * 1000;
        save(changed);
        widgetId = lastId;
    }

    private String getMinutes(int id) {
        widgetId = id;
        return getText(R.id.arrivals_widget_minutes);
    }

    /**
     * The update that the system sends on every 30 minutes
     */
    private void update() {
        activity.sendBroadcast(ArrivalsWidget.createUpdateIntent(activity, widgetId));
        waitForLoads();
    }

    /**
     * Click the button of the widget. If it is not drawn yet, the data is new, so only this click loads it.
     */
    private void tapRefresh() {
        if (getText(R.id.arrivals_widget_refresh) == null) {
            update();
        }
        assertTrue(widgets.getViewFor(widgetId).findViewById(R.id.arrivals_widget_refresh).performClick());
        waitForLoads();
    }

    private void startWithOtherSettings() {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_TIME_TYPE, Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL)
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        String hour = getTime(System.currentTimeMillis(), 5);
        FakeTransportSite.answer(200, createAnswer(5));
        save(createData(LINE, 5));
        tapRefresh();
        assertEquals(hour, getText(R.id.arrivals_widget_minutes));
        assertEquals("PL. ORLOV MOST", getText(R.id.arrivals_widget_station));
        assertEquals(1, getLoads());
    }

    /**
     * Take the start before the test does something. If it is taken at the end, the minute may be a new one
     */
    private static String getTime(long startMs, int minutes) {
        return new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(startMs + minutes * 60000L));
    }

    /**
     * Get the screens that a tap on the widget opens, starting from the lowest one
     */
    private List<Intent> tapWidget() {
        shadowOf(activity.getApplication()).clearNextStartedActivities();
        widgets.getViewFor(widgetId).findViewById(android.R.id.background).performClick();

        List<Intent> intents = new ArrayList<>();
        for (Intent intent; (intent = shadowOf(activity.getApplication()).getNextStartedActivity()) != null; ) {
            // The last started one is received first
            intents.add(0, intent);
        }
        return intents;
    }

    /**
     * Get the files that a section of the backup rules excludes
     */
    private List<String> getExcluded(int xmlId, String section) throws Exception {
        List<String> excluded = new ArrayList<>();
        String parent = null;
        try (XmlResourceParser parser = activity.getResources().getXml(xmlId)) {
            for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (event == XmlPullParser.START_TAG && !"exclude".equals(parser.getName())) {
                    parent = parser.getName();
                } else if (event == XmlPullParser.START_TAG && section.equals(parent)) {
                    excluded.add(parser.getAttributeValue(null, "domain") + "/"
                            + parser.getAttributeValue(null, "path"));
                }
            }
        }
        return excluded;
    }

    /**
     * The clock of the computer can't be changed, so change the saved times. The alarms are real.
     * On a busy computer a second of the test takes some time, and the saved times get old by it too.
     */
    private void passTime(int seconds) {
        for (int i = 0; i < seconds; i++) {
            long startedAt = System.currentTimeMillis();
            shiftDataMs(Math.max(0, 1000 - lastSecondMs));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            waitForLoads();
            lastSecondMs = System.currentTimeMillis() - startedAt;
        }
    }

    private void shiftData(int seconds) {
        shiftDataMs(seconds * 1000L);
    }

    private void shiftDataMs(long ms) {
        JsonObject data = JsonParser.parseString(getJson()).getAsJsonObject();
        shift(data, "updatedAt", ms);
        shift(data, "checkedAt", ms);
        for (JsonElement arrival : data.getAsJsonArray("arrivals")) {
            shift(arrival.getAsJsonObject(), "time", ms);
        }
        save(ArrivalsWidgetData.fromJson(data.toString()));
    }

    private static void shift(JsonObject object, String key, long ms) {
        object.addProperty(key, object.get(key).getAsLong() - ms);
    }

    private void waitForLoads() {
        shadowOf(Looper.getMainLooper()).idle();
        for (boolean isFound = true; isFound; ) {
            isFound = false;
            for (Thread thread : Thread.getAllStackTraces().keySet()) {
                if ("ArrivalsWidget".equals(thread.getName())) {
                    isFound = true;
                    try {
                        thread.join();
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private void setLocked(boolean isLocked) {
        if (isLocked) {
            // A real phone is locked by turning its screen off
            ReflectionHelpers.setStaticField(ArrivalsWidget.class, "unlockedAt", 0L);
        }
        shadowOf((KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(isLocked);
    }

    private void setScreenOn(boolean isOn) {
        shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE)).turnScreenOn(isOn);
        // Android says that the display is changed
        ShadowDisplayManager.changeDisplay(Display.DEFAULT_DISPLAY, isOn ? "+notnight" : "+night");
    }

    private ShadowAlarmManager getAlarms() {
        return shadowOf((AlarmManager) activity.getSystemService(Context.ALARM_SERVICE));
    }

    private long getAlarmDelay() {
        return getAlarms().peekNextScheduledAlarm().getTriggerAtMs() - SystemClock.elapsedRealtime();
    }

    private static int getLoads() {
        return Collections.frequency(FakeTransportSite.REQUESTS, "arrivals");
    }

    private void save(ArrivalsWidgetData data) {
        ArrivalsWidget.getSettings(activity).edit().putString(String.valueOf(widgetId), data.toJson()).commit();
    }

    private String getJson() {
        return ArrivalsWidget.getSettings(activity).getString(String.valueOf(widgetId), null);
    }

    private ArrivalsWidgetData getData() {
        return ArrivalsWidgetData.fromJson(getJson());
    }

    private String getText(int viewId) {
        View view = widgets.getViewFor(widgetId).findViewById(viewId);
        for (View parent = view; parent != null; parent = parent.getParent() instanceof View
                ? (View) parent.getParent() : null) {
            if (parent.getVisibility() != View.VISIBLE) {
                return null;
            }
        }
        return view == null ? null : ((TextView) view).getText().toString();
    }

    private static long getInterval(boolean isOneLine, Integer nextVehicleMinutes, int errors, double random) {
        return ArrivalsWidgetData.getLoadInterval(isOneLine,
                nextVehicleMinutes == null ? null : nextVehicleMinutes * 60000L, errors, random, true) / 1000;
    }

    /**
     * Get the seconds to the next load for vehicles after some minutes
     */
    private static long getTimeToLoad(VehicleEntity line, int ageSeconds, int errors, Integer... minutes) {
        ArrivalsWidgetData data = createData(line, minutes);
        data.checkedAt = data.updatedAt - ageSeconds * 1000L;
        data.errors = errors;
        return data.getTimeToLoad(data.updatedAt, true) / 1000;
    }

    /**
     * Create arrivals that are just loaded, without a rounding to whole minutes
     */
    private static ArrivalsWidgetData createData(VehicleEntity line, Integer... minutes) {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, TestSupport.toLines(line));
        data.updatedAt = System.currentTimeMillis();
        data.checkedAt = data.updatedAt;
        VehicleEntity vehicle = new VehicleEntity("94", VehicleTypeEnum.BUS, "ТЕСТ");
        vehicle.setArrivalTimes(new ArrayList<>(Collections.nCopies(minutes.length, "10:00")));
        data.setArrivals(Collections.singletonList(vehicle));

        JsonObject json = JsonParser.parseString(data.toJson()).getAsJsonObject();
        for (int i = 0; i < minutes.length; i++) {
            json.getAsJsonArray("arrivals").get(i).getAsJsonObject()
                    .addProperty("time", data.updatedAt + minutes[i] * 60000L);
        }
        return ArrivalsWidgetData.fromJson(json.toString());
    }

    private static String createAnswer(Integer... minutes) {
        return "{\"A94\":{\"name\":\"94\",\"ext_id\":\"A94\",\"type\":1,\"route_name\":\"СТАНЦИЯ - ТЕСТ\","
                + "\"last_stop\":\"A0682\",\"details\":[" + Arrays.stream(minutes)
                .map(minute -> "{\"t\":" + minute + "}").collect(Collectors.joining(",")) + "]}}";
    }

}
