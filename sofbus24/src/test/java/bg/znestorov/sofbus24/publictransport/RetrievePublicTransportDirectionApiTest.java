package bg.znestorov.sofbus24.publictransport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.ProgressDialog;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.preference.PreferenceManager;

import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.schedule.ScheduleVehicleFragment;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the choice of a direction, after a tap on a line
 */
@RunWith(RobolectricTestRunner.class)
public class RetrievePublicTransportDirectionApiTest {

    // The background tasks wait here, until the test runs them
    private final List<Runnable> tasks = new ArrayList<>();
    private FragmentActivity activity;
    private ScheduleVehicleFragment fragment;

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(tasks::add);

        activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        fragment = ScheduleVehicleFragment.newInstance(0);
        activity.getSupportFragmentManager().beginTransaction()
                .add(fragment, "lines").commitNowAllowingStateLoss();
    }

    @Test
    public void openScreen_theDirectionsAreShown() {
        ProgressDialog progressDialog = retrieve("94");
        runTasks();

        assertFalse(progressDialog.isShowing());
        assertNotNull(fragment.getChildFragmentManager().findFragmentByTag("dialog"));
    }

    /**
     * The history can have a line that is not in the new stations anymore. The internet is not the reason
     */
    @Test
    public void missingLine_theMessageSaysThatItIsNotInTheList() {
        for (String language : new String[]{"bg", "en"}) {
            RuntimeEnvironment.setQualifiers(language);
            ProgressDialog progressDialog = retrieve("9999");
            runTasks();

            assertFalse(progressDialog.isShowing());
            assertNull(fragment.getChildFragmentManager().findFragmentByTag("dialog"));
            assertEquals("bg".equals(language) ? "Автобус 9999 не е в текущия списък с линии."
                    : "Bus 9999 is not in the current list of lines.", ShadowToast.getTextOfLatestToast());
        }
    }

    /**
     * The old versions saved a copy of each line, now it is not written
     */
    @Test
    public void openLine_noCopyIsSaved() {
        getDirections(VehicleTypeEnum.BUS, "204");
        assertFalse(activity.getDatabasePath("schedule.db").exists());
    }

    @Test
    public void closedScreen_theResultIsIgnored() {
        for (String line : new String[]{"94", "no such line"}) {
            ProgressDialog progressDialog = retrieve(line);
            if (fragment.isAdded()) {
                activity.getSupportFragmentManager().beginTransaction()
                        .remove(fragment).commitNowAllowingStateLoss();
            }
            runTasks();

            assertFalse(progressDialog.isShowing());
            assertNull(ShadowToast.getLatestToast());
        }
    }

    /**
     * Each line shows all of its stations, and never two times the same route
     */
    @Test
    public void allLines_haveAllStationsAndNoRouteTwice() {
        StringBuilder errors = new StringBuilder();
        int lines = 0;
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(
                activity.getDatabasePath("sofbus24.db").getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = database.rawQuery("SELECT PK_VEHI_ID, VEHI_TYPE, VEHI_NUMBER FROM SOF_VEHI", null)) {
            while (cursor.moveToNext()) {
                VehicleTypeEnum type = VehicleTypeEnum.valueOf(cursor.getString(1));
                DirectionsEntity directions = getDirections(type, cursor.getString(2));
                List<ArrayList<StationEntity>> tabs = directions.getDirectionsList();

                Set<String> shown = new TreeSet<>();
                Set<String> routes = new HashSet<>();
                for (ArrayList<StationEntity> tab : tabs) {
                    StringBuilder route = new StringBuilder();
                    for (StationEntity station : tab) {
                        shown.add(station.getNumber());
                        route.append(station.getNumber()).append(',');
                    }
                    routes.add(route.toString());
                }

                Set<String> expected = new TreeSet<>();
                try (Cursor stations = database.rawQuery("SELECT DISTINCT STAT_NUMBER FROM SOF_VEST JOIN SOF_STAT"
                        + " ON PK_STAT_ID = FK_VEST_STAT_ID WHERE FK_VEST_VEHI_ID = " + cursor.getInt(0), null)) {
                    while (stations.moveToNext()) {
                        expected.add(new DecimalFormat("0000").format(stations.getInt(0)));
                    }
                }

                lines++;
                if (!expected.equals(shown) || routes.size() != tabs.size() || routes.contains("")
                        || directions.getDirectionsNames().size() != tabs.size()) {
                    errors.append(type).append(' ').append(cursor.getString(2)).append(": ").append(shown.size())
                            .append(" of ").append(expected.size()).append(" stations in ").append(tabs.size())
                            .append(" tabs\n");
                }
            }
        }

        assertEquals("", errors.toString());
        assertEquals(TestSupport.count(activity, "SOF_VEHI"), lines);
    }

    @Test
    public void linesWithOtherRoutes_haveATabForEachOne() {
        assertEquals(6, getDirections(VehicleTypeEnum.TRAM, "22").getDirectionsNames().size());
        assertEquals(3, getDirections(VehicleTypeEnum.TRAM, "21").getDirectionsNames().size());
        assertEquals(2, getDirections(VehicleTypeEnum.BUS, "61").getDirectionsNames().size());
        assertEquals(1, getDirections(VehicleTypeEnum.BUS, "802").getDirectionsNames().size());
    }

    @Test
    public void normalLine_hasTheTwoDirections() {
        assertEquals(Arrays.asList("Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2", "Ж.К. ДРУЖБА-2 - Ж.К. ГОЦЕ ДЕЛЧЕВ"),
                getDirections(VehicleTypeEnum.BUS, "204").getDirectionsNames());
    }

    /**
     * From the arrivals the line has only its last stop as a direction, so the whole line is taken from the
     * database, also when its number has letters
     */
    @Test
    public void allLinesFromTheArrivals_haveTheirOwnDirection() {
        for (String language : new String[]{"bg", "en"}) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            VehiclesDataSource vehicles = new VehiclesDataSource(activity);
            vehicles.open();
            List<VehicleEntity> lines = vehicles.getAllVehicles();
            vehicles.close();
            assertEquals(TestSupport.count(activity, "SOF_VEHI"), lines.size());

            for (VehicleEntity line : lines) {
                VehicleEntity arrival = new VehicleEntity(line.getNumber(), line.getType(), "⮕ ТЕСТ");
                DirectionsEntity directions = new RetrievePublicTransportDirectionApi(activity, fragment, null,
                        arrival, "1287").doInBackground();

                String name = language + " " + line.getType() + " " + line.getNumber();
                assertEquals(name, line.getDirection(), directions.getVehicle().getDirection());
                assertEquals(name, line.getOriginalDirection(), directions.getVehicle().getOriginalDirection());
                assertEquals(name, line.getSkgtExtId(), directions.getVehicle().getSkgtExtId());
                assertEquals(name, "1287", directions.getCurrentStation());
            }
        }
    }

    private DirectionsEntity getDirections(VehicleTypeEnum type, String line) {
        return new RetrievePublicTransportDirectionApi(activity, fragment, null,
                new VehicleEntity(line, type, "")).doInBackground();
    }

    private ProgressDialog retrieve(String line) {
        ProgressDialog progressDialog = new ProgressDialog(activity);
        new RetrievePublicTransportDirectionApi(activity, fragment, progressDialog,
                new VehicleEntity(line, VehicleTypeEnum.BUS, "")).execute();
        return progressDialog;
    }

    private void runTasks() {
        for (Runnable task : new ArrayList<>(tasks)) {
            task.run();
        }
        tasks.clear();
        shadowOf(Looper.getMainLooper()).idle();
    }
}
