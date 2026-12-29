package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlarmManager;
import android.content.Intent;
import android.location.LocationManager;
import android.os.Build;
import android.os.Looper;
import android.os.Process;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowProcess;
import org.robolectric.shadows.ShadowToast;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.main.ClosestStationsMap;
import bg.znestorov.sofbus24.main.DroidTrans;
import bg.znestorov.sofbus24.main.EditTabsDialog;
import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.PreferencesDialog;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the common actions of the screens
 */
@RunWith(RobolectricTestRunner.class)
public class ActivityUtilsTest {

    private GlobalEntity application;

    @Before
    public void setUp() {
        application = (GlobalEntity) RuntimeEnvironment.getApplication();

        // The map asks for the location when it is not allowed
        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());

        // The background tasks are not needed here
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w600dp-h960dp")
    public void tapOutsideThePopup_doesNotCloseIt() {
        assertFalse(isClosedWithATapOutside(PreferencesDialog.class));
        assertFalse(isClosedWithATapOutside(EditTabsDialog.class));
    }

    @Test
    public void clearMap_opensANewHomeScreen() {
        HomeScreenSelect start = Robolectric.buildActivity(HomeScreenSelect.class).setup().get();
        ActivityController<ClosestStationsMap> controller = openMap();
        ClosestStationsMap map = controller.get();

        clearMap(map);

        assertTrue(map.isFinishing());
        assertEquals(ClosestStationsMap.class.getName(),
                shadowOf((Activity) start).getNextStartedActivityForResult().intent.getComponent().getClassName());
    }

    @Test
    public void clearMap_afterTheSystemStoppedTheApplication() {
        application.setHssContext(null);

        assertMapIsCreatedAgain();
    }

    @Test
    public void clearMap_afterTheSystemClosedTheStartScreen() {
        ActivityController<HomeScreenSelect> start = Robolectric.buildActivity(HomeScreenSelect.class).setup();
        start.pause().stop().destroy();

        assertMapIsCreatedAgain();
        assertNull(shadowOf((Activity) start.get()).getNextStartedActivityForResult());
    }

    /**
     * These screens ask for the location, so they are opened at once and not after a search for it
     */
    @Test
    public void screensWithLocation_areOpenedBeforeTheQuestion() {
        shadowOf(application).denyPermissions(AppPermissions.MAP.getPermissions());
        application.setServicesAvailable(true);
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();

        ActivityUtils.startClosestStationsMap(activity, activity.getSupportFragmentManager(), false);
        Intent map = shadowOf(activity).getNextStartedActivity();
        assertNotNull(map);
        assertEquals(ClosestStationsMap.class.getName(), map.getComponent().getClassName());

        ActivityUtils.startDroidTrans(activity, activity.getSupportFragmentManager(), false);
        Intent droidTrans = shadowOf(activity).getNextStartedActivity();
        assertNotNull(droidTrans);
        assertEquals(DroidTrans.class.getName(), droidTrans.getComponent().getClassName());
        assertNotNull(droidTrans.getParcelableExtra(Constants.BUNDLE_DROID_TRANS));
    }

    /**
     * The map finds the location by itself, so the user does not wait for it twice
     */
    @Test
    public void map_isOpenedBeforeTheLocationIsFound() {
        FragmentActivity activity = startMap(true);

        Intent map = shadowOf(activity).getNextStartedActivity();
        assertNotNull(map);
        assertEquals(ClosestStationsMap.class.getName(), map.getComponent().getClassName());
    }

    @Test
    public void map_isNotOpenedWhenTheLocationIsOff() {
        FragmentActivity activity = startMap(false);

        assertNull(shadowOf(activity).getNextStartedActivity());
        assertNotNull(activity.getSupportFragmentManager().findFragmentByTag("dialogFragment"));
    }

    /**
     * The system does not open a screen from an alarm when the application is closed
     */
    @Test
    public void restart_opensTheStartScreenAndStopsTheOldProcess() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();

        ActivityUtils.restartApplication(activity);

