package bg.znestorov.sofbus24.closest.stations.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.core.app.ActivityOptionsCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import com.google.android.gms.maps.model.LatLng;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowLocationManager;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.Calendar;
import java.util.GregorianCalendar;

import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.RetrieveCurrentLocationTypeEnum;
import bg.znestorov.sofbus24.main.ClosestStationsList;
import bg.znestorov.sofbus24.main.ClosestStationsListDialog;
import bg.znestorov.sofbus24.main.DroidTrans;
import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.MapUtils;

@RunWith(RobolectricTestRunner.class)
public class RetrieveCurrentLocationTest {

    // The coordinates of stop 1287
    private static final LatLng ORLOV_MOST = new LatLng(42.689337378, 23.3389001392);
    // The coordinates of stop 682
    private static final LatLng OVCHA_KUPEL = new LatLng(42.6826621079, 23.2436037379);

    private GlobalEntity globalContext;
    private LocationManager locationManager;
    private RetrieveCurrentLocation search;

    @Before
    public void setUp() {
        globalContext = (GlobalEntity) RuntimeEnvironment.getApplication();
        globalContext.setPhoneDevice(true);
        locationManager = globalContext.getSystemService(LocationManager.class);

        // The clock of the tests starts from zero, so nothing can be old there
        ShadowSystemClock.advanceBy(Duration.ofDays(2));

        // The network can give a location, the GPS is off
        shadowOf((Application) globalContext).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true);
    }

    /**
     * Only one background task runs at a time, so a search without an end would stop the next tests
     */
    @After
    public void stopSearch() {
        if (search != null) {
            search.cancel(true);
        }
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
    public void linesAsHomeScreen_afterTheSystemStoppedTheApplication() throws Exception {
        setLastKnownLocation();
        globalContext.setHssContext(null);

        assertNull(cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.DT_HOME_SCREEN));
    }

    @Test
    public void linesAsHomeScreen_afterTheStartScreenIsClosed() throws Exception {
        setLastKnownLocation();

        // The start screen does not load its data here
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
        HomeScreenSelect start = Robolectric.buildActivity(HomeScreenSelect.class).create().destroy().get();
        ShadowPausedAsyncTask.overrideExecutor(task -> new Thread(task).start());

        cancelRetrieve(start, RetrieveCurrentLocationTypeEnum.DT_HOME_SCREEN);

        assertNull(shadowOf((Activity) start).getNextStartedActivityForResult());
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

    /**
     * A user who stands still gets no second location, so the first one must be enough
     */
    @Test
    public void firstNetworkLocation_isUsedAtOnce() throws Exception {
        assertFoundAtOnce(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT, Constants.BUNDLE_CLOSEST_STATIONS_LIST);
        assertFoundAtOnce(RetrieveCurrentLocationTypeEnum.DT_INIT, Constants.BUNDLE_DROID_TRANS);
    }

    @Test
    public void firstGpsLocation_isUsedAtOnce() throws Exception {
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);

        find(LocationManager.GPS_PROVIDER, ORLOV_MOST, Duration.ZERO, 5);

        assertEquals(ORLOV_MOST, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
    }

    /**
     * The device can give a saved location first. The new one is used, also if it is at the same place
     */
    @Test
    public void savedLocation_isNotUsed() throws Exception {
        for (LatLng saved : new LatLng[]{OVCHA_KUPEL, ORLOV_MOST}) {
            FragmentActivity activity = createActivity(FragmentActivity.class);
            start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);

            find(LocationManager.NETWORK_PROVIDER, saved, Duration.ofMinutes(3), 20);
            find(LocationManager.NETWORK_PROVIDER, saved, Duration.ofMinutes(2), 20);
            assertNull(getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));

            find(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ZERO, 20);
            assertEquals(ORLOV_MOST, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
        }
    }

    /**
     * The mobile network alone can be wrong with some kilometers, so the GPS has time to find a better location
     */
    @Test
    public void inaccurateLocation_waitsForABetterOne() throws Exception {
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true);
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);

        find(LocationManager.NETWORK_PROVIDER, OVCHA_KUPEL, Duration.ZERO, 1500);
        assertNull(getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));

        find(LocationManager.GPS_PROVIDER, ORLOV_MOST, Duration.ZERO, 5);
        assertEquals(ORLOV_MOST, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
    }

    /**
     * The stops are often 200 meters apart. A better location can come a second later
     */
    @Test
    public void lessAccurateLocation_waitsAShortTimeForABetterOne() throws Exception {
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);
        find(LocationManager.NETWORK_PROVIDER, OVCHA_KUPEL, Duration.ZERO, 400);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertNull(getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
        find(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ZERO, 20);
        assertEquals(ORLOV_MOST, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));

        // No better one comes, and a worse one is not used
        activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);
        find(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ZERO, 300);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2500));
        find(LocationManager.NETWORK_PROVIDER, OVCHA_KUPEL, Duration.ZERO, 400);
        assertNull(getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        assertEquals(ORLOV_MOST, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
    }

    /**
     * The loading window ends before a better location comes
     */
    @Test
    public void lessAccurateLocation_isBetterThanTheLastKnownOne() throws Exception {
        setLastKnownLocation(LocationManager.GPS_PROVIDER, OVCHA_KUPEL, Duration.ZERO);
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);
        find(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ofSeconds(5), 400);

        search.cancel(true);

        assertEquals(ORLOV_MOST, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
    }

    /**
     * Android gives the approximate location only once in 10 minutes, so the application does not wait for another one
     */
    @Test
    public void approximateLocation_isUsedAtOnce() throws Exception {
        shadowOf((Application) globalContext).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true);
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);

        // Both providers answer at the same time and the newer location is used
        find(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ofMinutes(4), 2000);
        find(LocationManager.GPS_PROVIDER, OVCHA_KUPEL, Duration.ofMinutes(9), 2000);

        LatLng found = getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST);
        assertNotNull(found);
        assertEquals(ORLOV_MOST.longitude, found.longitude, 0.03);
    }

    @Test
    public void lastKnownLocation_theNewestOneIsUsed() throws Exception {
        setLastKnownLocation(LocationManager.GPS_PROVIDER, OVCHA_KUPEL, Duration.ofHours(3));
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ofMinutes(1));
        assertEquals(ORLOV_MOST, cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT)
                .getParcelableExtra(Constants.BUNDLE_CLOSEST_STATIONS_LIST));

        setLastKnownLocation(LocationManager.GPS_PROVIDER, OVCHA_KUPEL, Duration.ofSeconds(40));
        assertEquals(OVCHA_KUPEL, cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.DT_INIT)
                .getParcelableExtra(Constants.BUNDLE_DROID_TRANS));
    }

    /**
     * The user can be far away from a place that the device found long ago, so the application says it
     */
    @Test
    public void lastKnownLocation_theUserSeesThatItIsOld() throws Exception {
        for (RetrieveCurrentLocationTypeEnum type : new RetrieveCurrentLocationTypeEnum[]{
                RetrieveCurrentLocationTypeEnum.CS_LIST_INIT, RetrieveCurrentLocationTypeEnum.CS_LIST_REFRESH,
                RetrieveCurrentLocationTypeEnum.DT_INIT, RetrieveCurrentLocationTypeEnum.DT_REFRESH}) {
            assertNull(getMessage(type, Duration.ofMinutes(9)));

            String message = getMessage(type, Duration.ofMinutes(11));
            assertTrue(type + ": " + message, message != null && message.matches("Новото ви местоположение не беше"
                    + " намерено\\. Използвано е последното известно от (\\d\\d\\.\\d\\d\\., )?\\d\\d:\\d\\d\\."));
        }
    }

    @Test
    @Config(qualifiers = "en")
    public void lastKnownLocation_theUserSeesThatItIsOldInEnglish() throws Exception {
        String message = getMessage(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT, Duration.ofDays(1));

        assertTrue(message, message != null && message.matches("Your new location was not found\\."
                + " The last known one from \\d\\d\\.\\d\\d\\., \\d\\d:\\d\\d is used\\."));
    }

    /**
     * The approximate location is always some minutes old. A message is needed only when the device gave no answer
     */
    @Test
    public void approximateLocation_noMessageWhenItIsAnAnswer() throws Exception {
        shadowOf((Application) globalContext).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);
        find(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ofMinutes(12), 2000);
        assertNotNull(getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
        assertNull(ShadowToast.getTextOfLatestToast());

        assertNotNull(getMessage(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT, Duration.ofMinutes(12)));
    }

    /**
     * Android 12.0 never answers an application that has only the approximate location, so there is nothing to wait for
     */
    @Test
    public void approximateLocationOnAndroid12_doesNotWait() throws Exception {
        shadowOf((Application) globalContext).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        int sdk = Build.VERSION.SDK_INT;
        try {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", Build.VERSION_CODES.S);

            // There is no known location
            assertNull(startAndGetLocation());
            assertEquals(globalContext.getString(R.string.app_location_timeout_error),
                    ShadowToast.getTextOfLatestToast());
            assertFalse(isWaitingForLocation());

            ShadowToast.reset();
            setLastKnownLocation(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ofMinutes(9));
            assertEquals(ORLOV_MOST, startAndGetLocation());
            assertNull(ShadowToast.getTextOfLatestToast());

            setLastKnownLocation(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ofMinutes(11));
            assertEquals(ORLOV_MOST, startAndGetLocation());
            assertNotNull(ShadowToast.getTextOfLatestToast());

            // The accurate location has an answer there
            shadowOf((Application) globalContext).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
            assertNull(startAndGetLocation());
            assertTrue(isWaitingForLocation());
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdk);
        }
    }

    @Test
    public void approximateLocationOnOtherVersions_waits() throws Exception {
        shadowOf((Application) globalContext).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        setLastKnownLocation();
        int sdk = Build.VERSION.SDK_INT;
        try {
            for (int version : new int[]{Build.VERSION_CODES.R, Build.VERSION_CODES.S_V2, sdk}) {
                ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", version);

                FragmentActivity activity = createActivity(FragmentActivity.class);
                start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);
                assertNull("API " + version, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
                assertTrue(isWaitingForLocation());

                // The time for an answer is over
                stopSearch();
                assertEquals(ORLOV_MOST, getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST));
            }
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdk);
        }
    }

    @Test
    public void timeOfLocation_hasTheDayOnlyWhenItIsNotToday() {
        long now = new GregorianCalendar(2027, Calendar.JANUARY, 1, 14, 20).getTimeInMillis();
        assertEquals("14:09", getTimeOfLocation(Duration.ofMinutes(11), now));
        assertEquals("00:00", getTimeOfLocation(Duration.ofMinutes(14 * 60 + 20), now));
        assertEquals("31.12., 23:59", getTimeOfLocation(Duration.ofMinutes(14 * 60 + 21), now));
        assertEquals("31.12., 14:20", getTimeOfLocation(Duration.ofDays(1), now));
    }

    private String getTimeOfLocation(Duration age, long now) {
        Location location = createLocation(LocationManager.GPS_PROVIDER, ORLOV_MOST, age, 20);
        // The clock of the GPS is wrong
        location.setTime(0);
        return MapUtils.getTimeOfLocation(location, now);
    }

    /**
     * Get the message when nothing new is found and the last known location has this age
     */
    private String getMessage(RetrieveCurrentLocationTypeEnum type, Duration age) throws Exception {
        ShadowToast.reset();
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, age);
        cancelRetrieve(type == RetrieveCurrentLocationTypeEnum.DT_REFRESH ? createActivity(TestDroidTrans.class)
                : type == RetrieveCurrentLocationTypeEnum.CS_LIST_REFRESH ? createActivity(TestClosestStationsList.class)
                : createActivity(FragmentActivity.class), type);
        return ShadowToast.getTextOfLatestToast();
    }

    /**
     * Some devices refuse the GPS, if the user allowed only the approximate location
     */
    @Test
    @Config(shadows = OnlyNetworkLocationManager.class)
    public void lastKnownLocation_refusedProvidersAreSkipped() throws Exception {
        setLastKnownLocation();

        assertEquals(ORLOV_MOST, cancelAndGetStartedIntent(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT)
                .getParcelableExtra(Constants.BUNDLE_CLOSEST_STATIONS_LIST));
    }

    @Test
    @Config(shadows = RefusedLocationManager.class)
    public void refusedPermission_list() throws Exception {
        assertPermissionDialog(startWithoutPermission(
                RetrieveCurrentLocationTypeEnum.CS_LIST_INIT), "Софбус 24 няма разрешение да използва "
                + "вашето местоположение. Моля, отворете настройките на приложението и разрешете достъпа до "
                + "\"Местоположение\".");
    }

    @Test
    @Config(qualifiers = "en", shadows = RefusedLocationManager.class)
    public void refusedPermission_listInEnglish() throws Exception {
        assertPermissionDialog(startWithoutPermission(
                RetrieveCurrentLocationTypeEnum.CS_LIST_INIT), "Sofbus 24 does not have a permission to use "
                + "your location. Please open the settings of the application and allow the access to "
                + "\"Location\".");
    }

    @Test
    @Config(shadows = RefusedLocationManager.class)
    public void refusedPermission_refreshOfLines() throws Exception {
        assertPermissionDialog(startWithoutPermission(
                RetrieveCurrentLocationTypeEnum.DT_REFRESH), "Софбус 24 няма разрешение да използва "
                + "вашето местоположение. Моля, отворете настройките на приложението и разрешете достъпа до "
                + "\"Местоположение\".");
    }

    @Test
    public void locationIsOff_opensTheLocationSettings() throws Exception {
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        FragmentActivity activity = startAndWait(RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);

        getLocationDialog(activity).getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                shadowOf(activity).getNextStartedActivity().getAction());
    }

    /**
     * Check the message and press the button of the dialog
     */
    private void assertPermissionDialog(FragmentActivity activity, String message) {
        AlertDialog dialog = getLocationDialog(activity);
        assertNull(ShadowToast.getTextOfLatestToast());
        assertEquals(message, shadowOf(dialog).getMessage().toString());

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.getAction());
        assertEquals("package:" + activity.getPackageName(), intent.getDataString());
    }

    private AlertDialog getLocationDialog(FragmentActivity activity) {
        DialogFragment fragment = (DialogFragment) activity.getSupportFragmentManager()
                .findFragmentByTag("dialogFragment");
        return (AlertDialog) fragment.getDialog();
    }

    private FragmentActivity startWithoutPermission(RetrieveCurrentLocationTypeEnum type) throws Exception {
        shadowOf((Application) globalContext).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION);
        return startAndWait(type);
    }

    /**
     * Start to look for a location and wait for the end
     */
    private FragmentActivity startAndWait(RetrieveCurrentLocationTypeEnum type) throws Exception {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        ProgressDialog progressDialog = new ProgressDialog(activity);
        new RetrieveCurrentLocation(activity, activity.getSupportFragmentManager(), progressDialog, type).execute();

        for (int i = 0; i < 100 && progressDialog.isShowing(); i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idle();
        }
        return activity;
    }

    private void setLastKnownLocation() {
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ofMinutes(1));
    }

    private void setLastKnownLocation(String provider, LatLng place, Duration age) {
        shadowOf(locationManager).setLastKnownLocation(provider, createLocation(provider, place, age, 20));
    }

    /**
     * The device gives a location to the application
     */
    private void find(String provider, LatLng place, Duration age, float accuracy) {
        shadowOf(locationManager).simulateLocation(createLocation(provider, place, age, accuracy));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Location createLocation(String provider, LatLng place, Duration age, float accuracy) {
        Location location = new Location(provider);
        location.setLatitude(place.latitude);
        location.setLongitude(place.longitude);
        location.setAccuracy(accuracy);
        location.setTime(System.currentTimeMillis() - age.toMillis());
        location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() - age.toNanos());
        return location;
    }

    private void assertFoundAtOnce(RetrieveCurrentLocationTypeEnum type, String key) throws Exception {
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, type);

        find(LocationManager.NETWORK_PROVIDER, ORLOV_MOST, Duration.ZERO, 20);

        assertEquals(ORLOV_MOST, getFoundLocation(activity, key));
        assertFalse(isWaitingForLocation());
    }

    private void start(FragmentActivity activity, RetrieveCurrentLocationTypeEnum type) {
        search = new RetrieveCurrentLocation(activity, activity.getSupportFragmentManager(),
                new ProgressDialog(activity), type);
        search.execute();
    }

    private LatLng startAndGetLocation() throws Exception {
        FragmentActivity activity = createActivity(FragmentActivity.class);
        start(activity, RetrieveCurrentLocationTypeEnum.CS_LIST_INIT);
        return getFoundLocation(activity, Constants.BUNDLE_CLOSEST_STATIONS_LIST);
    }

    /**
     * Wait a little for the next screen. Nobody cancels the search here
     *
     * @return the location for the next screen or null if the application still looks for it
     */
    private LatLng getFoundLocation(FragmentActivity activity, String key) throws Exception {
        for (int i = 0; i < 20; i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idle();
            Intent intent = shadowOf(activity).getNextStartedActivity();
            if (intent != null) {
                return intent.getParcelableExtra(key);
            }
        }
        return null;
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
     * Refuses the location updates, as Android does without the permission
     */
    @Implements(LocationManager.class)
    public static class RefusedLocationManager extends ShadowLocationManager {

        @Implementation
        protected void requestLocationUpdates(String provider, long minTime, float minDistance,
                                              LocationListener listener) {
            throw new SecurityException("The location is not allowed");
        }
    }

    /**
     * Refuses the last location of the GPS
     */
    @Implements(LocationManager.class)
    public static class OnlyNetworkLocationManager extends ShadowLocationManager {

        @Implementation
        @Override
        protected Location getLastKnownLocation(String provider) {
            if (LocationManager.GPS_PROVIDER.equals(provider)) {
                throw new SecurityException("The provider is not allowed: " + provider);
            }
            return super.getLastKnownLocation(provider);
        }
    }

    /**
     * Has no list to refresh
     */
    public static class TestClosestStationsList extends ClosestStationsList {

        @Override
        public void refreshClosestStationsListFragment(LatLng currentLocation) {
        }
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
        public boolean isReadyForHomeScreen() {
            return true;
        }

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
