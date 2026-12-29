package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioGroup;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.closest.stations.map.LocationSourceDialog;
import bg.znestorov.sofbus24.databases.Sofbus24SQLite;
import bg.znestorov.sofbus24.droidtrans.DroidTransLoadInfo;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.home.screen.Sofbus24DatabaseErrorDialog;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.schedule.ScheduleLoadVehicles;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.HmsUtils;
import bg.znestorov.sofbus24.utils.activity.GooglePlayServicesErrorDialog;

/**
 * Tests with the start of the application
 */
@RunWith(RobolectricTestRunner.class)
public class HomeScreenSelectTest {

    private static final int STANDARD = 0;
    private static final int MAP = 1;
    private static final int DROIDTRANS = 2;
    // More tasks than any start needs
    private static final int MAX_TASKS = 30;

    // The background tasks wait here, until the test runs them
    private final Deque<Runnable> tasks = new ArrayDeque<>();
    private GlobalEntity application;
    private Intent lastHomeScreen;
    // The start screen with a message in the place of the map
    private ActivityController<HomeScreenSelect> messageController;

    @Before
    public void setUp() {
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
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
    public void startScreen_opensNoWebAddresses() {
        List<IntentFilter> filters = shadowOf(application.getPackageManager())
                .getIntentFiltersForActivity(new ComponentName(application, HomeScreenSelect.class));

        assertEquals(1, filters.size());
        assertTrue(filters.get(0).hasAction(Intent.ACTION_MAIN));
        assertEquals(0, filters.get(0).countDataSchemes());
    }

    @Test
    public void start_onlyTheStartDataIsLoaded() {
        chooseHomeScreen(STANDARD);
        startScreen();

        assertEquals(1, tasks.size());
    }

    @Test
    public void start_opensTheChosenHomeScreen() {
        chooseHomeScreen(STANDARD);
        assertEquals(homeScreens(Sofbus24.class), finishStart(startScreen()));

        chooseHomeScreen(MAP);
        assertEquals(homeScreens(ClosestStationsMap.class), finishStart(startScreen()));

        chooseHomeScreen(DROIDTRANS);
        assertEquals(homeScreens(DroidTrans.class), finishStart(startScreen()));
    }

    /**
     * New stops may be installed without a restart of the application
     */
    @Test
    public void start_loadsTheVehiclesFromTheCurrentDatabase() {
        for (int homeScreen : new int[]{STANDARD, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            finishStart(startScreen());
            DroidTransLoadInfo oldInfo = DroidTransLoadInfo.getInstance(TestSupport.createActivity());

            finishStart(startScreen());

            assertNotSame(oldInfo, DroidTransLoadInfo.getInstance(TestSupport.createActivity()));
        }
    }

    /**
     * The widget opens the stops after the damaged ones are deleted, so there is an empty database again
     */
    @Test
    public void damagedStops_areCopiedAgainEvenIfTheWidgetOpensThem() {
        chooseHomeScreen(STANDARD);
        finishStart(startScreen());
        assertTrue(application.deleteDatabase(Sofbus24SQLite.DB_NAME));
        openEmptyDatabase();

        ActivityController<HomeScreenSelect> controller = startScreen();
        for (int i = 0; i < MAX_TASKS && !tasks.isEmpty(); i++) {
            runNextTask();
            if (!application.getDatabasePath(Sofbus24SQLite.DB_NAME).exists()) {
                openEmptyDatabase();
            }
        }

        assertFalse(isErrorVisible(controller));
        assertEquals(homeScreens(Sofbus24.class), openedHomeScreens(controller.get()));
    }

    /**
     * The question and its big picture slow the start, so they are not created without a need
     */
    @Test
    public void start_showsOnlyTheBackgroundOfTheTheme() {
        chooseHomeScreen(STANDARD);
        assertEquals(Color.WHITE, startBackground());

        PreferenceManager.getDefaultSharedPreferences(application).edit()
                .putString(Constants.PREFERENCE_KEY_APP_THEME, "sofbusThemeDark").commit();
        assertEquals(application.getColor(R.color.app_dark_theme_background), startBackground());
    }

    /**
     * For example the first start after an update, when the database is copied
     */
    @Test
    public void slowStart_showsTheLoading() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();

        waitFor(HomeScreenSelect.LOADING_VIEW_DELAY / 2);
        assertFalse(isLoadingVisible(controller));

        waitFor(HomeScreenSelect.LOADING_VIEW_DELAY / 2);
        assertTrue(isLoadingVisible(controller));
        assertFalse(isQuestionVisible(controller));
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
    }

    @Test
    public void quickStart_doesNotShowTheLoading() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));

        waitFor(HomeScreenSelect.LOADING_VIEW_DELAY);

        assertFalse(isLoadingVisible(controller));
    }

    @Test
    public void closedWhileLoading_doesNotShowTheLoading() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();
        HomeScreenSelect activity = controller.get();
        controller.pause().stop().destroy();

        waitFor(HomeScreenSelect.LOADING_VIEW_DELAY);

        assertNull(activity.findViewById(R.id.sofbus24_loading));
    }

    @Test
    public void vehiclesWaitForTheLocation_showsTheLoading() {
        chooseHomeScreen(DROIDTRANS);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        runNextTask();

        assertFalse(isQuestionVisible(controller));
        assertEquals(View.VISIBLE, controller.get().findViewById(R.id.sofbus24_loading).getVisibility());
    }

    @Test
    public void question_staysWhenTheUserComesBack() {
        ActivityController<HomeScreenSelect> controller = startScreen();
        assertTrue(isQuestionVisible(controller));

        leave(controller);
        comeBack(controller);

        assertEquals(homeScreens(), finishStart(controller));
        assertTrue(isQuestionVisible(controller));
        assertFalse(NavDrawerHomeScreenPreferences.isUserHomeScreenChosen(controller.get()));
    }

    @Test
    public void question_answerOpensTheHomeScreen() {
        ActivityController<HomeScreenSelect> controller = startScreen();
        leave(controller);
        comeBack(controller);

        answerQuestion(controller, R.id.sofbus24_home_screen_map);

        assertFalse(isQuestionVisible(controller));
        assertEquals(homeScreens(ClosestStationsMap.class), finishStart(controller));
    }

    @Test
    public void recreatedWhileLoading_loadsAgain() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);

            // Before the first task, and between the two tasks
            for (int finishedTasks = 0; finishedTasks < 2; finishedTasks++) {
                ActivityController<HomeScreenSelect> controller = startScreen();
                HomeScreenSelect oldScreen = controller.get();
                for (int i = 0; i < finishedTasks; i++) {
                    runNextTask();
                }

                controller.recreate();

                assertEquals(1, finishStart(controller).size());
                assertEquals(homeScreens(), openedHomeScreens(oldScreen));
            }
        }
    }

    @Test
    public void recreatedAfterTheAnswer_loadsAgain() {
        ActivityController<HomeScreenSelect> controller = startScreen();
        answerQuestion(controller, R.id.sofbus24_home_screen_standard);

        controller.recreate();

        assertFalse(isQuestionVisible(controller));
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
    }

    @Test
    public void recreatedWhileAway_loadsAgain() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();
        leave(controller);
        runAllTasks();

        controller.recreate();
        comeBack(controller);

        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
    }

    @Test
    public void closedWhileLookingForTheLocation_loadsAgain() {
        chooseHomeScreen(DROIDTRANS);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        runNextTask();
        leave(controller);
        Bundle state = new Bundle();
        controller.saveInstanceState(state).destroy();
        assertEquals(homeScreens(), finishStart(controller));

        ActivityController<HomeScreenSelect> newController =
                Robolectric.buildActivity(HomeScreenSelect.class).setup(state);

        assertEquals(homeScreens(DroidTrans.class), finishStart(newController));
    }

    @Test
    public void recreatedWhileLookingForTheLocation_opensOneHomeScreen() {
        chooseHomeScreen(DROIDTRANS);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        runNextTask();

        controller.recreate();

        assertEquals(homeScreens(DroidTrans.class), finishStart(controller));
    }

    @Test
    public void recreatedUnderTheHomeScreen_doesNotLoad() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));

        controller.recreate();

        assertTrue(tasks.isEmpty());
        assertEquals(homeScreens(), openedHomeScreens(controller.get()));
    }

    /**
     * Only the screens that need the location ask for it
     */
    @Test
    public void start_doesNotAskForTheLocation() {
        shadowOf((Application) application).denyPermissions(AppPermissions.MAP.getPermissions());

        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            ActivityController<HomeScreenSelect> controller = startScreen();

            assertEquals(1, finishStart(controller).size());
            assertNull(shadowOf((Activity) controller.get()).getLastRequestedPermission());
        }
    }

    @Test
    public void loadedWhileTheUserIsAway_opensOneHomeScreenOnReturn() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            ActivityController<HomeScreenSelect> controller = startScreen();
            leave(controller);
            assertEquals(homeScreens(), finishStart(controller));

            comeBack(controller);

            assertEquals(1, finishStart(controller).size());
        }
    }

    @Test
    public void finishedWhileLoading_opensNothing() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();

        controller.get().finish();

        assertEquals(homeScreens(), finishStart(controller));
    }

    @Test
    public void comingBackWhileLoading_opensOneHomeScreen() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            ActivityController<HomeScreenSelect> controller = startScreen();

            leave(controller);
            comeBack(controller);
            runNextTask();
            leave(controller);
            comeBack(controller);

            assertEquals(1, finishStart(controller).size());
        }
    }

    @Test
    public void comingBackAfterTheLoading_opensOneHomeScreen() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            ActivityController<HomeScreenSelect> controller = startScreen();

            leave(controller);
            runAllTasks();
            comeBack(controller);

            assertEquals(1, finishStart(controller).size());
        }
    }

    @Test
    public void homeScreenClosedWithoutAResult_opensAgain() {
        chooseHomeScreen(DROIDTRANS);
        ActivityController<HomeScreenSelect> controller = startScreen();
        assertEquals(homeScreens(DroidTrans.class), finishStart(controller));

        returnFromHomeScreen(controller, Activity.RESULT_CANCELED);

        assertEquals(homeScreens(DroidTrans.class), finishStart(controller));
    }

    /**
     * The start screen shows only a message, so it has to try again when the user comes back
     */
    @Test
    public void mapWithoutGooglePlayServices_showsTheMessageOnEveryReturn() {
        application.setServicesAvailable(false);
        assertMapIsReplacedWithAMessage(GooglePlayServicesErrorDialog.class);

        application.setServicesAvailable(true);
        assertMapOpensOnReturn();
    }

    @Test
    @Config(qualifiers = "bg-sw800dp-w800dp-h1280dp", shadows = HuaweiDevice.class)
    public void mapWithoutLocationOnAHuaweiTablet_showsTheMessageOnEveryReturn() {
        assertMapIsReplacedWithAMessage(LocationSourceDialog.class);

        shadowOf(application.getSystemService(LocationManager.class))
                .setProviderEnabled(LocationManager.GPS_PROVIDER, true);
        assertMapOpensOnReturn();
    }

    /**
     * Check that there is one message, and the loading is behind it and stays after it
     */
    private void assertMapIsReplacedWithAMessage(Class<? extends DialogFragment> message) {
        chooseHomeScreen(MAP);
        messageController = startScreen();
        assertOnlyMessage(message);

        // The user comes back while the message is still open
        leave(messageController);
        comeBack(messageController);
        assertOnlyMessage(message);

        // The screen is recreated, for example after a rotation
        messageController.recreate();
        assertOnlyMessage(message);

        for (int i = 0; i < 2; i++) {
            closeMessages(message);
            waitFor(HomeScreenSelect.LOADING_VIEW_DELAY);
            assertTrue(isLoadingVisible(messageController));

            leave(messageController);
            comeBack(messageController);
            assertOnlyMessage(message);
        }

        // Without a message, for example after a rotation while the system settings are open
        closeMessages(message);
        messageController.recreate();
        assertOnlyMessage(message);
        closeMessages(message);
    }

    private void assertOnlyMessage(Class<? extends DialogFragment> message) {
        assertEquals(homeScreens(), finishStart(messageController));
        assertEquals(1, findMessages(message).size());
        assertTrue(isLoadingVisible(messageController));
        assertFalse(isQuestionVisible(messageController));
    }

    private void assertMapOpensOnReturn() {
        leave(messageController);
        comeBack(messageController);
        assertEquals(homeScreens(ClosestStationsMap.class), finishStart(messageController));
    }

    @Test
    public void changedHomeScreen_opensOnce() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));

        chooseHomeScreen(MAP);
        returnFromHomeScreen(controller, HomeScreenSelect.RESULT_CODE_ACTIVITY_NEW);
        assertEquals(homeScreens(ClosestStationsMap.class), finishStart(controller));

        returnFromHomeScreen(controller, HomeScreenSelect.RESULT_CODE_ACTIVITY_RESTART);
        assertEquals(homeScreens(ClosestStationsMap.class), finishStart(controller));

        returnFromHomeScreen(controller, HomeScreenSelect.RESULT_CODE_ACTIVITY_FINISH);
        assertTrue(controller.get().isFinishing());
        assertEquals(homeScreens(), finishStart(controller));
    }

    @Test
    public void startDataCanNotBeLoaded_showsTheErrorAndStops() {
        chooseHomeScreen(STANDARD);
        application.setHasToRestart(true);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        breakDatabase();

        runAllTasks();

        assertTrue(tasks.isEmpty());
        assertTrue(isErrorVisible(controller));
        assertEquals(homeScreens(), openedHomeScreens(controller.get()));
        waitFor(HomeScreenSelect.LOADING_VIEW_DELAY);
        assertFalse(isLoadingVisible(controller));

        // The button "Restart" of the message starts from the beginning
        assertTrue(application.getDatabasePath(Sofbus24SQLite.DB_NAME).delete());
        controller.get().onRecreateDatabaseClicked();
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
    }

    /**
     * The loading view is not created before the error of a quick start, and is hidden behind the error of
     * a slow one
     */
    @Test
    public void restartAfterTheError_showsTheLoading() {
        for (int waiting : new int[]{0, HomeScreenSelect.LOADING_VIEW_DELAY}) {
            chooseHomeScreen(STANDARD);
            application.setHasToRestart(true);
            ActivityController<HomeScreenSelect> controller = startScreen();
            runNextTask();
            breakDatabase();
            waitFor(waiting);
            runAllTasks();
            assertTrue(isErrorVisible(controller));
            assertFalse(isLoadingVisible(controller));

            assertTrue(application.getDatabasePath(Sofbus24SQLite.DB_NAME).delete());
            controller.get().onRecreateDatabaseClicked();

            assertTrue(isLoadingVisible(controller));
            assertFalse(isQuestionVisible(controller));
            assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
        }
    }

    @Test
    public void startDataCanNotBeLoadedWhileAway_showsTheError() {
        chooseHomeScreen(STANDARD);
        application.setHasToRestart(true);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        breakDatabase();
        leave(controller);

        runAllTasks();

        assertTrue(tasks.isEmpty());
        assertNull(shadowOf((Activity) controller.get()).getNextStartedActivityForResult());
        controller.restart();
        assertTrue(isErrorVisible(controller));
    }

    @Test
    public void vehiclesCanNotBeLoaded_showsTheError() {
        chooseHomeScreen(DROIDTRANS);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        breakOnlyDroidTrans(controller.get());

        runAllTasks();

        assertTrue(tasks.isEmpty());
        assertTrue(isErrorVisible(controller));
        assertEquals(homeScreens(), openedHomeScreens(controller.get()));
    }

    /**
     * The other home screens open without the information for DroidTrans
     */
    @Test
    public void vehiclesCanNotBeLoaded_opensTheOtherHomeScreens() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        breakOnlyDroidTrans(controller.get());

        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
        assertFalse(isErrorVisible(controller));
    }

    @Test
    public void cancelledDatabaseTask_isTriedThreeTimes() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();
        HomeScreenSelect activity = controller.get();
        tasks.clear();

        activity.new CreateDatabases(activity, 2).cancel(true);
        runDelayed();
        assertEquals(1, tasks.size());
        tasks.clear();

        activity.new CreateDatabases(activity, 3).cancel(true);
        runDelayed();
        assertTrue(tasks.isEmpty());
        assertTrue(isErrorVisible(controller));
    }

    private void chooseHomeScreen(int homeScreen) {
        NavDrawerHomeScreenPreferences.setUserChoice(TestSupport.createActivity(), homeScreen);
    }

    private ActivityController<HomeScreenSelect> startScreen() {
        return Robolectric.buildActivity(HomeScreenSelect.class).setup();
    }

    /**
     * Another application is in front, or the screen is locked
     */
    private void leave(ActivityController<HomeScreenSelect> controller) {
        controller.pause().stop();
    }

    private void comeBack(ActivityController<HomeScreenSelect> controller) {
        controller.restart().resume();
        runDelayed();
    }

    private void returnFromHomeScreen(ActivityController<HomeScreenSelect> controller, int result) {
        Intent homeScreen = lastHomeScreen;
        leave(controller);
        controller.restart();
        shadowOf((Activity) controller.get()).receiveResult(homeScreen, result, null);
        controller.resume();
        runDelayed();
    }

    private void answerQuestion(ActivityController<HomeScreenSelect> controller, int homeScreenId) {
        ((RadioGroup) controller.get().findViewById(R.id.sofbus24_home_screen_select)).check(homeScreenId);
        controller.get().findViewById(R.id.sofbus24_home_screen_select_btn).performClick();
    }

    private boolean isQuestionVisible(ActivityController<HomeScreenSelect> controller) {
        View question = controller.get().findViewById(R.id.sofbus24_home_screen);
        return question != null && question.getVisibility() == View.VISIBLE;
    }

    private boolean isLoadingVisible(ActivityController<HomeScreenSelect> controller) {
        View loading = controller.get().findViewById(R.id.sofbus24_loading);
        return loading != null && loading.isShown();
    }

    private int startBackground() {
        HomeScreenSelect activity = startScreen().get();
        assertEquals(0, ((ViewGroup) activity.findViewById(android.R.id.content)).getChildCount());
        return ((ColorDrawable) activity.getWindow().getDecorView().getBackground()).getColor();
    }

    private boolean isErrorVisible(ActivityController<HomeScreenSelect> controller) {
        controller.get().getSupportFragmentManager().executePendingTransactions();
        Fragment dialog = controller.get().getSupportFragmentManager().findFragmentByTag("dialog");
        return dialog instanceof Sofbus24DatabaseErrorDialog;
    }

    private void closeMessages(Class<? extends DialogFragment> message) {
        for (DialogFragment dialog : findMessages(message)) {
            dialog.dismiss();
        }
        assertEquals(0, findMessages(message).size());
    }

    private List<DialogFragment> findMessages(Class<? extends DialogFragment> message) {
        messageController.get().getSupportFragmentManager().executePendingTransactions();
        List<DialogFragment> messages = new ArrayList<>();
        for (Fragment fragment : messageController.get().getSupportFragmentManager().getFragments()) {
            if (message.isInstance(fragment)) {
                messages.add((DialogFragment) fragment);
            }
        }
        return messages;
    }

    /**
     * The database can be opened, but it has no stops
     */
    private void openEmptyDatabase() {
        SQLiteDatabase.openOrCreateDatabase(application.getDatabasePath(Sofbus24SQLite.DB_NAME), null).close();
    }

    /**
     * A folder in the place of the database can not be opened
     */
    private void breakDatabase() {
        assertTrue(application.deleteDatabase(Sofbus24SQLite.DB_NAME));
        assertTrue(application.getDatabasePath(Sofbus24SQLite.DB_NAME).mkdir());
    }

    /**
     * The vehicles for the schedule are loaded before the database is broken
     */
    private void breakOnlyDroidTrans(Activity activity) {
        ScheduleLoadVehicles.resetInstance(activity);
        breakDatabase();
        DroidTransLoadInfo.clearInstance();
    }

    /**
     * Run all background tasks and return the home screens that were opened
     */
    private List<String> finishStart(ActivityController<HomeScreenSelect> controller) {
        runAllTasks();
        return openedHomeScreens(controller.get());
    }

    private List<String> openedHomeScreens(HomeScreenSelect activity) {
        List<String> opened = new ArrayList<>();
        ShadowActivity.IntentForResult started;
        while ((started = shadowOf((Activity) activity).getNextStartedActivityForResult()) != null) {
            // The question for the permissions is another application, so it has no class here
            if (started.intent.getComponent() != null) {
                lastHomeScreen = started.intent;
                opened.add(started.intent.getComponent().getClassName());
            }
        }
        return opened;
    }

    private static List<String> homeScreens(Class<?>... classes) {
        List<String> names = new ArrayList<>();
        for (Class<?> name : classes) {
            names.add(name.getName());
        }
        return names;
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
        runDelayed();
    }

    private static void waitFor(long milliseconds) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
    }

    private static void runDelayed() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * A device without the services of Google
     */
    @Implements(HmsUtils.class)
    public static class HuaweiDevice {

        @Implementation
        protected static boolean isHms() {
            return true;
        }
    }
}
