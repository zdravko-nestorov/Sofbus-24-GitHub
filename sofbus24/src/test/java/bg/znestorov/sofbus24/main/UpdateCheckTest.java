package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.location.LocationManager;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Looper;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.about.UpdateApplicationDialog;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.UpdateTypeEnum;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.updates.check.CheckForUpdatesAsync;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Tests with the check for a new version at the start of the application
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = {UpdateCheckTest.FakeUpdateSite.class, UpdateCheckTest.FakeCookies.class})
public class UpdateCheckTest {

    private static final List<UpdateTypeEnum> ONE_CHECK = Arrays.asList(UpdateTypeEnum.APP, UpdateTypeEnum.DB);
    // More tasks than any screen needs
    private static final int MAX_TASKS = 30;

    // The background tasks wait here, until the test runs them
    private final Deque<Runnable> tasks = new ArrayDeque<>();

    @Before
    public void setUp() {
        FakeUpdateSite.CHECKS.clear();
        FakeUpdateSite.answer = null;
        FakeUpdateSite.delay = new CountDownLatch(0);

        GlobalEntity application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setServicesAvailable(true);
        shadowOf((Application) application).grantPermissions(AppPermissions.MAP.getPermissions());

        ActivityManager.RunningTaskInfo task = new ActivityManager.RunningTaskInfo();
        task.topActivity = new ComponentName(application, HomeScreenSelect.class);
        shadowOf(application.getSystemService(ActivityManager.class)).setTasks(Collections.singletonList(task));

        // No location, so the task for DroidTrans ends at once
        LocationManager locationManager = application.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    @Test
    public void newVersion_isShownOnTheStandardHomeScreen() {
        assertNewVersionIsShown(0, Sofbus24.class);
    }

    @Test
    public void newVersion_isShownOnTheMap() {
        assertNewVersionIsShown(1, ClosestStationsMap.class);
    }

    @Test
    public void newVersion_isShownOnDroidTrans() {
        assertNewVersionIsShown(2, DroidTrans.class);
    }

    @Test
    public void noAnswer_isNotCheckedAgainOnTheSameScreen() {
        for (Class<? extends FragmentActivity> homeScreen
                : Arrays.asList(Sofbus24.class, ClosestStationsMap.class, DroidTrans.class)) {
            FakeUpdateSite.CHECKS.clear();
            ActivityController<? extends FragmentActivity> controller = open(homeScreen, homeScreenIntent(homeScreen));
            assertEquals(ONE_CHECK, FakeUpdateSite.CHECKS);

            // The system creates the screen again (a rotation or another theme)
            controller.recreate();
            runAllTasks();

            // The user comes back from another screen
            controller.pause().stop().restart().resume();
            runAllTasks();

            assertEquals(ONE_CHECK, FakeUpdateSite.CHECKS);
        }
    }

    @Test
    public void clearedMap_isNotCheckedAgain() {
        NavDrawerHomeScreenPreferences.setUserChoice(TestSupport.createActivity(), 1);
        HomeScreenSelect start = Robolectric.buildActivity(HomeScreenSelect.class).setup().get();
        ActivityController<? extends FragmentActivity> map = open(ClosestStationsMap.class,
                homeScreenIntent(ClosestStationsMap.class));
        ShadowActivity shadowStart = shadowOf((Activity) start);
        while (shadowStart.getNextStartedActivityForResult() != null) {
            // Only the map after "Clear" is needed
        }

        map.get().onOptionsItemSelected(new RoboMenuItem(R.id.action_gm_map_clear));
        open(ClosestStationsMap.class, shadowStart.getNextStartedActivityForResult().intent);

        assertEquals(ONE_CHECK, FakeUpdateSite.CHECKS);
    }

    @Test
    public void screensOpenedFromTheMenu_doNotCheck() {
        TestSupport.createActivityWithStationsDb();

        open(ClosestStationsMap.class, new Intent());
        open(DroidTrans.class, new Intent());

        assertEquals(Collections.emptyList(), FakeUpdateSite.CHECKS);
    }

    @Test
    public void closedHomeScreen_theAnswerIsIgnored() {
        FakeUpdateSite.answer = newVersion();
        ActivityController<? extends FragmentActivity> controller = Robolectric.buildActivity(
                Sofbus24.class, homeScreenIntent(Sofbus24.class)).setup();

        controller.get().finish();
        controller.pause().stop().destroy();
        runAllTasks();

        assertEquals(ONE_CHECK, FakeUpdateSite.CHECKS);
    }

    @Test
    public void userIsAwayWhenTheSiteAnswers_theMessageIsShownOnTheNextStart() {
        FakeUpdateSite.answer = newVersion();
        ActivityController<? extends FragmentActivity> away = Robolectric.buildActivity(
                Sofbus24.class, homeScreenIntent(Sofbus24.class)).setup();
        away.pause().stop().saveInstanceState(new Bundle());
        runAllTasks();
        assertNull(findMessage(away));

        ActivityController<? extends FragmentActivity> next = open(Sofbus24.class, homeScreenIntent(Sofbus24.class));

        assertTrue(findMessage(next) instanceof UpdateApplicationDialog);
    }

    /**
     * For example the stations of the map and the arrivals are loaded one after another
     */
    @Test
    public void waitingForTheSite_theOtherTasksDoNotWait() throws Exception {
        ShadowPausedAsyncTask.reset();
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).get();
        CountDownLatch otherTask = new CountDownLatch(1);
        FakeUpdateSite.delay = new CountDownLatch(1);

        try {
            Utils.checkForUpdate(activity, UpdateTypeEnum.APP);
            Utils.checkForUpdate(activity, UpdateTypeEnum.DB);
            new AsyncTask<Void, Void, Void>() {
                @Override
                protected Void doInBackground(Void... params) {
                    otherTask.countDown();
                    return null;
                }
            }.execute();

            assertTrue(otherTask.await(5, TimeUnit.SECONDS));
        } finally {
            FakeUpdateSite.delay.countDown();
        }
    }

