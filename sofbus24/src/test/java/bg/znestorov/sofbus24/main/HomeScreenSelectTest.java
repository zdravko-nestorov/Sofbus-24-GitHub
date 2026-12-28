package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentName;
import android.location.LocationManager;
import android.os.Looper;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.permissions.AppPermissions;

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

    @Before
    public void setUp() {
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setServicesAvailable(true);
        shadowOf((Application) application).grantPermissions(AppPermissions.HOME_SCREEN.getPermissions());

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

    private boolean isQuestionVisible(ActivityController<HomeScreenSelect> controller) {
        return controller.get().findViewById(R.id.sofbus24_home_screen).getVisibility() == View.VISIBLE;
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
}
