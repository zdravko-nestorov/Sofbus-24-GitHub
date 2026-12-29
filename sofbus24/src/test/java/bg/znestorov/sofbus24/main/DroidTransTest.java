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
import android.location.Location;
import android.location.LocationManager;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.DroidTransDataSource;
import bg.znestorov.sofbus24.databases.Sofbus24SQLite;
import bg.znestorov.sofbus24.droidtrans.DroidTransLoadInfo;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.utils.Constants;

import kankan.wheel.widget.WheelView;

/**
 * Tests with the screen for the vehicles
 */
@RunWith(RobolectricTestRunner.class)
public class DroidTransTest {

    private static final int[] WHEELS = {R.id.droidtrans_vehicle_types, R.id.droidtrans_vehicle_numbers,
            R.id.droidtrans_directions, R.id.droidtrans_stations};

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

    /**
     * A folder in the place of the database can not be opened
     */
    @Test
    public void damagedData_isExplainedAndClosesTheScreen() {
        assertTrue(application.deleteDatabase(Sofbus24SQLite.DB_NAME));
        assertTrue(application.getDatabasePath(Sofbus24SQLite.DB_NAME).mkdir());
        DroidTransLoadInfo.clearInstance();

        for (boolean isHomeScreen : new boolean[]{true, false}) {
            ShadowToast.reset();
            Intent intent = new Intent(application, DroidTrans.class)
                    .putExtra(DroidTrans.BUNDLE_IS_DROID_TRANS_HOME_SCREEN, isHomeScreen);
            DroidTrans droidTrans = Robolectric.buildActivity(DroidTrans.class, intent).create().get();

            assertTrue(droidTrans.isFinishing());
            assertEquals(droidTrans.getString(R.string.droid_trans_no_info), ShadowToast.getTextOfLatestToast());
        }
    }

    /**
     * The wheel with the stops of bus 66 has the name without the ending, the number stays
     */
    @Test
    public void onRequest_theWheelHasTheShortName() {
        DroidTrans droidTrans = openDroidTrans();
        DroidTransDataSource dataSource = new DroidTransDataSource(droidTrans);
        dataSource.open();
        List<StationEntity> stations = dataSource.getVehicleStations(VehicleTypeEnum.BUS, "66", 1);
        dataSource.close();
        ReflectionHelpers.setField(droidTrans, "vehicleStations", stations);

        String[] names = ReflectionHelpers.callInstanceMethod(droidTrans, "getStationsNameArray");

        assertTrue(Arrays.toString(names),
                Arrays.asList(names).contains("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР (2696)"));
        assertFalse(Arrays.toString(names), Arrays.toString(names).contains("ПО ЖЕЛАНИЕ ("));
        assertEquals(stations.size(), new HashSet<>(Arrays.asList(names)).size());
        // The stations of the line keep the whole name
        for (StationEntity station : stations) {
            if ("2696".equals(station.getNumber())) {
                assertEquals("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ", station.getName());
            }
        }
    }

    @Test
    public void rotation_keepsTheChosenLine() {
        assertChoiceIsKept(new LatLng(42.69, 23.34));
    }

    @Test
    public void rotationWithoutLocation_keepsTheChosenLine() {
        assertChoiceIsKept(null);
    }

    @Test
    public void rotationWithoutChoice_keepsTheClosestLine() {
        ActivityController<DroidTrans> controller = createDroidTrans(new LatLng(42.69, 23.34));
        List<Integer> closest = getChoice(controller.get());

        controller.recreate();

        assertEquals(closest, getChoice(controller.get()));
    }

    @Test
    public void refresh_choosesTheClosestLineAgain() {
        Location location = new Location("");
        location.setLatitude(42.69);
        location.setLongitude(23.34);
        ActivityController<DroidTrans> controller = createDroidTrans(new LatLng(42.69, 23.34));
        List<Integer> closest = getChoice(controller.get());

        chooseTram(controller.get());
        controller.get().refreshDroidTransActivity(location);
        assertEquals(closest, getChoice(controller.get()));

        chooseTram(controller.get());
        controller.recreate();
        controller.get().refreshDroidTransActivity(location);
        assertEquals(closest, getChoice(controller.get()));
    }

    /**
     * The first route of bus 61 is not shown, because the third one has all of its stations
     */
    @Test
    public void closestStation_isOnTheWheelsAlsoForARouteThatIsNotShown() {
        assertClosestStation("0268", new LatLng(42.6794921396, 23.3037295677));
        assertClosestStation("0290", new LatLng(42.6726206184, 23.2937000861));
    }

    private void assertClosestStation(String number, LatLng location) {
        DroidTrans droidTrans = createDroidTrans(location).get();
        List<Integer> choice = getChoice(droidTrans);

        DroidTransDataSource dataSource = new DroidTransDataSource(droidTrans);
        dataSource.open();
        assertEquals("61", dataSource.getVehicleNumbers(VehicleTypeEnum.BUS).get(choice.get(1)));
        assertEquals(number, dataSource.getVehicleStations(VehicleTypeEnum.BUS, "61",
                dataSource.getVehicleRoutes(VehicleTypeEnum.BUS, "61").get(choice.get(2))).get(choice.get(3)).getNumber());
        dataSource.close();
    }

    private void assertChoiceIsKept(LatLng location) {
        ActivityController<DroidTrans> controller = createDroidTrans(location);
        List<Integer> choice = chooseTram(controller.get());

        controller.recreate();

        assertEquals(choice, getChoice(controller.get()));
    }

    /**
     * Choose the fourth tram, its second direction and the sixth station
     */
    private static List<Integer> chooseTram(DroidTrans droidTrans) {
        List<Integer> choice = Arrays.asList(2, 3, 1, 5);
        for (int i = 0; i < WHEELS.length; i++) {
            ((WheelView) droidTrans.findViewById(WHEELS[i])).setCurrentItem(choice.get(i));
        }
        assertEquals(choice, getChoice(droidTrans));
        return choice;
    }

    private static List<Integer> getChoice(DroidTrans droidTrans) {
        List<Integer> choice = new ArrayList<>();
        for (int wheel : WHEELS) {
            choice.add(((WheelView) droidTrans.findViewById(wheel)).getCurrentItem());
        }
        return choice;
    }

    private DroidTrans openDroidTrans() {
        return createDroidTrans(new LatLng(42.69, 23.34)).get();
    }

    private ActivityController<DroidTrans> createDroidTrans(LatLng location) {
        Intent intent = new Intent(application, DroidTrans.class)
                .putExtra(Constants.BUNDLE_DROID_TRANS, location);
        return Robolectric.buildActivity(DroidTrans.class, intent).setup();
    }

    private void answer(DroidTrans droidTrans, int answer) {
        ShadowActivity.PermissionsRequest question = shadowOf((Activity) droidTrans).getLastRequestedPermission();
        assertNotNull("The location is not asked for", question);
        int[] answers = new int[question.requestedPermissions.length];
        Arrays.fill(answers, answer);
        droidTrans.onRequestPermissionsResult(question.requestCode, question.requestedPermissions, answers);
    }
}