    @Test
    public void waitingForTheSite_theScreenCanRotate() {
        ActivityController<? extends FragmentActivity> controller = Robolectric.buildActivity(
                Sofbus24.class, homeScreenIntent(Sofbus24.class)).setup();

        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.get().getRequestedOrientation());
    }

    private void assertNewVersionIsShown(int userChoice, Class<? extends FragmentActivity> homeScreen) {
        FakeUpdateSite.answer = newVersion();
        NavDrawerHomeScreenPreferences.setUserChoice(TestSupport.createActivity(), userChoice);
        ActivityController<HomeScreenSelect> start = Robolectric.buildActivity(HomeScreenSelect.class).setup();
        ShadowActivity shadowStart = shadowOf((Activity) start.get());
        while (shadowStart.peekNextStartedActivityForResult() == null) {
            runNextTask();
        }
        Intent intent = shadowStart.getNextStartedActivityForResult().intent;
        assertEquals(homeScreen.getName(), intent.getComponent().getClassName());

        // The home screen covers the start screen, before the site answers
        start.pause();
        ActivityController<? extends FragmentActivity> controller = Robolectric.buildActivity(homeScreen, intent).setup();
        start.stop();
        runAllTasks();

        assertTrue(findMessage(controller) instanceof UpdateApplicationDialog);
        assertNull(findMessage(start));
        assertEquals(ONE_CHECK, FakeUpdateSite.CHECKS);
    }

    private static Intent homeScreenIntent(Class<? extends FragmentActivity> homeScreen) {
        return new Intent(RuntimeEnvironment.getApplication(), homeScreen)
                .putExtra(ClosestStationsMap.BUNDLE_IS_CS_MAP_HOME_SCREEN, true)
                .putExtra(DroidTrans.BUNDLE_IS_DROID_TRANS_HOME_SCREEN, true);
    }

    private ActivityController<? extends FragmentActivity> open(Class<? extends FragmentActivity> screen, Intent intent) {
        ActivityController<? extends FragmentActivity> controller = Robolectric.buildActivity(screen, intent).setup();
        runAllTasks();
        return controller;
    }

    private static Fragment findMessage(ActivityController<? extends FragmentActivity> controller) {
        return controller.get().getSupportFragmentManager().findFragmentByTag("dialogFragment");
    }

    private static ConfigEntity newVersion() {
        ConfigEntity config = new ConfigEntity();
        config.setVersionCode(Integer.MAX_VALUE);
        config.setVersionName("TEST");
        return config;
    }

    private void runAllTasks() {
        for (int i = 0; i < MAX_TASKS && !tasks.isEmpty(); i++) {
            runNextTask();
        }
    }

    private void runNextTask() {
        tasks.remove().run();
        // A task that cancels itself interrupts its thread, here this is the thread of the test
        Thread.interrupted();
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * The home screen prepares the cookies for the arrivals, but the tests do not need a network
     */
    @Implements(SkgtCookiesCacheUtils.class)
    public static class FakeCookies {

        @Implementation
        protected static void prepareCookies() {
        }
    }

    /**
     * Answers in the place of the site with the configuration, so the tests do not need a network
     */
    @Implements(CheckForUpdatesAsync.class)
    public static class FakeUpdateSite extends ShadowPausedAsyncTask<Void, Void, ConfigEntity> {

        static final List<UpdateTypeEnum> CHECKS = Collections.synchronizedList(new ArrayList<>());
        static ConfigEntity answer;
        // The site answers after that
        static CountDownLatch delay;

        @RealObject
        private CheckForUpdatesAsync check;

        @Implementation
        protected ConfigEntity doInBackground(Void... params) throws InterruptedException {
            delay.await();
            CHECKS.add(ReflectionHelpers.getField(check, "updateType"));
            return answer;
        }
    }
}