        Intent start = shadowOf(activity).getNextStartedActivity();
        assertNotNull("The start screen is not opened", start);
        assertEquals(HomeScreenSelect.class.getName(), start.getComponent().getClassName());
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK, start.getFlags());
        assertTrue(shadowOf(application.getSystemService(AlarmManager.class)).getScheduledAlarms().isEmpty());

        // The old process keeps the old settings and can write them over the restored ones
        assertTrue(ShadowProcess.wasKilled(Process.myPid()));
    }

    private FragmentActivity startMap(boolean isLocationOn) {
        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());
        LocationManager locationManager = application.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, isLocationOn);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, isLocationOn);
        application.setServicesAvailable(true);
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();

        ActivityUtils.startClosestStationsMap(activity, activity.getSupportFragmentManager(), false);
        shadowOf(Looper.getMainLooper()).idle();
        return activity;
    }

    private static boolean isClosedWithATapOutside(Class<? extends Activity> popup) {
        Activity activity = Robolectric.buildActivity(popup).setup().get();
        activity.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, -100, -100, 0));
        activity.onTouchEvent(MotionEvent.obtain(0, 50, MotionEvent.ACTION_UP, -100, -100, 0));
        return activity.isFinishing();
    }

    private void assertMapIsCreatedAgain() {
        ActivityController<ClosestStationsMap> controller = openMap();
        ClosestStationsMap map = controller.get();

        clearMap(map);

        assertFalse(map.isFinishing());
        assertTrue(map.isDestroyed());
        assertNotSame(map, controller.get());
        assertFalse(controller.get().isFinishing());
        assertFalse(controller.get().isDestroyed());
    }

    private ActivityController<ClosestStationsMap> openMap() {
        Intent intent = new Intent(application, ClosestStationsMap.class)
                .putExtra(ClosestStationsMap.BUNDLE_IS_CS_MAP_HOME_SCREEN, true);
        return Robolectric.buildActivity(ClosestStationsMap.class, intent).setup();
    }

    private void clearMap(ClosestStationsMap map) {
        shadowOf((Activity) map).clickMenuItem(R.id.action_gm_map_clear);
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * A phone can have no store and no browser
     */
    @Test
    public void openStorePage_opensTheFirstThatIsThere() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ActivityUtils.openStorePage(activity, "a.b");
        assertEquals("market://details?id=a.b", shadowOf(activity).getNextStartedActivity().getDataString());

        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        ActivityUtils.openStorePage(activity, "a.b");
        assertNull(shadowOf(activity).getNextStartedActivity());
        assertEquals(activity.getString(R.string.app_store_error), ShadowToast.getTextOfLatestToast());
    }

    /**
     * Android 12 cuts a message after its second line
     */
    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", sdk = {30, 34})
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void longMessage_hasItsOwnView() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        String longText = activity.getString(R.string.app_internet_error);
        ActivityUtils.showToast(activity, longText, Toast.LENGTH_LONG);
        assertEquals(longText, ShadowToast.getTextOfLatestToast());

        View view = ShadowToast.getLatestToast().getView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            TestSupport.layoutRow(view);
            TextView textView = view.findViewById(R.id.long_toast_text);
            assertEquals(longText, textView.getText().toString());
            assertTrue(textView.getHeight() > textView.getLayout().getHeight());
        } else {
            assertTrue(view == null || view.findViewById(R.id.long_toast_text) == null);
        }

        ActivityUtils.showToast(activity, "Hybrid беше активиран.", Toast.LENGTH_SHORT);
        view = ShadowToast.getLatestToast().getView();
        assertTrue(view == null || view.findViewById(R.id.long_toast_text) == null);
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void largestFont_aShorterMessageHasItsOwnView() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ActivityUtils.showToast(activity, activity.getString(R.string.app_store_error), Toast.LENGTH_SHORT);
        assertNotNull(ShadowToast.getLatestToast().getView().findViewById(R.id.long_toast_text));
    }
}
