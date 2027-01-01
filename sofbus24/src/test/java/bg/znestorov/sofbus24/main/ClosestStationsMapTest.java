package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.app.ProgressDialog;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListAdapter;
import android.widget.TextView;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Html;
import android.util.TypedValue;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLocationManager;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.MapUtils;

/**
 * Tests with the map of the closest stations
 */
@RunWith(RobolectricTestRunner.class)
public class ClosestStationsMapTest {

    private static final String[] METHODS = {"visualizeClosestStations", "visualizeFavouritesStations"};
    private static final StationEntity LONGEST_NAME = createStation("2696",
            "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ");
    private static final String[] LONGEST_ROWS = {"РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ (2696)",
            "Автобуси"};
    // The last window over a marker
    private static ViewGroup window;

    // The background tasks wait here and are not run
    private final List<Runnable> tasks = new ArrayList<>();
    private Application application;

    @Before
    public void setUp() {
        application = RuntimeEnvironment.getApplication();
        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());
        setLocationEnabled(true);
        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    /**
     * Android 11+ does not tell which other applications are installed
     */
    @Test
    public void directions_areOpenedWhenTheOtherApplicationsAreHidden() {
        ClosestStationsMap map = openDirections();

        assertTrue("A request is sent first", tasks.isEmpty());
        Intent intent = shadowOf((Activity) map).getNextStartedActivity();
        assertNotNull("Nothing is opened", intent);
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=42.69,23.34&travelmode=walking",
                intent.getDataString());
        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("Разстояние: ~3км"));
    }

    @Test
    public void directions_noApplicationForThem() {
        shadowOf(application).checkActivities(true);
        ClosestStationsMap map = openDirections();

        assertNull(shadowOf((Activity) map).getNextStartedActivity());
        assertEquals(map.getString(R.string.cs_map_fetch_route_error), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void streetView_noApplicationForIt() {
        ((GlobalEntity) application).setGoogleStreetViewAvailable(true);
        ClosestStationsMap map = Robolectric.buildActivity(ClosestStationsMap.class).setup().get();
        ReflectionHelpers.setField(map, "selectedMarkerLatLng", new LatLng(42.69, 23.34));

        shadowOf(application).checkActivities(true);
        shadowOf((Activity) map).clickMenuItem(R.id.action_gm_map_gsv);
        shadowOf(Looper.getMainLooper()).idle();

        assertNull(shadowOf((Activity) map).getNextStartedActivity());
        assertNotNull(map.getSupportFragmentManager().findFragmentByTag("GooglePlayServicesErrorDialog"));
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void percentInTheName() {
        List<StationEntity> stations = Collections.singletonList(new StationEntity("2220", "2696", "100% ПАРК",
                "42.62", "23.297", VehicleTypeEnum.BTT, ""));
        ClosestStationsMap map = Robolectric.buildActivity(ClosestStationsMap.class).setup().get();
        ReflectionHelpers.setField(map, "csMap", FakeGoogleMap.create());

        ReflectionHelpers.callInstanceMethod(map, "visualizeClosestStations",
                ReflectionHelpers.ClassParameter.from(Location.class, new Location("test")),
                ReflectionHelpers.ClassParameter.from(List.class, stations));
        ReflectionHelpers.callInstanceMethod(map, "visualizeFavouritesStations",
                ReflectionHelpers.ClassParameter.from(List.class, stations));

        assertEquals(Arrays.asList("100% ПАРК (2696)", "100% ПАРК (2696)"), FakeGoogleMap.TITLES);
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void onRequest_theNameIsWhole() {
        ClosestStationsMap map = openMapWithStations("visualizeClosestStations",
                createStation("2696", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"),
                createStation("0682", "ПАРК"));

        assertEquals(Arrays.asList(LONGEST_ROWS[0], "ПАРК (0682)"), FakeGoogleMap.TITLES);
        assertEquals(map.getString(R.string.cs_map_type_bus), getSnippet(0));
        assertTrue(getSnippet(1), getSnippet(1).matches("Автобуси( и тролеи)?"));
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void onRequest_favourites() {
        openMapWithStations("visualizeFavouritesStations",
                createStation("2696", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"),
                createStation("2697", "МОЯТА - ПО ЖЕЛАНИЕ"));

        // A name that the user wrote is shown as it is written
        assertEquals(Arrays.asList(LONGEST_ROWS[0], "МОЯТА - ПО ЖЕЛАНИЕ (2697)"),
                FakeGoogleMap.TITLES);
        for (int i = 0; i < 2; i++) {
            assertTrue(getSnippet(i), getSnippet(i).matches("Автобуси[^·\n]*"));
        }
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void onRequest_englishApplication() {
        PreferenceManager.getDefaultSharedPreferences(application).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        StationsDataSource stations = new StationsDataSource(TestSupport.createActivityWithStationsDb());
        stations.open();
        StationEntity station = stations.getStation("2696");
        stations.close();

        for (String method : METHODS) {
            ClosestStationsMap map = openMapInLanguage("en", method, station);
            assertRows("RAZKLONA ZA DRAGALEVSKI MANASTIR - PO ZHELANIE (2696)", "Buses");

            findLocation(map, 42.7);
            FakeGoogleMap.markerClickListener.onMarkerClick(FakeGoogleMap.MARKERS.get(0));
            assertTrue(getSnippet(0), getSnippet(0).matches("Buses\nDistance: ~\\S.*"));
        }
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void metro_hasItsNumberToo() {
        openMapWithStations("visualizeClosestStations", new StationEntity("", "100001", "СЛИВНИЦА", "42.72",
                "23.26", VehicleTypeEnum.METRO1, ""));

        assertEquals("СЛИВНИЦА (100001)", FakeGoogleMap.TITLES.get(0));
        assertTrue(getSnippet(0), getSnippet(0).matches("[^·\n]+"));
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void aTapOnTheWindowOfAMarkerIsForItsStop() {
        for (String method : new String[]{"visualizeClosestStations", "visualizeFavouritesStations"}) {
            openMapWithStations(method,
                    createStation("2696", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"),
                    createStation("2697", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"));

            FakeGoogleMap.infoWindowClickListener.onInfoWindowClick(FakeGoogleMap.MARKERS.get(1));
            shadowOf(Looper.getMainLooper()).idle();

            ProgressDialog dialog = (ProgressDialog) ShadowDialog.getLatestDialog();
            String message = ((TextView) dialog.findViewById(android.R.id.message)).getText().toString();
            assertTrue(message, message.contains("ПО ЖЕЛАНИЕ (2697)"));
        }
    }

    /**
     * The rows with the longest name. The distance is the one from the list of the closest stops
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w411dp-h891dp-port-420dpi")
    public void window_normalPhone() {
        for (String method : METHODS) {
            assertAllRows(openMapWithStations(method, LONGEST_NAME));
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w411dp-h891dp-port-420dpi", fontScale = 2f)
    public void window_normalPhoneWithTheLargestFont() {
        for (String method : METHODS) {
            ClosestStationsMap map = openMapWithStations(method, LONGEST_NAME);
            StationMapTest.setBars(map, 98, 72);
            assertAllRows(map);
            assertEquals(getTextSize(map, 2f), getRow(0).getTextSize(), 0);
        }
    }

    /**
     * A small phone in landscape has a place for all rows with the normal font
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w640dp-h360dp-land-xhdpi")
    public void window_lowScreen() {
        for (String method : METHODS) {
            ClosestStationsMap map = openMapWithStations(method, LONGEST_NAME);
            StationMapTest.setBars(map, 72, 20);
            assertAllRows(map);
            window.measure(0, 0);
            assertTrue("" + window.getMeasuredHeight(), window.getMeasuredHeight() <= 71 * 2);
        }
    }

    /**
     * With the largest font the distance is left out there
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w640dp-h360dp-land-xhdpi", fontScale = 2f)
    public void window_lowScreenWithTheLargestFont_noDistance() {
        for (String method : METHODS) {
            ClosestStationsMap map = openMapWithStations(method, LONGEST_NAME);
            StationMapTest.setBars(map, 72, 20);
            findLocation(map, 42.7);
            assertRows(LONGEST_ROWS);

            window.measure(0, 0);
            assertTrue("" + window.getMeasuredHeight(), window.getMeasuredHeight() <= 71 * 2);
            assertTrue(getRow(0).getTextSize() >= 14 * 2);
            // TalkBack still says it
            assertTrue(getSnippet(0), getSnippet(0).endsWith("\n" + getDistanceInTheList(map, 42.7)));
        }
    }

    /**
     * The text stays as large as the user wants, when the window has a place for it without the distance
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w640dp-h360dp-land-xhdpi", fontScale = 1.5f)
    public void window_theDistanceIsLeftOutBeforeTheTextIsSmaller() {
        ClosestStationsMap map = openMapWithStations(METHODS[0], createStation("2696", "ПАРК - ПО ЖЕЛАНИЕ"));
        StationMapTest.setBars(map, 72, 20);
        findLocation(map, 42.7);

        assertRows("ПАРК - ПО ЖЕЛАНИЕ (2696)", LONGEST_ROWS[1]);
        assertEquals(getTextSize(map, 1.5f), getRow(0).getTextSize(), 0);
    }

    /**
     * In portrait this map has one more bar under it, so its bars are higher than in landscape
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 2f)
    public void window_smallPhoneWithTheLargestFont_isNotHigherThanTheMap() {
        ClosestStationsMap map = openMapWithStations(METHODS[0], LONGEST_NAME);
        StationMapTest.setBars(map, 98, 72);
        findLocation(map, 42.7);

        assertRows(LONGEST_ROWS);
        window.measure(0, 0);
        assertTrue("" + window.getMeasuredHeight(), window.getMeasuredHeight() <= ((640 - 98 - 72) / 2 - 63) * 2);
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w411dp-h891dp-port-420dpi")
    public void window_theDistanceIsFromTheUserAndNotFromATappedPlace() {
        ClosestStationsMap map = openMapWithStations(METHODS[0], LONGEST_NAME);
        findLocation(map, 42.7);
        ReflectionHelpers.<GoogleMap.OnMapClickListener>getField(map, "onMapClickListener")
                .onMapClick(new LatLng(42.63, 23.3));
        ReflectionHelpers.<GoogleMap.OnMapLongClickListener>getField(map, "onMapLongClickListener")
                .onMapLongClick(new LatLng(42.64, 23.3));

        assertRows(withDistance(map, 42.7));
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w411dp-h891dp-port-420dpi")
    public void window_noLocation_noDistance() {
        ClosestStationsMap map = openMapWithStations(METHODS[0], LONGEST_NAME);
        assertRows(LONGEST_ROWS);

        // The center of Sofia is shown and a place is tapped
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertEquals(Constants.GLOBAL_PARAM_SOFIA_CENTER_LATITUDE, getShownLatitude(map), 0);
        ReflectionHelpers.<GoogleMap.OnMapClickListener>getField(map, "onMapClickListener")
                .onMapClick(new LatLng(42.63, 23.3));
        assertRows(LONGEST_ROWS);
    }

    /**
     * The markers stay when the user moves. A short way does not load the stops again, but the distance is another
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class},
            qualifiers = "bg-w411dp-h891dp-port-420dpi")
    public void window_theDistanceIsCountedWhenItOpens() {
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, 42.7, Duration.ofMinutes(4));
        ClosestStationsMap map = openMapWithStations(METHODS[0], LONGEST_NAME);
        shadowOf(Looper.getMainLooper()).idle();
        assertRows(withDistance(map, 42.7));

        for (double latitude : new double[]{42.65, 42.6501}) {
            findLocation(map, latitude);
            assertRows(withDistance(map, latitude));
        }
        assertNotEquals(getDistanceInTheList(map, 42.65), getDistanceInTheList(map, 42.6501));
    }

    private static void assertAllRows(ClosestStationsMap map) {
        findLocation(map, 42.7);
        assertRows(withDistance(map, 42.7));
        StationMapTest.assertWholeWindow(withDistance(map, 42.7));
        assertEquals(LONGEST_ROWS[0], FakeGoogleMap.MARKERS.get(0).getTitle());
        assertEquals("Автобуси\n" + getDistanceInTheList(map, 42.7), getSnippet(0));
    }

    /**
     * Tap the sign of the stop and read the window over it
     */
    private static void assertRows(String... rows) {
        Marker marker = FakeGoogleMap.MARKERS.get(0);
        assertFalse(FakeGoogleMap.markerClickListener.onMarkerClick(marker));
        window = (ViewGroup) FakeGoogleMap.infoWindowAdapter.getInfoContents(marker);

        List<String> shown = new ArrayList<>();
        for (int i = 0; i < window.getChildCount(); i++) {
            shown.add(getRow(i).getText().toString());
        }
        assertEquals(Arrays.asList(rows), shown);
    }

    private static TextView getRow(int row) {
        return (TextView) window.getChildAt(row);
    }

    private static float getTextSize(Activity map, float fontScale) {
        assertEquals(fontScale, map.getResources().getConfiguration().fontScale, 0);
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14, map.getResources().getDisplayMetrics());
    }

    private static String[] withDistance(Activity map, double latitude) {
        List<String> rows = new ArrayList<>(Arrays.asList(LONGEST_ROWS));
        rows.add(getDistanceInTheList(map, latitude));
        return rows.toArray(new String[0]);
    }

    private static String getDistanceInTheList(Activity map, double latitude) {
        ListAdapter list = (ListAdapter) ReflectionHelpers.callConstructor(
                ReflectionHelpers.loadClass(ClosestStationsMapTest.class.getClassLoader(),
                        "bg.znestorov.sofbus24.closest.stations.list.ClosestStationsListAdapter"),
                ReflectionHelpers.ClassParameter.from(Activity.class, map),
                ReflectionHelpers.ClassParameter.from(LatLng.class, new LatLng(latitude, 23.3)),
                ReflectionHelpers.ClassParameter.from(List.class, Collections.singletonList(LONGEST_NAME)));
        View row = list.getView(0, null, null);
        String text = ((TextView) row.findViewById(R.id.cs_list_item_station_distance)).getText().toString();
        assertTrue(text, text.matches("Спирка номер: 2696 · ~\\S.* · по желание"));
        return "Разстояние: " + text.split(" · ")[1];
    }

    private static StationEntity createStation(String number, String name) {
        return new StationEntity("", number, name, "42.62", "23.297", VehicleTypeEnum.BTT, "");
    }

    private static ClosestStationsMap openMapWithStations(String method, StationEntity... stations) {
        return openMapInLanguage("bg", method, stations);
    }

    private static ClosestStationsMap openMapInLanguage(String language, String method, StationEntity... stations) {
        Activity activity = TestSupport.createActivityWithStationsDb();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        ClosestStationsMap map = Robolectric.buildActivity(ClosestStationsMap.class).setup().get();
        map.onMapReady(FakeGoogleMap.create());

        List<ReflectionHelpers.ClassParameter<?>> parameters = new ArrayList<>();
        if ("visualizeClosestStations".equals(method)) {
            parameters.add(ReflectionHelpers.ClassParameter.from(Location.class, new Location("test")));
        }
        parameters.add(ReflectionHelpers.ClassParameter.from(List.class, Arrays.asList(stations)));
        ReflectionHelpers.callInstanceMethod(map, method,
                parameters.toArray(new ReflectionHelpers.ClassParameter<?>[0]));
        return map;
    }

    private static String getSnippet(int marker) {
        return FakeGoogleMap.MARKERS.get(marker).getSnippet();
    }

    @Test
    public void refusedLocation_isExplainedOnce() {
        shadowOf(application).denyPermissions(AppPermissions.MAP.getPermissions());
        ActivityController<ClosestStationsMap> controller = Robolectric.buildActivity(ClosestStationsMap.class).setup();
        ShadowActivity.PermissionsRequest question = shadowOf((Activity) controller.get()).getLastRequestedPermission();
        assertNotNull(question);

        refuse(controller.get(), question);
        assertEquals(Html.fromHtml(controller.get().getString(R.string.app_location_permission_error)).toString(),
                ShadowToast.getTextOfLatestToast());

        controller.recreate();
        question = shadowOf((Activity) controller.get()).getLastRequestedPermission();
        if (question != null) {
            refuse(controller.get(), question);
        }
        // One long message is shown many times
        assertEquals(1, new HashSet<>(shadowOf(application).getShownToasts()).size());
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void lastKnownLocation_isShownAtOnceOnlyIfItIsNew() {
        setLastKnownLocation(LocationManager.GPS_PROVIDER, 42.6, Duration.ofDays(1));
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, 42.7, Duration.ofMinutes(4));
        ClosestStationsMap map = openMap();
        assertEquals(42.7, getShownLatitude(map), 0);

        // An old location is shown only if there isn't another one after some seconds
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, 42.7, Duration.ofMinutes(6));
        map = openMap();
        assertNull(ReflectionHelpers.getField(map, "previousLocation"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertEquals(42.7, getShownLatitude(map), 0);
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void lastKnownLocation_isNotShownAtOnceIfItIsNotAccurate() {
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, 42.7, Duration.ofSeconds(10)).setAccuracy(1500);
        ClosestStationsMap map = openMap();

        assertNull(ReflectionHelpers.getField(map, "previousLocation"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertEquals(42.7, getShownLatitude(map), 0);
    }

    /**
     * Some devices do not give the approximate location of all providers
     */
    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class, OnlyGpsLocationManager.class})
    public void lastKnownLocation_refusedProvidersAreSkipped() {
        setLastKnownLocation(LocationManager.GPS_PROVIDER, 42.6, Duration.ofSeconds(10));

        assertEquals(42.6, getShownLatitude(openMap()), 0);
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void newLocation_movesTheMapOnlyOnce() {
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, 42.7, Duration.ofSeconds(10));
        ClosestStationsMap map = openMap();
        assertEquals(1, FakeGoogleMap.moves);

        findLocation(map, 42.71);
        assertEquals(2, FakeGoogleMap.moves);
        assertEquals(42.71, getShownLatitude(map), 0);

        // The user may look at another place already
        findLocation(map, 42.72);
        assertEquals(2, FakeGoogleMap.moves);
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void newLocation_doesNotMoveTheMapLaterIfTheUserIsAtTheSamePlace() {
        setLastKnownLocation(LocationManager.NETWORK_PROVIDER, 42.7, Duration.ofSeconds(10));
        ClosestStationsMap map = openMap();

        findLocation(map, 42.7);
        findLocation(map, 42.71);
        assertEquals(1, FakeGoogleMap.moves);
        assertEquals(42.71, getShownLatitude(map), 0);
    }

    /**
     * The device often gives first a saved location, and the real one some seconds later
     */
    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void newLocation_movesTheMapAlsoAfterASavedOne() {
        for (double saved : new double[]{42.7, 42.705}) {
            setLastKnownLocation(LocationManager.NETWORK_PROVIDER, 42.7, Duration.ofMinutes(4));
            ClosestStationsMap map = openMap();
            findLocation(map, saved, Duration.ofMinutes(3));
            int moves = FakeGoogleMap.moves;

            findLocation(map, 42.71);
            assertEquals(moves + 1, FakeGoogleMap.moves);
            assertEquals(42.71, getShownLatitude(map), 0);

            // The user may look at another place already
            findLocation(map, 42.72);
            assertEquals(moves + 1, FakeGoogleMap.moves);
        }
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void noLocation_theCenterOfSofiaIsShownWithAMessage() {
        ClosestStationsMap map = openMap();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));

        assertEquals(Constants.GLOBAL_PARAM_SOFIA_CENTER_LATITUDE, getShownLatitude(map), 0);
        assertEquals(map.getString(R.string.app_location_timeout_map_error), ShadowToast.getTextOfLatestToast());
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void noLocation_noMessageAfterTheMapIsClosed() {
        ClosestStationsMap closed = openMap();
        closed.finish();
        ActivityController<ClosestStationsMap> rotated = Robolectric.buildActivity(ClosestStationsMap.class).setup();
        rotated.get().onMapReady(FakeGoogleMap.create());
        rotated.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));

        assertNull(ReflectionHelpers.getField(closed, "previousLocation"));
        assertNull(ReflectionHelpers.getField(rotated.get(), "previousLocation"));
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void noLocation_noMessageOverAnotherScreen() {
        ActivityController<ClosestStationsMap> controller = Robolectric.buildActivity(ClosestStationsMap.class).setup();
        controller.get().onMapReady(FakeGoogleMap.create());
        controller.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));

        assertEquals(Constants.GLOBAL_PARAM_SOFIA_CENTER_LATITUDE, getShownLatitude(controller.get()), 0);
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
    public void noLocation_noMessageIfTheLocationIsOff() {
        setLocationEnabled(false);
        ClosestStationsMap map = openMap();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));

        // There is a dialog for it
        assertNotNull(map.getSupportFragmentManager().findFragmentByTag("dialogFragment"));
        assertEquals(Constants.GLOBAL_PARAM_SOFIA_CENTER_LATITUDE, getShownLatitude(map), 0);
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    @Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
            FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class, FakeLocationUpdates.class})
    public void location_isOnOnlyWhileTheMapIsVisible() {
        ActivityController<ClosestStationsMap> controller = Robolectric.buildActivity(ClosestStationsMap.class).setup();
        controller.get().onMapReady(FakeGoogleMap.create());
        assertTrue(FakeLocationUpdates.isOn);
        controller.pause();
        assertFalse(FakeLocationUpdates.isOn);

        // The map is ready after the user has left the screen
        controller = Robolectric.buildActivity(ClosestStationsMap.class).setup();
        controller.pause();
        controller.get().onMapReady(FakeGoogleMap.create());
        assertFalse(FakeLocationUpdates.isOn);
        controller.stop();
        assertFalse(FakeLocationUpdates.isOn);

        controller.restart().resume();
        assertTrue(FakeLocationUpdates.isOn);
        controller.pause();
        assertFalse(FakeLocationUpdates.isOn);
    }

    private void setLocationEnabled(boolean isEnabled) {
        ShadowLocationManager locationManager = shadowOf(application.getSystemService(LocationManager.class));
        locationManager.setProviderEnabled(LocationManager.GPS_PROVIDER, isEnabled);
        locationManager.setProviderEnabled(LocationManager.NETWORK_PROVIDER, isEnabled);
    }

    private Location setLastKnownLocation(String provider, double latitude, Duration age) {
        // The clock of the tests starts from zero
        if (SystemClock.elapsedRealtime() < Duration.ofDays(2).toMillis()) {
            ShadowSystemClock.advanceBy(Duration.ofDays(2));
        }
        Location location = new Location(provider);
        location.setLatitude(latitude);
        location.setLongitude(23.3);
        location.setTime(System.currentTimeMillis() - age.toMillis());
        location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() - age.toNanos());
        shadowOf(application.getSystemService(LocationManager.class)).setLastKnownLocation(provider, location);
        return location;
    }

    private static void findLocation(ClosestStationsMap map, double latitude) {
        findLocation(map, latitude, Duration.ZERO);
    }

    private static void findLocation(ClosestStationsMap map, double latitude, Duration age) {
        Location location = new Location("test");
        location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() - age.toNanos());
        location.setLatitude(latitude);
        location.setLongitude(23.3);
        LocationCallback callback = ReflectionHelpers.getField(map, "locationCallback");
        callback.onLocationResult(LocationResult.create(Collections.singletonList(location)));
    }

    private static ClosestStationsMap openMap() {
        ClosestStationsMap map = Robolectric.buildActivity(ClosestStationsMap.class).setup().get();
        map.onMapReady(FakeGoogleMap.create());
        shadowOf(Looper.getMainLooper()).idle();
        return map;
    }

    private static double getShownLatitude(ClosestStationsMap map) {
        Location location = ReflectionHelpers.getField(map, "previousLocation");
        assertNotNull("No location is shown", location);
        return location.getLatitude();
    }

    private void refuse(ClosestStationsMap map, ShadowActivity.PermissionsRequest question) {
        int[] answers = new int[question.requestedPermissions.length];
        Arrays.fill(answers, PackageManager.PERMISSION_DENIED);
        map.onRequestPermissionsResult(question.requestCode, question.requestedPermissions, answers);
    }

    private ClosestStationsMap openDirections() {
        ClosestStationsMap map = Robolectric.buildActivity(ClosestStationsMap.class).setup().get();
        tasks.clear();

        // The user is at one place and has selected a station at another one
        Location location = new Location("test");
        location.setLatitude(42.7);
        location.setLongitude(23.3);
        ReflectionHelpers.setField(map, "previousLocation", location);
        ReflectionHelpers.setField(map, "selectedMarkerLatLng", new LatLng(42.69, 23.34));

        shadowOf((Activity) map).clickMenuItem(R.id.action_gm_map_route);
        return map;
    }

    /**
     * Knows if the location is on
     */
    @Implements(MapUtils.class)
    public static class FakeLocationUpdates {

        static boolean isOn;

        @Implementation
        protected static void requestLocationUpdates(FusedLocationProviderClient providerClient,
                                                     LocationCallback locationCallback) {
            isOn = isOn || (providerClient != null && locationCallback != null);
        }

        @Implementation
        protected static void removeLocationUpdates(FusedLocationProviderClient providerClient,
                                                    LocationCallback locationCallback) {
            isOn = false;
        }
    }

    /**
     * Refuses the last location of the other providers
     */
    @Implements(LocationManager.class)
    public static class OnlyGpsLocationManager extends ShadowLocationManager {

        @Implementation
        @Override
        protected Location getLastKnownLocation(String provider) {
            if (!LocationManager.GPS_PROVIDER.equals(provider)) {
                throw new SecurityException("The provider is not allowed: " + provider);
            }
            return super.getLastKnownLocation(provider);
        }
    }
}
