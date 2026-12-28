package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Looper;
import android.widget.ListView;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.gms.maps.model.LatLng;
import com.nostra13.universalimageloader.core.ImageLoader;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.function.BooleanSupplier;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Tests with the list of the closest stations
 */
@RunWith(RobolectricTestRunner.class)
public class ClosestStationsListTest {

    // The coordinates of stop 1287
    private static final LatLng ORLOV_MOST = new LatLng(42.689337378, 23.3389001392);
    // The coordinates of stop 0682
    private static final LatLng OVCHA_KUPEL = new LatLng(42.6826621079, 23.2436037379);
    // The time limit of the refresh and one more second
    private static final Duration TIME_LIMIT = Duration.ofSeconds(9);

    private LocationManager locationManager;

    @Before
    public void setUp() {
        Activity activity = TestSupport.createActivityWithStationsDb();

        // The network can give a location, the GPS is off
        Application application = RuntimeEnvironment.getApplication();
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION);
        locationManager = application.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true);

        // Do not download the picture of the place
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
    }

    @Test
    public void refreshFromTheMenu_endsWithoutLocation() throws Exception {
        ClosestStationsList activity = startList(ORLOV_MOST).get();

        shadowOf(activity).clickMenuItem(R.id.action_cs_list_refresh);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(isRefreshing(activity));

        assertRefreshEnds(activity);
    }

    @Test
    public void refreshWithASwipe_endsWithoutLocation() throws Exception {
        ClosestStationsList activity = startList(ORLOV_MOST).get();

        swipeDown(activity);
        assertTrue(isRefreshing(activity));

        assertRefreshEnds(activity);
    }

    @Test
    public void refresh_noMessageAfterTheListIsClosed() throws Exception {
        ActivityController<ClosestStationsList> controller = startList(ORLOV_MOST);

        swipeDown(controller.get());
        assertTrue(isWaitingForLocation());

        controller.get().finish();
        controller.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idleFor(TIME_LIMIT);

        assertTrue(waitFor(() -> !isWaitingForLocation()));
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void refresh_usesTheLastKnownLocation() throws Exception {
        Location lastKnownLocation = new Location(LocationManager.NETWORK_PROVIDER);
        lastKnownLocation.setLatitude(OVCHA_KUPEL.latitude);
        lastKnownLocation.setLongitude(OVCHA_KUPEL.longitude);
        shadowOf(locationManager).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, lastKnownLocation);
        ClosestStationsList activity = startList(ORLOV_MOST).get();
        assertEquals("1287", getFirstStation(activity));

        swipeDown(activity);
        shadowOf(Looper.getMainLooper()).idleFor(TIME_LIMIT);

        assertTrue(waitFor(() -> !isRefreshing(activity)));
        assertEquals("0682", getFirstStation(activity));
    }

    private void assertRefreshEnds(ClosestStationsList activity) throws Exception {
        shadowOf(Looper.getMainLooper()).idleFor(TIME_LIMIT);

        assertTrue(waitFor(() -> !isRefreshing(activity)));
        assertFalse(isWaitingForLocation());
        assertEquals("1287", getFirstStation(activity));
    }

    private ActivityController<ClosestStationsList> startList(LatLng location) {
        Intent intent = new Intent();
        intent.putExtra(Constants.BUNDLE_CLOSEST_STATIONS_LIST, location);
        return Robolectric.buildActivity(ClosestStationsList.class, intent).setup();
    }

    private void swipeDown(Activity activity) {
        SwipeRefreshLayout swipeRefresh = activity.findViewById(R.id.cs_list_swipe_refresh);
        swipeRefresh.setRefreshing(true);
        SwipeRefreshLayout.OnRefreshListener listener = ReflectionHelpers.getField(swipeRefresh, "mListener");
        listener.onRefresh();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private boolean isRefreshing(Activity activity) {
        return ((SwipeRefreshLayout) activity.findViewById(R.id.cs_list_swipe_refresh)).isRefreshing();
    }

    private boolean isWaitingForLocation() {
        return !shadowOf(locationManager).getLocationUpdateListeners(LocationManager.NETWORK_PROVIDER).isEmpty();
    }

    private String getFirstStation(Activity activity) {
        ListView list = activity.findViewById(android.R.id.list);
        return ((StationEntity) list.getItemAtPosition(0)).getNumber();
    }

    /**
     * Wait up to 5 seconds for a result from the background
     */
    private boolean waitFor(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idle();
        }
        return condition.getAsBoolean();
    }
}
