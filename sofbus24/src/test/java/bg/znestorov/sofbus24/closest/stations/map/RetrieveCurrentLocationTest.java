package bg.znestorov.sofbus24.closest.stations.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.ProgressDialog;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Looper;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.core.app.ActivityOptionsCompat;
import androidx.fragment.app.FragmentActivity;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.RetrieveCurrentLocationTypeEnum;
import bg.znestorov.sofbus24.main.ClosestStationsList;
import bg.znestorov.sofbus24.main.ClosestStationsListDialog;
import bg.znestorov.sofbus24.main.ClosestStationsMap;
import bg.znestorov.sofbus24.main.DroidTrans;
import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

@RunWith(RobolectricTestRunner.class)
public class RetrieveCurrentLocationTest {

    // The coordinates of stop 1287
    private static final LatLng ORLOV_MOST = new LatLng(42.689337378, 23.3389001392);

    private GlobalEntity globalContext;
    private LocationManager locationManager;

    @Before
    public void setUp() {
        globalContext = (GlobalEntity) RuntimeEnvironment.getApplication();
        globalContext.setPhoneDevice(true);
        locationManager = globalContext.getSystemService(LocationManager.class);

        // The network can give a location, the GPS is off
        shadowOf((Application) globalContext).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true);
    }

    @Test
    public void lastKnownLocation_list() throws Exception {
        setLastKnownLocation();

        Intent intent = cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);

        assertEquals(ClosestStationsList.class.getName(), intent.getComponent().getClassName());
        assertEquals(ORLOV_MOST, intent.getParcelableExtra(Constants.BUNDLE_CLOSEST_STATIONS_LIST));
    }

    @Test
    public void lastKnownLocation_listOnTablets() throws Exception {
        globalContext.setPhoneDevice(false);
        setLastKnownLocation();

        Intent intent = cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);

        assertEquals(ClosestStationsListDialog.class.getName(), intent.getComponent().getClassName());
        assertEquals(ORLOV_MOST, intent.getParcelableExtra(Constants.BUNDLE_CLOSEST_STATIONS_LIST));
    }

    @Test
    public void lastKnownLocation_map() throws Exception {
        setLastKnownLocation();

        Intent intent = cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.CS_MAP_INIT);

        assertEquals(ClosestStationsMap.class.getName(), intent.getComponent().getClassName());
    }

    @Test
    public void lastKnownLocation_lines() throws Exception {
        setLastKnownLocation();

        Intent intent = cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.DT_INIT);

        assertEquals(DroidTrans.class.getName(), intent.getComponent().getClassName());
        assertEquals(ORLOV_MOST, intent.getParcelableExtra(Constants.BUNDLE_DROID_TRANS));
    }

    @Test
    public void lastKnownLocation_linesAsHomeScreen() throws Exception {
        setLastKnownLocation();
        TestHomeScreenSelect homeScreen = new TestHomeScreenSelect();
        globalContext.setHssContext(homeScreen);

        cancelRetrieve(createActivity(FragmentActivity.class), RetrieveCurrentLocationTypeEnum.DT_HOME_SCREEN);

        assertEquals(ORLOV_MOST, homeScreen.startedIntent.getParcelableExtra(Constants.BUNDLE_DROID_TRANS));
    }

    @Test
    public void lastKnownLocation_refreshOfLines() throws Exception {
        setLastKnownLocation();
        TestDroidTrans activity = createActivity(TestDroidTrans.class);

        cancelRetrieve(activity, RetrieveCurrentLocationTypeEnum.DT_REFRESH);

        assertNotNull(activity.refreshLocation);
        assertEquals(ORLOV_MOST.latitude, activity.refreshLocation.getLatitude(), 0);
        assertEquals(ORLOV_MOST.longitude, activity.refreshLocation.getLongitude(), 0);
    }

    private void setLastKnownLocation() {
        Location location = new Location(LocationManager.NETWORK_PROVIDER);
        location.setLatitude(ORLOV_MOST.latitude);
        location.setLongitude(ORLOV_MOST.longitude);
        shadowOf(locationManager).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, location);
    }

    private <T extends FragmentActivity> T createActivity(Class<T> activityClass) {
        T activity = Robolectric.buildActivity(activityClass).get();
        activity.setTheme(R.style.AppThemeLight);
        return activity;
    }

    private Intent cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum type) throws Exception {
        FragmentActivity activity = createActivity(FragmentActivity.class);
        cancelRetrieve(activity, type);
        return shadowOf(activity).getNextStartedActivity();
    }

    /**
     * Start to look for a location and press "back" on the loading window
     */
    private void cancelRetrieve(FragmentActivity activity, RetrieveCurrentLocationTypeEnum type) throws Exception {
        ProgressDialog progressDialog = new ProgressDialog(activity);
        new RetrieveCurrentLocation(activity, activity.getSupportFragmentManager(), progressDialog, type).execute();
        assertTrue(isWaitingForLocation());

        progressDialog.cancel();
        for (int i = 0; i < 100 && isWaitingForLocation(); i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private boolean isWaitingForLocation() {
        return !shadowOf(locationManager).getLocationUpdateListeners(LocationManager.NETWORK_PROVIDER).isEmpty();
    }

    /**
     * Keeps the location of the refresh
     */
    public static class TestDroidTrans extends DroidTrans {

        private Location refreshLocation;

        @Override
        public void refreshDroidTransActivity(Location currentLocation) {
            refreshLocation = currentLocation;
        }
    }

    /**
     * Keeps the started home screen
     */
    public static class TestHomeScreenSelect extends HomeScreenSelect {

        private Intent startedIntent;

        @Override
        public ActivityResultLauncher<Intent> getHomeScreenLauncher() {
            return new ActivityResultLauncher<Intent>() {
                @Override
                public void launch(Intent intent, ActivityOptionsCompat options) {
                    startedIntent = intent;
                }

                @Override
                public void unregister() {
                }

                @Override
                public ActivityResultContract<Intent, ?> getContract() {
                    return null;
                }
            };
        }
    }
}
