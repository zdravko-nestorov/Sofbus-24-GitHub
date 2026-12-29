package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.widget.EditText;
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
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.BooleanSupplier;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.closest.stations.map.RetrieveCurrentLocationTest;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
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

    // The pages that wait to be loaded
    private final List<Runnable> tasks = new ArrayList<>();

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

        assertTrue(waitForTheTimeLimit(() -> !isWaitingForLocation()));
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

        assertTrue(waitForTheTimeLimit(() -> !isRefreshing(activity)));
        assertEquals("0682", getFirstStation(activity));
    }

    @Test
    @Config(shadows = RetrieveCurrentLocationTest.RefusedLocationManager.class)
    public void refresh_refusedPermission() throws Exception {
        ClosestStationsList activity = startList(ORLOV_MOST).get();
        shadowOf((Application) RuntimeEnvironment.getApplication()).denyPermissions(
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION);

        swipeDown(activity);

        assertTrue(waitFor(() -> !isRefreshing(activity)));
        assertNotNull(activity.getSupportFragmentManager().findFragmentByTag("dialogFragment"));
        assertNull(ShadowToast.getTextOfLatestToast());
        assertEquals("1287", getFirstStation(activity));
    }

    @Test
    public void streetView_noApplicationForIt() {
        GlobalEntity application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setServicesAvailable(true);
        application.setGoogleStreetViewAvailable(true);
        ClosestStationsList activity = startList(ORLOV_MOST).get();

        shadowOf((Application) application).checkActivities(true);
        activity.findViewById(R.id.cs_list_street_view_button).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertNull(shadowOf((Activity) activity).getNextStartedActivity());
        assertNotNull(activity.getSupportFragmentManager().findFragmentByTag("GooglePlayServicesErrorDialog"));
    }

    @Test
    public void rotation_keepsTheRefreshedLocation() {
        assertRotationKeepsTheRefreshedLocation(ClosestStationsList.class);
    }

    @Test
    @Config(qualifiers = "bg-sw600dp")
    public void rotation_keepsTheRefreshedLocationOnTablets() {
        assertRotationKeepsTheRefreshedLocation(ClosestStationsListDialog.class);
    }

    @Test
    public void rotation_stateWithoutLocation() {
        ActivityController<ClosestStationsList> controller = startList(ORLOV_MOST);
        Bundle state = new Bundle();
        controller.pause().stop().saveInstanceState(state).destroy();
        state.remove(Constants.BUNDLE_CLOSEST_STATIONS_LIST);

        ClosestStationsList activity = Robolectric.buildActivity(ClosestStationsList.class,
                controller.getIntent()).setup(state).get();

        assertEquals("1287", getFirstStation(activity));
    }

    @Test
    public void nextPage_isAddedToTheList() {
        holdTheTasks();
        ClosestStationsList activity = startList(ORLOV_MOST).get();
        search(activity, "1");
        scrollToTheEnd(activity);
        runTheTasks();

        assertEquals(20, getStations(activity).size());
        assertEquals(findClosest(ORLOV_MOST, 20, "1"), getStations(activity));
    }

    @Test
    public void lastPage_isAddedOnce() {
        String text = findTextWithTwoPages();
        holdTheTasks();
        ClosestStationsList activity = startList(ORLOV_MOST).get();
        search(activity, text);
        scrollToTheEnd(activity);
        runTheTasks();
        List<String> stations = getStations(activity);
        assertTrue("Stations: " + stations, stations.size() > 10 && stations.size() < 20);

        scrollToTheEnd(activity);
        assertTrue("The last page is loaded again", tasks.isEmpty());
        assertEquals(stations, getStations(activity));

        // The next page of a new location can be loaded
        activity.refreshClosestStationsListFragment(OVCHA_KUPEL);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(10, getStations(activity).size());
        scrollToTheEnd(activity);
        runTheTasks();
        assertEquals(findClosest(OVCHA_KUPEL, stations.size(), text), getStations(activity));
    }

    @Test
    public void nextPage_isIgnoredWhenTheSearchTextIsChanged() {
        holdTheTasks();
        ClosestStationsList activity = startList(ORLOV_MOST).get();
        search(activity, "1");
        scrollToTheEnd(activity);
        search(activity, "2");
        runTheTasks();
        assertEquals(findClosest(ORLOV_MOST, 10, "2"), getStations(activity));

        // The next pages of the new text can be loaded
        scrollToTheEnd(activity);
        runTheTasks();
        assertEquals(findClosest(ORLOV_MOST, 20, "2"), getStations(activity));
    }

    @Test
    public void nextPage_isIgnoredWhenTheTextIsTypedAgain() {
        holdTheTasks();
        ClosestStationsList activity = startList(ORLOV_MOST).get();
        search(activity, "1");
        scrollToTheEnd(activity);
        runTheTasks();
        scrollToTheEnd(activity);
        search(activity, "12");
        search(activity, "1");
        runTheTasks();

        assertEquals(findClosest(ORLOV_MOST, 10, "1"), getStations(activity));
    }

    @Test
    public void nextPage_isIgnoredWhenTheLocationIsChanged() {
        holdTheTasks();
        ClosestStationsList activity = startList(ORLOV_MOST).get();
        search(activity, "1");
        scrollToTheEnd(activity);
        activity.refreshClosestStationsListFragment(OVCHA_KUPEL);
        runTheTasks();

        assertEquals(findClosest(OVCHA_KUPEL, 10, "1"), getStations(activity));
    }

    /**
     * The last page is full, so the list asks once for the next one, which is empty
     */
    @Test
    public void fullLastPage_theEmptyPageIsLoadedOnce() {
        for (int count : new int[]{10, 20}) {
            setUp();
            TestSupport.execute(TestSupport.createActivity(), "UPDATE SOF_STAT SET STAT_NAME = 'кестен 1234567'"
                    + " WHERE PK_STAT_ID IN (SELECT PK_STAT_ID FROM SOF_STAT WHERE STAT_NUMBER LIKE '1%' LIMIT "
                    + count + ")");
            holdTheTasks();
            ActivityController<ClosestStationsList> controller = startList(ORLOV_MOST);
            search(controller.get(), "1234567");

            for (int page = 2; page <= count / 10 + 1; page++) {
                scrollToTheEnd(controller.get());
                assertEquals("Page " + page + " of " + count, 1, tasks.size());
                runTheTasks();
            }
            assertEverythingIsLoaded(controller.get(), count);

            // The same after the user comes back or rotates the device
            controller.pause().resume();
            assertEverythingIsLoaded(controller.get(), count);
            controller.recreate();
            scrollToTheEnd(controller.get());
            assertEquals(1, tasks.size());
            runTheTasks();
            assertEverythingIsLoaded(controller.get(), count);
        }
    }

    private void assertEverythingIsLoaded(ClosestStationsList activity, int count) {
        ((ListView) activity.findViewById(android.R.id.list)).setSelection(0);
        shadowOf(Looper.getMainLooper()).idle();
        scrollToTheEnd(activity);

        assertTrue("The empty page is loaded again", tasks.isEmpty());
        assertEquals(findClosest(ORLOV_MOST, count, "1234567"), getStations(activity));
        assertEquals(count, new HashSet<>(getStations(activity)).size());
    }

    private void holdTheTasks() {
        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    private void runTheTasks() {
        assertFalse("No page is loading", tasks.isEmpty());
        while (!tasks.isEmpty()) {
            tasks.remove(0).run();
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void search(Activity activity, String text) {
        ((EditText) activity.findViewById(R.id.cs_list_search)).setText(text);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void scrollToTheEnd(Activity activity) {
        ListView list = activity.findViewById(android.R.id.list);
        list.setSelection(list.getCount() - 1);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static List<String> getStations(Activity activity) {
        ListView list = activity.findViewById(android.R.id.list);
        List<String> numbers = new ArrayList<>();
        for (int i = 0; i < list.getCount(); i++) {
            numbers.add(((StationEntity) list.getItemAtPosition(i)).getNumber());
        }
        return numbers;
    }

    private static String findTextWithTwoPages() {
        StationsDataSource stations = new StationsDataSource(TestSupport.createActivity());
        stations.open();
        try {
            for (int number = 100; number < 1000; number++) {
                int count = stations.getClosestStations(ORLOV_MOST, 20, String.valueOf(number)).size();
                if (count > 10 && count < 20) {
                    return String.valueOf(number);
                }
            }
        } finally {
            stations.close();
        }
        throw new AssertionError("There is no such text");
    }

    private static List<String> findClosest(LatLng location, int count, String text) {
        StationsDataSource stations = new StationsDataSource(TestSupport.createActivity());
        stations.open();
        List<String> numbers = new ArrayList<>();
        for (StationEntity station : stations.getClosestStations(location, count, text)) {
            numbers.add(station.getNumber());
        }
        stations.close();
        assertEquals(count, numbers.size());
        return numbers;
    }

    private <T extends ClosestStationsList> void assertRotationKeepsTheRefreshedLocation(Class<T> activityClass) {
        ActivityController<T> controller = startList(activityClass, ORLOV_MOST);
        controller.get().refreshClosestStationsListFragment(OVCHA_KUPEL);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("0682", getFirstStation(controller.get()));

        controller.recreate();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals("0682", getFirstStation(controller.get()));

        // A refresh without a new location keeps the location of the activity
        controller.get().refreshClosestStationsListFragmentFailed();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals("0682", getFirstStation(controller.get()));
    }

    private void assertRefreshEnds(ClosestStationsList activity) throws Exception {
        assertTrue(waitForTheTimeLimit(() -> !isRefreshing(activity)));
        assertFalse(isWaitingForLocation());
        assertEquals("1287", getFirstStation(activity));
    }

    private ActivityController<ClosestStationsList> startList(LatLng location) {
        return startList(ClosestStationsList.class, location);
    }

    private <T extends ClosestStationsList> ActivityController<T> startList(Class<T> activityClass, LatLng location) {
        Intent intent = new Intent();
        intent.putExtra(Constants.BUNDLE_CLOSEST_STATIONS_LIST, location);
        return Robolectric.buildActivity(activityClass, intent).setup();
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
        return waitFor(condition, Duration.ZERO);
    }

    /**
     * The time limit starts in another thread, which can be late on a slow computer. So the clock is
     * moved again on every check
     */
    private boolean waitForTheTimeLimit(BooleanSupplier condition) throws InterruptedException {
        return waitFor(condition, TIME_LIMIT);
    }

    private boolean waitFor(BooleanSupplier condition, Duration step) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idleFor(step);
        }
        return condition.getAsBoolean();
    }
}
