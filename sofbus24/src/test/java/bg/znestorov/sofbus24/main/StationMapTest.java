package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;

import com.google.android.gms.maps.model.LatLng;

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
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;

import bg.znestorov.sofbus24.TestSupport;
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

    private GlobalEntity application;

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();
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

            assertEquals(Collections.singletonList("100% ПАРК (2696)"), FakeGoogleMap.TITLES);
        }
    }

    @Test
    public void percentInTheName_route() {
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.METRO1}) {
            openRoute("100% ПАРК", type).onMapReady(FakeGoogleMap.create());

            assertEquals(Collections.singletonList("100% ПАРК (2696)"), FakeGoogleMap.TITLES);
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

    private StationMap openStation(StationEntity station) {
        Intent intent = new Intent(application, StationMap.class).putExtra(Constants.BUNDLE_STATION_MAP, station);
        return Robolectric.buildActivity(StationMap.class, intent).setup().get();
    }

    private StationRouteMap openRoute(String name, VehicleTypeEnum type) {
        return Robolectric.buildActivity(StationRouteMap.class, createRouteIntent(name, type)).setup().get();
    }

    private Intent createRouteIntent(String name, VehicleTypeEnum type) {
        ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
        stations.add(new ArrayList<>(Collections.singletonList(createStation(name, type))));
        DirectionsEntity directions = new DirectionsEntity(new VehicleEntity("94", type, ""), 0,
                new ArrayList<>(Collections.singletonList("А - Б")), stations);
        return new Intent(application, StationRouteMap.class)
                .putExtra(Constants.BUNDLE_STATION_ROUTE_MAP, directions);
    }
}
