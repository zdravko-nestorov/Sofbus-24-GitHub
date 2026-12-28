package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Looper;
import android.text.Html;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.permissions.AppPermissions;

/**
 * Tests with the map of the closest stations
 */
@RunWith(RobolectricTestRunner.class)
public class ClosestStationsMapTest {

    // The background tasks wait here and are not run
    private final List<Runnable> tasks = new ArrayList<>();
    private Application application;

    @Before
    public void setUp() {
        application = RuntimeEnvironment.getApplication();
        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());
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
}
