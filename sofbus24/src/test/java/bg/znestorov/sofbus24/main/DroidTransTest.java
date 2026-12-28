package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the screen for the vehicles
 */
@RunWith(RobolectricTestRunner.class)
public class DroidTransTest {

    // The background tasks wait here and are not run
    private final List<Runnable> tasks = new ArrayList<>();
    private Application application;

    @Before
    public void setUp() {
        application = RuntimeEnvironment.getApplication();
        TestSupport.createActivityWithStationsDb();

        LocationManager locationManager = application.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    @Test
    public void allowedLocation_isNotAskedFor() {
        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());

        assertNull(shadowOf((Activity) openDroidTrans()).getLastRequestedPermission());
    }

    @Test
    public void refusedLocation_isExplained() {
        DroidTrans droidTrans = openDroidTrans();

        answer(droidTrans, PackageManager.PERMISSION_DENIED);

        assertEquals(droidTrans.getString(R.string.app_nearest_station_init_error),
                ShadowToast.getTextOfLatestToast());
        assertTrue(tasks.isEmpty());
    }

    @Test
    public void allowedNow_searchesTheClosestStation() {
        DroidTrans droidTrans = openDroidTrans();
        assertTrue(tasks.isEmpty());

        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());
        answer(droidTrans, PackageManager.PERMISSION_GRANTED);

        assertFalse(tasks.isEmpty());
    }

    private DroidTrans openDroidTrans() {
        Intent intent = new Intent(application, DroidTrans.class)
                .putExtra(Constants.BUNDLE_DROID_TRANS, new LatLng(42.69, 23.34));
        return Robolectric.buildActivity(DroidTrans.class, intent).setup().get();
    }

    private void answer(DroidTrans droidTrans, int answer) {
        ShadowActivity.PermissionsRequest question = shadowOf((Activity) droidTrans).getLastRequestedPermission();
        assertNotNull("The location is not asked for", question);
        int[] answers = new int[question.requestedPermissions.length];
        Arrays.fill(answers, answer);
        droidTrans.onRequestPermissionsResult(question.requestCode, question.requestedPermissions, answers);
    }
}
