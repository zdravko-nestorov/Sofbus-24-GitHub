package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ProgressDialog;
import android.location.Location;
import android.preference.PreferenceManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.content.Intent;
import android.os.Looper;

import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;

import androidx.fragment.app.FragmentActivity;
import com.google.android.gms.maps.OnMapReadyCallback;
import org.robolectric.android.controller.ActivityController;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.MetroStationEntity;
import bg.znestorov.sofbus24.entity.PublicTransportStationEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the map of one stop and with the map of a route
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = {FakeGoogleMap.class, FakeGoogleMap.FakeMarker.class, FakeGoogleMap.FakeUiSettings.class,
        FakeGoogleMap.FakeIcons.class, FakeGoogleMap.FakeCamera.class})
public class StationMapTest {

    // The longest name in the database with the stops, it is only on request
    private static final String ON_REQUEST_NAME = "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ";
    private static final String SHORT_NAME = "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР";
    private static final String NO_DISTANCE = "Разстояние: ∞ (изчислява се\u2026)";

    private GlobalEntity application;
    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setServicesAvailable(true);
        application.setGoogleStreetViewAvailable(true);
        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
    }

    @Test
    public void streetView_isOpened() {
        StationMap map = openStation(new PublicTransportStationEntity(createStation("ПАРК", VehicleTypeEnum.BUS)));
        map.onMapReady(FakeGoogleMap.create());

        shadowOf((Activity) map).clickMenuItem(R.id.action_sm_google_street_view);

        assertEquals("google.streetview:cbll=42.62,23.297",
                shadowOf((Activity) map).getNextStartedActivity().getDataString());
    }

    @Test
    public void streetView_noApplicationForIt() {
        StationMap map = openStation(new PublicTransportStationEntity(createStation("ПАРК", VehicleTypeEnum.BUS)));
        map.onMapReady(FakeGoogleMap.create());

        shadowOf(application).checkActivities(true);
        shadowOf((Activity) map).clickMenuItem(R.id.action_sm_google_street_view);
        shadowOf(Looper.getMainLooper()).idle();

        assertNull(shadowOf((Activity) map).getNextStartedActivity());
        assertFalse(map.isFinishing());
        assertNotNull(map.getSupportFragmentManager().findFragmentByTag("GooglePlayServicesErrorDialog"));
    }

    @Test
    public void streetView_beforeTheMapIsReady() {
        StationMap map = openStation(new PublicTransportStationEntity(createStation("ПАРК", VehicleTypeEnum.BUS)));

        shadowOf((Activity) map).clickMenuItem(R.id.action_sm_google_street_view);

        // The same as the other rows of the menu, when there is no map
        assertTrue(map.isFinishing());
        assertEquals(StationMap.class.getName(),
                shadowOf((Activity) map).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void streetViewOfARoute_noApplicationForIt() {
        StationRouteMap map = openRoute("ПАРК", VehicleTypeEnum.BUS);
        map.onMapReady(FakeGoogleMap.create());
        ReflectionHelpers.setField(map, "currentMarkerLatLng",
                new LatLng(42.62, 23.297));

        shadowOf(application).checkActivities(true);
        shadowOf((Activity) map).clickMenuItem(R.id.action_sm_google_street_view);
        shadowOf(Looper.getMainLooper()).idle();

        assertNull(shadowOf((Activity) map).getNextStartedActivity());
        assertNotNull(map.getSupportFragmentManager().findFragmentByTag("GooglePlayServicesErrorDialog"));
    }

    @Test
    public void percentInTheName_oneStation() {
        StationEntity[] stations = {
                new MetroStationEntity(createStation("100% ПАРК", VehicleTypeEnum.METRO1)),
                new PublicTransportStationEntity(createStation("100% ПАРК", VehicleTypeEnum.BUS)),
                new VirtualBoardsStationEntity(createStation("100% ПАРК", VehicleTypeEnum.BTT),
                        new Date(0), new Date(0), new ArrayList<>())};
        for (StationEntity station : stations) {
            openStation(station).onMapReady(FakeGoogleMap.create());

            String number = station instanceof MetroStationEntity ? "Метростанция номер: 2696"
                    : "Спирка номер: 2696";
            assertMarker("100% ПАРК", number + "\n" + NO_DISTANCE);
        }
    }

    @Test
    public void percentInTheName_route() {
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.METRO1}) {
            openRoute("100% ПАРК", type).onMapReady(FakeGoogleMap.create());

            String number = type == VehicleTypeEnum.METRO1 ? "Метростанция номер: 2696" : "Спирка номер: 2696";
            assertMarker("100% ПАРК", number + "\n" + NO_DISTANCE);
        }
    }

    @Test
    public void onRequest_oneStation() {
        for (StationEntity station : createStations(ON_REQUEST_NAME, VehicleTypeEnum.BTT)) {
            StationMap map = openStation(station);
            map.onMapReady(FakeGoogleMap.create());

            assertMarker(SHORT_NAME, "Спирка номер: 2696 · по желание\n" + NO_DISTANCE);
            assertEquals(SHORT_NAME, map.getActionBar().getSubtitle());
            // The station keeps the whole name
            assertEquals(ON_REQUEST_NAME, station.getName());
        }
    }

    @Test
    public void onRequest_oneStationWithTheDistance() {
        StationEntity station = new PublicTransportStationEntity(createStation(ON_REQUEST_NAME,
                VehicleTypeEnum.BUS));
        StationMap map = openStation(station);
        map.onMapReady(FakeGoogleMap.create());
        Location location = new Location("test");
        location.setLatitude(42.63);
        location.setLongitude(23.297);

        FakeGoogleMap.MARKERS.clear();
        ReflectionHelpers.callInstanceMethod(map, "initializeMap",
                ClassParameter.from(StationEntity.class, station), ClassParameter.from(Location.class, location));

        String snippet = FakeGoogleMap.MARKERS.get(0).getSnippet();
        assertTrue(snippet, snippet.matches("Спирка номер: 2696 · по желание\nРазстояние: ~.+"));
    }

    @Test
    public void onRequest_englishApplication() {
        PreferenceManager.getDefaultSharedPreferences(application).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        StationEntity station = new PublicTransportStationEntity(stations.getStation("2696"));
        stations.close();

        openStation(station).onMapReady(FakeGoogleMap.create());

        assertMarker("RAZKLONA ZA DRAGALEVSKI MANASTIR",
                "Stop number: 2696 · on request\nDistance: ∞ (calculating\u2026)");
    }

    /**
     * A favourite can have a name that the user wrote
     */
    @Test
    public void nameOfTheUser_isShownAsItIsWritten() {
        for (StationEntity station : createStations("МОЯТА - ПО ЖЕЛАНИЕ", VehicleTypeEnum.BTT)) {
            openStation(station).onMapReady(FakeGoogleMap.create());

            assertMarker("МОЯТА - ПО ЖЕЛАНИЕ", "Спирка номер: 2696\n" + NO_DISTANCE);
        }
    }

    @Test
    public void onRequest_route() {
        StationRouteMap map = openRoute(ON_REQUEST_NAME, VehicleTypeEnum.BUS);
        map.onMapReady(FakeGoogleMap.create());

        assertMarker(SHORT_NAME, "Спирка номер: 2696 · по желание\n" + NO_DISTANCE);
    }

    @Test
    public void route_aTapOnAMarkerIsForItsStop() {
        openRoute(ON_REQUEST_NAME, VehicleTypeEnum.BUS).onMapReady(FakeGoogleMap.create());
        Marker marker = FakeGoogleMap.MARKERS.get(0);

        FakeGoogleMap.infoWindowClickListener.onInfoWindowClick(marker);
        shadowOf(Looper.getMainLooper()).idle();

        assertLoading(ON_REQUEST_NAME + " (2696)");
    }

    @Test
    public void metroRoute_aTapOnAMarkerIsForItsStop() {
        openRoute("СЛИВНИЦА", "100001", VehicleTypeEnum.METRO1).onMapReady(FakeGoogleMap.create());
        assertMarker("СЛИВНИЦА", "Метростанция номер: 100001\n" + NO_DISTANCE);
        Marker marker = FakeGoogleMap.MARKERS.get(0);

        FakeGoogleMap.infoWindowClickListener.onInfoWindowClick(marker);
        shadowOf(Looper.getMainLooper()).idle();

        assertLoading("СЛИВНИЦА (100001)");
    }

    /**
     * The tapped marker is the one for the directions and Street View
     */
    @Test
    public void route_theTappedMarkerIsRemembered() {
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.METRO1}) {
            StationRouteMap map = openRoute(ON_REQUEST_NAME, type);
            map.onMapReady(FakeGoogleMap.create());

            ReflectionHelpers.<com.google.android.gms.maps.GoogleMap.OnMarkerClickListener>getField(map,
                    "onMarkerClickListener").onMarkerClick(FakeGoogleMap.MARKERS.get(0));

            assertEquals(new LatLng(42.6199401895, 23.2973613422),
                    ReflectionHelpers.getField(map, "currentMarkerLatLng"));
        }
    }

    /**
     * Each location draws the markers again, also after the arrivals of a stop are closed. The user may look at
     * another part of the map then.
     */
    @Test
    public void route_theLocationDoesNotMoveTheMap() {
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.METRO1}) {
            StationRouteMap map = openRoute("ПАРК", type);
            map.onMapReady(FakeGoogleMap.create());
            assertEquals(1, FakeGoogleMap.cameraMoves);

            ReflectionHelpers.callInstanceMethod(map, "initializeMap",
                    ReflectionHelpers.ClassParameter.from(VehicleTypeEnum.class, type),
                    ReflectionHelpers.ClassParameter.from(android.location.Location.class,
                            new android.location.Location("test")));
            assertEquals(1, FakeGoogleMap.cameraMoves);
        }
    }

    /**
     * The map can be ready after the user has left the screen
     */
    @Test
    @Config(shadows = ClosestStationsMapTest.FakeLocationUpdates.class)
    public void location_isOnOnlyWhileTheMapIsVisible() {
        assertLocationIsOnOnlyWhileVisible(StationMap.class, new Intent(application, StationMap.class)
                .putExtra(Constants.BUNDLE_STATION_MAP,
                        new PublicTransportStationEntity(createStation("ПАРК", VehicleTypeEnum.BUS))));
        assertLocationIsOnOnlyWhileVisible(StationRouteMap.class, createRouteIntent("ПАРК", VehicleTypeEnum.BUS));
    }

    private static <T extends FragmentActivity & OnMapReadyCallback> void assertLocationIsOnOnlyWhileVisible(
            Class<T> screen, Intent intent) {
        ActivityController<T> controller = Robolectric.buildActivity(screen, intent).setup();
        controller.pause();
        controller.get().onMapReady(FakeGoogleMap.create());
        assertFalse(ClosestStationsMapTest.FakeLocationUpdates.isOn);

        controller.stop().restart().resume();
        assertTrue(ClosestStationsMapTest.FakeLocationUpdates.isOn);
        controller.pause();
        assertFalse(ClosestStationsMapTest.FakeLocationUpdates.isOn);
    }

    private static StationEntity createStation(String name, VehicleTypeEnum type) {
        return new StationEntity("2220", "2696", name, "42.62", "23.297", type, "");
    }

    /**
     * The classes that the map of one stop gets from the screens
     */
    private static StationEntity[] createStations(String name, VehicleTypeEnum type) {
        return new StationEntity[]{new PublicTransportStationEntity(createStation(name, type)),
                new VirtualBoardsStationEntity(createStation(name, type), new Date(0), new Date(0),
                        new ArrayList<>())};
    }

    private static void assertMarker(String title, String snippet) {
        assertEquals(1, FakeGoogleMap.MARKERS.size());
        assertEquals(title, FakeGoogleMap.MARKERS.get(0).getTitle());
        assertEquals(snippet, FakeGoogleMap.MARKERS.get(0).getSnippet());
    }

    private static void assertLoading(String caption) {
        ProgressDialog dialog = (ProgressDialog) ShadowDialog.getLatestDialog();
        String message = ((TextView) dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(message, message.contains(caption));
    }

    private StationMap openStation(StationEntity station) {
        Intent intent = new Intent(application, StationMap.class).putExtra(Constants.BUNDLE_STATION_MAP, station);
        return Robolectric.buildActivity(StationMap.class, intent).setup().get();
    }

    /**
     * The end of a long last stop is visible on a narrow phone, after the arrow
     */
    @Test
    @Config(qualifiers = "bg-w320dp-h568dp-port-xhdpi", fontScale = 1.3f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void longLastStopOfTheRoute_theMiddleIsLeftOut() {
        StationRouteMap map = openRoute("ПАРК", VehicleTypeEnum.BUS);
        map.onMapReady(FakeGoogleMap.create());
        TextView subtitle = map.getWindow().getDecorView().findViewById(
                map.getResources().getIdentifier("action_bar_subtitle", "id", "android"));
        assertTrue(subtitle.getText().toString(), subtitle.getText().toString().startsWith("\u2b95 "));

        subtitle.setText("\u2b95 МЕТРОСТАНЦИЯ ХАДЖИ ДИМИТЪР");
        subtitle.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        subtitle.layout(0, 0, 300, subtitle.getMeasuredHeight());
        String shown = subtitle.getLayout().getText().toString().replace("\ufeff", "");
        assertTrue(shown, shown.contains("\u2026") && shown.endsWith("ИТЪР") && shown.startsWith("\u2b95 "));
    }

    private StationRouteMap openRoute(String name, String number, VehicleTypeEnum type) {
        return Robolectric.buildActivity(StationRouteMap.class, createRouteIntent(
                new StationEntity("", number, name, "42.62", "23.297", type, ""), type)).setup().get();
    }

    private StationRouteMap openRoute(String name, VehicleTypeEnum type) {
        return Robolectric.buildActivity(StationRouteMap.class, createRouteIntent(name, type)).setup().get();
    }

    private Intent createRouteIntent(String name, VehicleTypeEnum type) {
        return createRouteIntent(createStation(name, type), type);
    }

    private Intent createRouteIntent(StationEntity station, VehicleTypeEnum type) {
        ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
        stations.add(new ArrayList<>(Collections.singletonList(station)));
        DirectionsEntity directions = new DirectionsEntity(new VehicleEntity("94", type, ""), 0,
                new ArrayList<>(Collections.singletonList("А - Б")), stations);
        return new Intent(application, StationRouteMap.class)
                .putExtra(Constants.BUNDLE_STATION_ROUTE_MAP, directions);
    }

    /**
     * The database with all stations can not be opened, for example when there is no free space for it
     */
    @Test
    public void noStationsDatabase_theMapIsShown() {
        assertTrue(activity.deleteDatabase("sofbus24.db"));
        assertTrue(activity.getDatabasePath("sofbus24.db").mkdir());

        for (StationEntity station : createStations("ПАРК", VehicleTypeEnum.BUS)) {
            openStation(station).onMapReady(FakeGoogleMap.create());

            assertMarker("ПАРК", "Спирка номер: 2696\n" + NO_DISTANCE);
        }
    }

    /**
     * The window of Google has one row under the name and cuts its end
     */
    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void normalFont_theWindowShowsTheWholeText() {
        assertWholeWindows();
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 2f)
    public void largestFont_theWindowShowsTheWholeText() {
        assertWholeWindows();
    }

    private void assertWholeWindows() {
        String[] rows = {SHORT_NAME, "Спирка номер: 2696 · по желание", NO_DISTANCE};
        for (StationEntity station : createStations(ON_REQUEST_NAME, VehicleTypeEnum.BUS)) {
            openStation(station).onMapReady(FakeGoogleMap.create());
            assertWholeWindow(rows);
        }
        openRoute(ON_REQUEST_NAME, VehicleTypeEnum.BUS).onMapReady(FakeGoogleMap.create());
        assertWholeWindow(rows);
        openRoute("СЛИВНИЦА", "100001", VehicleTypeEnum.METRO1).onMapReady(FakeGoogleMap.create());
        assertWholeWindow("СЛИВНИЦА", "Метростанция номер: 100001", NO_DISTANCE);
    }

    /**
     * A small phone in landscape: over the marker, which is in the middle, there are about 86 dp, and the
     * frame of Google takes 15 of them
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "bg-w640dp-h360dp-land-xhdpi", fontScale = 2f)
    public void largestFontOnALowScreen_theWindowIsNotHigherThanTheMap() {
        StationMap map = openStation(createStations(ON_REQUEST_NAME, VehicleTypeEnum.BUS)[0]);
        map.onMapReady(FakeGoogleMap.create());
        setBars(map, 72, 20);

        ViewGroup window = (ViewGroup) FakeGoogleMap.infoWindowAdapter.getInfoContents(FakeGoogleMap.MARKERS.get(0));
        window.measure(0, 0);
        assertTrue("" + window.getMeasuredHeight(), window.getMeasuredHeight() <= 71 * 2);
        assertTrue(((TextView) window.getChildAt(0)).getTextSize() >= 14 * 2);
        // Only the map of the closest stops can be without the distance
        assertEquals(3, window.getChildCount());
    }

    /**
     * The sizes and the colours are measured in a picture of the window of Google
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void normalFont_theWindowLooksLikeTheOneOfGoogle() {
        openStation(createStations("ПАРК", VehicleTypeEnum.BUS)[0]).onMapReady(FakeGoogleMap.create());
        ViewGroup window = (ViewGroup) FakeGoogleMap.infoWindowAdapter.getInfoContents(FakeGoogleMap.MARKERS.get(0));

        for (int i = 0; i < window.getChildCount(); i++) {
            TextView row = (TextView) window.getChildAt(i);
            assertEquals(14 * activity.getResources().getDisplayMetrics().scaledDensity, row.getTextSize(), 0);
            assertEquals(i == 0 ? 0xFF000000 : 0xFF444444, row.getCurrentTextColor());
            assertEquals(i == 0, row.getTypeface() != null && row.getTypeface().isBold());
            assertEquals(Gravity.CENTER_HORIZONTAL, row.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK);
        }
    }

    /**
     * All bars over and under the map, as they are on a phone. Robolectric has only the action bar
     */
    static void setBars(Activity map, int top, int bottom) {
        float density = map.getResources().getDisplayMetrics().density;
        map.findViewById(android.R.id.content).setPadding(0, (int) (top * density), 0, (int) (bottom * density));
    }

    static void assertWholeWindow(String... texts) {
        assertNotNull(FakeGoogleMap.infoWindowAdapter);
        assertNull(FakeGoogleMap.infoWindowAdapter.getInfoWindow(FakeGoogleMap.MARKERS.get(0)));
        ViewGroup window = (ViewGroup) FakeGoogleMap.infoWindowAdapter.getInfoContents(FakeGoogleMap.MARKERS.get(0));
        window.measure(0, 0);
        window.layout(0, 0, window.getMeasuredWidth(), window.getMeasuredHeight());

        int screenWidth = window.getResources().getDisplayMetrics().widthPixels;
        assertTrue("" + window.getWidth(), window.getWidth() <= screenWidth * 0.8);
        assertEquals(texts.length, window.getChildCount());
        for (int i = 0; i < texts.length; i++) {
            TextView row = (TextView) window.getChildAt(i);
            assertEquals(texts[i], row.getText().toString());
            int last = row.getLineCount() - 1;
            assertEquals(texts[i].length(), row.getLayout().getLineEnd(last));
            assertEquals(0, row.getLayout().getEllipsisCount(last));
            assertTrue(row.getLayout().getHeight() <= row.getHeight());
        }
    }
}
