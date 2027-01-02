package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Application;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.util.TypedValue;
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
import org.robolectric.fakes.RoboSplashScreen;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowAppTask;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.util.ReflectionHelpers;

import java.nio.file.Files;
import java.nio.file.Path;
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
    // Every screen has this number of its task in the tests
    private static final int TASK = 0;
    private static final int OTHER_TASK = 7;
    // More tasks than any start needs
    private static final int MAX_TASKS = 30;

    // The background tasks wait here, until the test runs them
    private final Deque<Runnable> tasks = new ArrayDeque<>();
    private GlobalEntity application;
    private Intent lastHomeScreen;
    private int lastRequestCode;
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
     * The old versions left a file with copies of the timetables. All other data of the user stays
     */
    @Test
    public void start_deletesOnlyTheSavedTimetables() throws Exception {
        chooseHomeScreen(STANDARD);
        finishStart(startScreen());
        Path folder = application.getDatabasePath(Sofbus24SQLite.DB_NAME).getParentFile().toPath();
        Files.write(folder.resolve("favourites.db"), new byte[]{1});
        Files.write(folder.resolve("my_schedule.db"), new byte[]{2});
        Files.write(folder.resolve("schedule.db"), new byte[]{3});
        Files.write(folder.resolve("schedule.db-journal"), new byte[]{4});
        byte[] stops = Files.readAllBytes(folder.resolve(Sofbus24SQLite.DB_NAME));

        finishStart(startScreen());

        assertFalse(Files.exists(folder.resolve("schedule.db")));
        assertFalse(Files.exists(folder.resolve("schedule.db-journal")));
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(folder.resolve("favourites.db")));
        assertArrayEquals(new byte[]{2}, Files.readAllBytes(folder.resolve("my_schedule.db")));
        assertArrayEquals(stops, Files.readAllBytes(folder.resolve(Sofbus24SQLite.DB_NAME)));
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
     * The user sees the picture with the loading in the first moment, and not an empty screen
     */
    @Test
    public void start_showsTheLoadingAtOnce() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            ActivityController<HomeScreenSelect> controller = Robolectric.buildActivity(HomeScreenSelect.class).create();
            View loading = controller.get().findViewById(R.id.sofbus24_loading);
            assertNotNull(loading);
            assertEquals(View.VISIBLE, loading.getVisibility());

            // It stays until the home screen is opened, also when the vehicles wait for the location
            controller.start().resume().visible();
            for (int i = 0; i < MAX_TASKS && !tasks.isEmpty(); i++) {
                assertTrue(isLoadingVisible(controller));
                assertFalse(isQuestionVisible(controller));
                runNextTask();
            }
            assertEquals(1, openedHomeScreens(controller.get()).size());
            assertTrue(isLoadingVisible(controller));
        }
    }

    @Test
    public void recreatedWhileLoading_showsTheLoadingAtOnce() {
        chooseHomeScreen(STANDARD);
        ActivityController<HomeScreenSelect> controller = startScreen();

        controller.recreate();

        assertTrue(isLoadingVisible(controller));
        assertFalse(isQuestionVisible(controller));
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

    /**
     * Another screen of the application is already over the start screen, which is not stopped yet. A home
     * screen would cover it
     */
    @Test
    public void loadedUnderAnotherScreen_opensOneHomeScreenOnReturn() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            ActivityController<HomeScreenSelect> controller = startScreen();
            controller.pause();
            assertEquals(homeScreens(), finishStart(controller));

            controller.resume();
            runDelayed();
            assertEquals(1, finishStart(controller).size());

            leave(controller);
            comeBack(controller);
            assertTrue(openedHomeScreens(controller.get()).size() <= 1);
        }
    }

    /**
     * Android has already opened the arrivals from the widget, but this screen gets the message about it later. When the
     * loading ends meanwhile, this screen still seems to be in front, and a home screen would cover the arrivals
     */
    @Test
    public void loadedBeforeThePause_opensOneHomeScreenOnReturn() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            setScreensInTask(1);
            ActivityController<HomeScreenSelect> controller = startScreen();
            setScreensInTask(2);
            assertEquals(homeScreens(), finishStart(controller));

            // Android brings the start screen to the front only for a moment, the arrivals are still over it
            leave(controller);
            comeBack(controller);
            assertEquals(homeScreens(), finishStart(controller));

            // The user closes the arrivals
            leave(controller);
            setScreensInTask(1);
            comeBack(controller);
            assertEquals(1, finishStart(controller).size());
        }
    }

    /**
     * The tap on the widget brings the start screen to the front for a moment. It is alone then, so it opens the home screen,
     * and Android creates the arrivals just before it. The arrivals stay on top, and "back" opens the home screen
     */
    @Test
    public void arrivalsOpenedJustBeforeTheHomeScreen_stayOnTop() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            setScreensInTask(1);
            ActivityController<HomeScreenSelect> controller = startScreen();
            assertEquals(1, finishStart(controller).size());

            setScreensInTask(3);
            shadowOf((Application) application).clearNextStartedActivities();
            ActivityController<? extends Activity> covering = createHomeScreen();
            assertTrue(covering.get().isFinishing());
            // Nothing is drawn and nothing is loaded
            assertEquals(0, ((ViewGroup) covering.get().findViewById(android.R.id.content)).getChildCount());
            assertNull(shadowOf(covering.get()).getNextStartedActivity());
            covering.destroy();
            assertEquals(homeScreens(), finishStart(controller));

            // The user closes the arrivals, and nothing is loaded again
            setScreensInTask(1);
            returnFromHomeScreen(controller, Activity.RESULT_CANCELED);
            // Only the lines look for the location once more
            assertEquals(homeScreen == DROIDTRANS ? 1 : 0, tasks.size());
            assertEquals(1, finishStart(controller).size());
            setScreensInTask(2);
            assertFalse(createHomeScreen().get().isFinishing());

            leave(controller);
            comeBack(controller);
            assertEquals(homeScreens(), finishStart(controller));
        }
    }

    /**
     * Only a home screen that is just opened looks for other screens. Later the user has them open over it, and Android can
     * create it again under them
     */
    @Test
    public void homeScreenUnderOtherScreens_staysOpen() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            setScreensInTask(1);
            assertEquals(1, finishStart(startScreen()).size());
            setScreensInTask(2);
            assertFalse(createHomeScreen().get().isFinishing());

            setScreensInTask(3);
            assertFalse(createHomeScreen().get().isFinishing());
        }
    }

    /**
     * The home screen waits under the arrivals, so it is not created yet. From there the user opens the map or the lines, and
     * they are not a home screen
     */
    @Test
    public void mapAndLinesFromTheArrivals_stayOpen() {
        for (int homeScreen : new int[]{MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            setScreensInTask(1);
            assertEquals(1, finishStart(startScreen()).size());
            Intent waiting = lastHomeScreen;

            setScreensInTask(4);
            lastHomeScreen = new Intent().setComponent(waiting.getComponent());
            assertFalse(createHomeScreen().get().isFinishing());

            // The user closes them and the arrivals, and the home screen is created
            setScreensInTask(2);
            lastHomeScreen = waiting;
            assertFalse(createHomeScreen().get().isFinishing());
        }
    }

    /**
     * The home screen has closed itself over the arrivals, and the user turns the phone there
     */
    @Test
    public void turnedUnderTheArrivals_opensOneHomeScreenOnReturn() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            setScreensInTask(1);
            ActivityController<HomeScreenSelect> controller = startScreen();
            assertEquals(1, finishStart(controller).size());
            setScreensInTask(3);
            assertTrue(createHomeScreen().get().isFinishing());

            // Android makes the start screen again on "back", and then it gives the result of the closed home screen
            leave(controller);
            Bundle state = new Bundle();
            controller.saveInstanceState(state).destroy();
            setScreensInTask(1);
            ActivityController<HomeScreenSelect> again = Robolectric.buildActivity(HomeScreenSelect.class)
                    .create(state).start().restoreInstanceState(state);
            ReflectionHelpers.callInstanceMethod(Activity.class, again.get(), "onActivityResult",
                    ReflectionHelpers.ClassParameter.from(int.class, lastRequestCode),
                    ReflectionHelpers.ClassParameter.from(int.class, Activity.RESULT_CANCELED),
                    ReflectionHelpers.ClassParameter.from(Intent.class, null));
            again.resume();
            runDelayed();

            assertEquals(1, finishStart(again).size());
            leave(again);
            comeBack(again);
            assertEquals(homeScreens(), finishStart(again));
        }
    }

    /**
     * Android says nothing about the task, or the start screen is missing after Android has stopped the application
     */
    @Test
    public void homeScreenWithoutAnAnswerForTheTask_staysOpen() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            setScreensInTask(0);
            assertEquals(1, finishStart(startScreen()).size());
            assertFalse(createHomeScreen().get().isFinishing());

            setScreensInTask(3);
            application.setHssContext(null);
            assertFalse(createHomeScreen().get().isFinishing());
        }
    }

    /**
     * The lines wait for the location, and the user can open the arrivals from the widget meanwhile
     */
    @Test
    public void leftWhileLookingForTheLocation_opensOneHomeScreenOnReturn() {
        chooseHomeScreen(DROIDTRANS);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        runNextTask();
        leave(controller);
        assertEquals(homeScreens(), finishStart(controller));

        comeBack(controller);
        assertEquals(homeScreens(DroidTrans.class), finishStart(controller));

        leave(controller);
        comeBack(controller);
        assertTrue(openedHomeScreens(controller.get()).isEmpty());
    }

    /**
     * Another launcher, or "Open" after an installation, starts this screen once more over the open application
     */
    @Test
    public void secondStartScreen_closesItselfAndLoadsNothing() {
        for (int homeScreen : new int[]{STANDARD, MAP, DROIDTRANS}) {
            chooseHomeScreen(homeScreen);
            setScreensInTask(1);
            ActivityController<HomeScreenSelect> first = startScreen();
            assertEquals(1, finishStart(first).size());

            setScreensInTask(3);
            for (Bundle state : new Bundle[]{null, new Bundle()}) {
                ActivityController<HomeScreenSelect> second = Robolectric.buildActivity(HomeScreenSelect.class);
                shadowOf((Activity) second.get()).setIsTaskRoot(false);
                second.create(state);

                assertTrue(second.get().isFinishing());
                assertEquals(homeScreens(), finishStart(second));
                // The open home screen still gives its result to the first one
                assertEquals(first.get(), application.getHssContext());
                second.destroy();
            }

            // The first one works as before
            setScreensInTask(1);
            returnFromHomeScreen(first, HomeScreenSelect.RESULT_CODE_ACTIVITY_RESTART);
            assertEquals(1, finishStart(first).size());
        }
    }

    /**
     * A screen of another application opens this one in its own task. Then there is no home screen under it
     */
    @Test
    public void startScreenOverAnotherApplication_opensTheHomeScreen() {
        chooseHomeScreen(STANDARD);
        setScreensInTask(0);
        ActivityController<HomeScreenSelect> controller = Robolectric.buildActivity(HomeScreenSelect.class);
        shadowOf((Activity) controller.get()).setIsTaskRoot(false);
        controller.setup();

        assertFalse(controller.get().isFinishing());
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
    }

    /**
     * Android can close the task between the two questions for it
     */
    @Test
    @Config(shadows = ClosedTask.class)
    public void noAnswerForTheTask_opensTheHomeScreen() {
        chooseHomeScreen(STANDARD);
        shadowOf(application.getSystemService(ActivityManager.class))
                .setAppTasks(Collections.singletonList(ShadowAppTask.newInstance()));

        for (boolean isRoot : new boolean[]{true, false}) {
            ActivityController<HomeScreenSelect> controller = Robolectric.buildActivity(HomeScreenSelect.class);
            shadowOf((Activity) controller.get()).setIsTaskRoot(isRoot);
            controller.setup();

            assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
        }
    }

    /**
     * Another task of the application is closed in this moment. Android still has the answer for the task of this screen
     */
    @Test
    @Config(shadows = ClosedTask.class)
    public void noAnswerForAnotherTask_opensNothingOverTheArrivals() {
        chooseHomeScreen(STANDARD);
        setScreensInTask(2);
        ActivityManager manager = application.getSystemService(ActivityManager.class);
        List<ActivityManager.AppTask> appTasks = new ArrayList<>(manager.getAppTasks());
        appTasks.add(0, ShadowAppTask.newInstance());
        shadowOf(manager).setAppTasks(appTasks);

        assertEquals(homeScreens(), finishStart(startScreen()));
    }

    @Test
    public void recreatedWhileLoading_isNotASecondStartScreen() {
        chooseHomeScreen(STANDARD);
        setScreensInTask(1);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();

        controller.recreate();

        assertFalse(controller.get().isFinishing());
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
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

    /**
     * There is nothing behind the message, so the standard home screen is opened for this start only
     */
    @Test
    public void mapWithoutGooglePlayServices_laterAndBackOpenTheStandardHomeScreen() {
        for (boolean isLater : new boolean[]{true, false}) {
            for (boolean isRotated : new boolean[]{false, true}) {
                application.setServicesAvailable(false);
                chooseHomeScreen(MAP);
                messageController = startScreen();
                assertOnlyMessage(GooglePlayServicesErrorDialog.class);
                if (isRotated) {
                    messageController.recreate();
                    assertOnlyMessage(GooglePlayServicesErrorDialog.class);
                }

                Dialog message = findMessages(GooglePlayServicesErrorDialog.class).get(0).getDialog();
                if (isLater) {
                    ((AlertDialog) message).getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
                } else {
                    message.cancel();
                }
                runDelayed();
                assertEquals(homeScreens(Sofbus24.class), finishStart(messageController));
                assertEquals(0, findMessages(GooglePlayServicesErrorDialog.class).size());
                assertEquals(MAP, (int) NavDrawerHomeScreenPreferences.getUserHomeScreenChoice(messageController.get()));

                // The user closes the home screen, and it is the end. The map is not opened also when
                // Google Play Services are already there
                application.setServicesAvailable(true);
                returnFromHomeScreen(messageController, HomeScreenSelect.RESULT_CODE_ACTIVITY_FINISH);
                assertTrue(messageController.get().isFinishing());
                assertEquals(homeScreens(), finishStart(messageController));
            }
        }

        // The next start with Google Play Services opens the map
        assertEquals(homeScreens(ClosestStationsMap.class), finishStart(startScreen()));
    }

    @Test
    public void mapWithoutGooglePlayServices_installOpensTheStoreAndThenTheMap() {
        application.setServicesAvailable(false);
        chooseHomeScreen(MAP);
        messageController = startScreen();
        assertOnlyMessage(GooglePlayServicesErrorDialog.class);

        ((AlertDialog) findMessages(GooglePlayServicesErrorDialog.class).get(0).getDialog())
                .getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        runDelayed();
        assertEquals("market://details?id=com.google.android.gms",
                shadowOf((Activity) messageController.get()).getNextStartedActivity().getDataString());
        assertEquals(homeScreens(), finishStart(messageController));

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
    public void changedAmoledTheme_showsTheStartScreenAgain() {
        for (String theme : new String[]{Constants.PREFERENCE_AMOLED_VALUE_APP_THEME,
                Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME}) {
            chooseHomeScreen(STANDARD);
            ActivityController<HomeScreenSelect> controller = startScreen();
            assertEquals(homeScreens(Sofbus24.class), finishStart(controller));

            PreferenceManager.getDefaultSharedPreferences(application).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_THEME, theme).commit();
            returnFromHomeScreen(controller, HomeScreenSelect.RESULT_CODE_ACTIVITY_RESTART);
            assertTrue(controller.get().isFinishing());
            assertEquals(homeScreens(HomeScreenSelect.class), finishStart(controller));
        }
    }

    @Test
    public void startWindow_isBlackOnlyInTheAmoledTheme() {
        for (String theme : new String[]{Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME, "sofbusThemeDark",
                Constants.PREFERENCE_AMOLED_VALUE_APP_THEME, Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME}) {
            PreferenceManager.getDefaultSharedPreferences(application).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_THEME, theme).commit();
            ActivityController<HomeScreenSelect> controller = Robolectric.buildActivity(HomeScreenSelect.class).create();
            RoboSplashScreen startWindow = (RoboSplashScreen) controller.get().getSplashScreen();
            assertEquals("Android 12 ignores the theme in onCreate", Resources.ID_NULL, startWindow.getSplashScreenTheme());
            // The theme that Android has kept from the last start
            startWindow.setSplashScreenTheme(R.style.AppThemeLight);
            controller.start().postCreate(null);

            if (theme.equals(Constants.PREFERENCE_AMOLED_VALUE_APP_THEME)) {
                // Android keeps the name, so a new one would bring the white window back after an update
                assertEquals("AppThemeLauncherAmoled",
                        application.getResources().getResourceEntryName(startWindow.getSplashScreenTheme()));
                Resources.Theme style = application.getResources().newTheme();
                style.applyStyle(startWindow.getSplashScreenTheme(), true);
                TypedValue background = new TypedValue();
                assertTrue(style.resolveAttribute(android.R.attr.windowBackground, background, true));
                assertEquals(Color.BLACK, background.data);
            } else {
                // The theme from the manifest, as before
                assertEquals(theme, Resources.ID_NULL, startWindow.getSplashScreenTheme());
            }
        }
    }

    /**
     * This window is seen before the picture of the start screen
     */
    @Test
    @Config(sdk = 30)
    public void startWindow_isDarkBeforeAndroidTwelve() {
        assertStartWindow(0xFF2C2D24);
    }

    /**
     * Android 12+ draws its splash screen on this color, it is the background of AppCompat
     */
    @Test
    @Config(sdk = {31, 35})
    public void startWindow_isTheSameSinceAndroidTwelve() {
        assertStartWindow(0xFFFAFAFA);
    }

    private void assertStartWindow(int color) {
        for (String theme : new String[]{Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME, "sofbusThemeDark"}) {
            PreferenceManager.getDefaultSharedPreferences(application).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_THEME, theme).commit();
            View window = startScreen().get().getWindow().getDecorView();
            assertEquals(theme, color, ((ColorDrawable) window.getBackground()).getColor());

            // The picture covers all of it
            View picture = ((ViewGroup) ((ViewGroup) window.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(0);
            Rect bounds = new Rect();
            assertTrue(picture.getGlobalVisibleRect(bounds));
            assertEquals(new Rect(0, 0, window.getWidth(), window.getHeight()), bounds);
        }
    }

    @Test
    @Config(sdk = 30)
    public void androidElevenInTheAmoledTheme_starts() {
        PreferenceManager.getDefaultSharedPreferences(application).edit().putString(
                Constants.PREFERENCE_KEY_APP_THEME, Constants.PREFERENCE_AMOLED_VALUE_APP_THEME).commit();
        chooseHomeScreen(STANDARD);
        assertEquals(homeScreens(Sofbus24.class), finishStart(startScreen()));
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
        assertFalse(isLoadingVisible(controller));

        // The button "Restart" of the message starts from the beginning
        assertTrue(application.getDatabasePath(Sofbus24SQLite.DB_NAME).delete());
        controller.get().onRecreateDatabaseClicked();
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
    }

    /**
     * The loading is hidden behind the error
     */
    @Test
    public void restartAfterTheError_showsTheLoading() {
        chooseHomeScreen(STANDARD);
        application.setHasToRestart(true);
        ActivityController<HomeScreenSelect> controller = startScreen();
        runNextTask();
        breakDatabase();
        runAllTasks();
        assertTrue(isErrorVisible(controller));
        assertFalse(isLoadingVisible(controller));

        assertTrue(application.getDatabasePath(Sofbus24SQLite.DB_NAME).delete());
        controller.get().onRecreateDatabaseClicked();

        assertTrue(isLoadingVisible(controller));
        assertFalse(isQuestionVisible(controller));
        assertEquals(homeScreens(Sofbus24.class), finishStart(controller));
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

    /**
     * What Android says about the task of the application: how many open screens it has. With 0 there is no such task
     */
    private void setScreensInTask(int count) {
        List<ActivityManager.AppTask> appTasks = new ArrayList<>();
        // The task of the settings of the widget is always another one
        for (int id : count == 0 ? new int[]{OTHER_TASK} : new int[]{OTHER_TASK, TASK}) {
            ActivityManager.RecentTaskInfo info = new ActivityManager.RecentTaskInfo();
            info.id = id;
            info.numActivities = id == TASK ? count : 5;
            ActivityManager.AppTask task = ShadowAppTask.newInstance();
            ((ShadowAppTask) Shadow.extract(task)).setTaskInfo(info);
            appTasks.add(task);
        }
        shadowOf(application.getSystemService(ActivityManager.class)).setAppTasks(appTasks);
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

    /**
     * Android creates the last home screen that was opened
     */
    @SuppressWarnings("unchecked")
    private ActivityController<? extends Activity> createHomeScreen() {
        try {
            Class<? extends Activity> name = (Class<? extends Activity>) Class.forName(lastHomeScreen.getComponent().getClassName());
            return Robolectric.buildActivity(name, lastHomeScreen).create();
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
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
                lastRequestCode = started.requestCode;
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

    private static void runDelayed() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * A task without information is closed meanwhile
     */
    @Implements(ActivityManager.AppTask.class)
    public static class ClosedTask extends ShadowAppTask {

        @Implementation
        @Override
        protected ActivityManager.RecentTaskInfo getTaskInfo() {
            ActivityManager.RecentTaskInfo taskInfo = super.getTaskInfo();
            if (taskInfo == null) {
                throw new IllegalArgumentException("Unable to find task ID 1");
            }
            return taskInfo;
        }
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
