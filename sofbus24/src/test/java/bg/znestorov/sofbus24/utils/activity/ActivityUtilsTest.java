package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;

import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.main.ClosestStationsMap;
import bg.znestorov.sofbus24.main.DroidTrans;
import bg.znestorov.sofbus24.main.HomeScreenSelect;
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
}
