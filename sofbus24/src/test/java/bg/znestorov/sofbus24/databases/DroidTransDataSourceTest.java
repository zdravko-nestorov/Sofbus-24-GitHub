package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.LanguageChange;

/**
 * Tests with the stations database that is bundled in the application
 */
@RunWith(RobolectricTestRunner.class)
public class DroidTransDataSourceTest {

    private Activity activity;
    private DroidTransDataSource droidTrans;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        droidTrans = new DroidTransDataSource(activity);
        droidTrans.open();
    }

    @After
    public void tearDown() {
        droidTrans.close();
    }

    @Test
    public void vehicleTypes() {
        assertEquals(Arrays.asList(VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.TRAM, VehicleTypeEnum.METRO), droidTrans.getVehicleTypes());
    }

    @Test
    public void vehicleNumbers() {
        assertEquals(TestSupport.count(activity, "SOF_VEHI WHERE VEHI_TYPE = 'BUS'"),
                droidTrans.getVehicleNumbers(VehicleTypeEnum.BUS).size());
        assertEquals(Arrays.asList("1", "2", "3", "4", "5", "6", "7", "8", "9", "11"),
                droidTrans.getVehicleNumbers(VehicleTypeEnum.TROLLEY));
        assertEquals(Arrays.asList("M1", "M2", "M3", "M4"),
                droidTrans.getVehicleNumbers(VehicleTypeEnum.METRO));
    }

    @Test
    public void vehicleNumbersPosition() {
        assertEquals(0, droidTrans.getVehicleNumbersPosition(VehicleTypeEnum.TROLLEY, "1"));
        assertEquals(9, droidTrans.getVehicleNumbersPosition(VehicleTypeEnum.TROLLEY, "11"));
        assertEquals(2, droidTrans.getVehicleNumbersPosition(VehicleTypeEnum.METRO, "M3"));
    }

    @Test
    public void directions_bothWays() {
        assertEquals(Arrays.asList("Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2", "Ж.К. ДРУЖБА-2 - Ж.К. ГОЦЕ ДЕЛЧЕВ"),
                droidTrans.getVehicleDirections(VehicleTypeEnum.BUS, "204"));
    }

    @Test
    public void directions_areInCapitalLetters() {
        assertEquals(Arrays.asList("ПЛ. СТОЧНА ГАРА - Ж.К. БОРОВО", "Ж.К. БОРОВО - ПЛ. СТОЧНА ГАРА"),
                droidTrans.getVehicleDirections(VehicleTypeEnum.TROLLEY, "9"));
    }

    @Test
    public void directions_lineNotInTheDatabase() {
        assertTrue(droidTrans.getVehicleDirections(VehicleTypeEnum.BUS, "999").isEmpty());
    }

    @Test
    public void directions_separatorInsideTheNameOfAStop() {
        String line = "(SELECT PK_VEHI_ID FROM SOF_VEHI WHERE VEHI_TYPE = 'BUS' AND VEHI_NUMBER = '83')";
        TestSupport.execute(activity, "UPDATE SOF_VEHI SET VEHI_DIRECTION = 'ЗООПАРКА - СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА'"
                + " WHERE PK_VEHI_ID = " + line);
        TestSupport.execute(activity, "UPDATE SOF_VEST SET VEST_SKGT_NAME = 'СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА - ЗООПАРКА'"
                + " WHERE VEST_DIRECTION = 2 AND FK_VEST_VEHI_ID = " + line);

        assertEquals(Arrays.asList("ЗООПАРКА - СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА",
                "СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА - ЗООПАРКА"),
                droidTrans.getVehicleDirections(VehicleTypeEnum.BUS, "83"));
    }

    /**
     * The opposite direction can end on another stop, so its name is the one from the database
     */
    @Test
    public void directions_nameOfTheOppositeOne() {
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY, VehicleTypeEnum.TRAM}) {
            for (String number : droidTrans.getVehicleNumbers(type)) {
                int position = droidTrans.getVehicleRoutes(type, number).indexOf(2);
                if (position != -1) {
                    String name = TestSupport.query(activity, "SELECT VEST_SKGT_NAME FROM SOF_VEST JOIN SOF_VEHI"
                            + " ON PK_VEHI_ID = FK_VEST_VEHI_ID WHERE VEST_DIRECTION = 2 AND VEHI_TYPE = '" + type
                            + "' AND VEHI_NUMBER = '" + number + "'").get(0).toUpperCase(new Locale("bg"));
                    // Two routes of a line can have the same name and the same first stop
                    assertEquals(type + " " + number, name.replaceAll(" +", " "),
                            droidTrans.getVehicleDirections(type, number).get(position).replaceAll(" \\(\\d+ спирки\\)$", ""));
                }
            }
        }
    }

    @Test
    public void directions_sameNameHasTheNumberOfTheFirstStop() {
        // Make a third route of the line, which starts from another stop
        String line = "(SELECT PK_VEHI_ID FROM SOF_VEHI WHERE VEHI_TYPE = 'BUS' AND VEHI_NUMBER = '204')";
        TestSupport.execute(activity, "DELETE FROM SOF_VEST WHERE VEST_DIRECTION > 2 AND FK_VEST_VEHI_ID = " + line);
        TestSupport.execute(activity, "INSERT INTO SOF_VEST (FK_VEST_VEHI_ID, FK_VEST_STAT_ID, VEST_DIRECTION,"
                + " VEST_SKGT_ROUTE_ID, VEST_SKGT_LINE_ID, VEST_SKGT_NAME, VEST_SKGT_ROUTE_REF)"
                + " SELECT " + line + ", PK_STAT_ID, 3, 0, 0, 'Ж.К. ДРУЖБА-2 - Ж.К. ГОЦЕ ДЕЛЧЕВ', 0"
                + " FROM SOF_STAT WHERE STAT_NUMBER = 610");

        assertEquals(Arrays.asList("Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2", "0611 Ж.К. ДРУЖБА-2 - Ж.К. ГОЦЕ ДЕЛЧЕВ",
                "0610 Ж.К. ДРУЖБА-2 - Ж.К. ГОЦЕ ДЕЛЧЕВ"), droidTrans.getVehicleDirections(VehicleTypeEnum.BUS, "204"));
    }

    /**
     * One of the routes misses a stop, and it has the same first and last stop
     */
    @Test
    public void directions_sameNameAndFirstStopHaveTheCountOfTheStops() {
        assertSameDirectionsHaveCounts("bg", "Б - А (27 спирки)", "Б - А (26 спирки)");
        assertSameDirectionsHaveCounts("en", "B - A (27 stops)", "B - A (26 stops)");
    }

    private void assertSameDirectionsHaveCounts(String language, String second, String third) {
        String line = "(SELECT PK_VEHI_ID FROM SOF_VEHI WHERE VEHI_TYPE = 'BUS' AND VEHI_NUMBER = '204')";
        TestSupport.execute(activity, "DELETE FROM SOF_VEST WHERE FK_VEST_VEHI_ID = " + line);
        for (int route = 1; route <= 3; route++) {
            // The last two routes start from the same stop, and the other stops are different
            TestSupport.execute(activity, "INSERT INTO SOF_VEST (FK_VEST_VEHI_ID, FK_VEST_STAT_ID, VEST_DIRECTION,"
                    + " VEST_SKGT_ROUTE_ID, VEST_SKGT_LINE_ID, VEST_SKGT_NAME, VEST_SKGT_ROUTE_REF)"
                    + " SELECT " + line + ", PK_STAT_ID, " + route + ", 0, 0, '" + (route == 1 ? "А - Б" : "Б - А") + "', 0"
                    + " FROM (SELECT PK_STAT_ID FROM SOF_STAT WHERE STAT_TYPE = 'BTT' ORDER BY PK_STAT_ID LIMIT 400)"
                    + " WHERE PK_STAT_ID = (SELECT MIN(PK_STAT_ID) FROM SOF_STAT WHERE STAT_TYPE = 'BTT') AND " + route + " > 1"
                    + " OR PK_STAT_ID IN (SELECT PK_STAT_ID FROM SOF_STAT WHERE STAT_TYPE = 'BTT' ORDER BY PK_STAT_ID"
                    + " LIMIT " + (route == 3 ? 25 : 26) + " OFFSET " + route * 100 + ")");
        }

        Locale.setDefault(new Locale(language));
        RuntimeEnvironment.setQualifiers("+" + language);
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        Activity screen = TestSupport.createActivity();
        LanguageChange.selectLocale(screen);
        DroidTransDataSource source = new DroidTransDataSource(screen);
        source.open();
        List<String> directions = source.getVehicleDirections(VehicleTypeEnum.BUS, "204");
        source.close();
        assertEquals(Arrays.asList(second, third), directions.subList(1, directions.size()));
        assertFalse(directions.toString(), directions.get(0).contains("("));

        // The other words of the same text
        assertEquals("bg".equals(language) ? "1 спирка" : "1 stop",
                screen.getResources().getQuantityString(R.plurals.pt_direction_stations, 1, 1));
    }

    /**
     * The user has to choose between them
     */
    @Test
    public void directions_ofALineAreAllDifferent() {
        for (String line : TestSupport.query(activity, "SELECT VEHI_TYPE || ' ' || VEHI_NUMBER FROM SOF_VEHI")) {
            String[] parts = line.split(" ", 2);
            List<String> directions = droidTrans.getVehicleDirections(VehicleTypeEnum.valueOf(parts[0]), parts[1]);
            assertEquals(line + ": " + directions, directions.size(), new HashSet<>(directions).size());
        }
    }

    /**
     * The city gives some routes twice. The places of two stations can be changed in the second one
     */
    @Test
    public void routes_withTheSameStationsAndEndsAreShownOnce() {
        List<Integer> routes = droidTrans.getVehicleRoutes(VehicleTypeEnum.BUS, "204");
        String copy = "INSERT INTO SOF_VEST (FK_VEST_VEHI_ID, FK_VEST_STAT_ID, VEST_DIRECTION, VEST_SKGT_ROUTE_ID,"
                + " VEST_SKGT_LINE_ID, VEST_SKGT_NAME, VEST_SKGT_ROUTE_REF) SELECT FK_VEST_VEHI_ID, FK_VEST_STAT_ID, %s,"
                + " 0, 0, 'А - Б', 0 FROM (SELECT *, ROW_NUMBER() OVER (ORDER BY PK_VEST_ID) AS PLACE FROM SOF_VEST"
                + " WHERE VEST_DIRECTION = 1 AND FK_VEST_VEHI_ID = (SELECT PK_VEHI_ID FROM SOF_VEHI"
                + " WHERE VEHI_TYPE = 'BUS' AND VEHI_NUMBER = '204')) ORDER BY %s";
        TestSupport.execute(activity, String.format(copy, 90, "CASE PLACE WHEN 5 THEN 6 WHEN 6 THEN 5 ELSE PLACE END"));
        assertEquals(routes, droidTrans.getVehicleRoutes(VehicleTypeEnum.BUS, "204"));

        // The way back is another route, also if it has the same stations
        TestSupport.execute(activity, String.format(copy, 91, "PLACE DESC"));
        assertEquals(routes.size() + 1, droidTrans.getVehicleRoutes(VehicleTypeEnum.BUS, "204").size());
    }

    @Test
    public void directionOfARoute() {
        assertEquals("Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2", droidTrans.getVehicleDirectionViaVehicleRoute(getRoute(1)));
        assertEquals("Ж.К. ДРУЖБА-2 - Ж.К. ГОЦЕ ДЕЛЧЕВ", droidTrans.getVehicleDirectionViaVehicleRoute(getRoute(2)));
        assertNull(droidTrans.getVehicleDirectionViaVehicleRoute("0"));
    }

    @Test
    public void stationsOfADirection() {
        List<StationEntity> there = droidTrans.getVehicleStations(VehicleTypeEnum.BUS, "204", 1);
        assertEquals(29, there.size());
        assertStation("0600", "Ж.К. ГОЦЕ ДЕЛЧЕВ", there.get(0));
        assertStation("0612", "Ж.К. ДРУЖБА-2", there.get(28));

        List<StationEntity> back = droidTrans.getVehicleStations(VehicleTypeEnum.BUS, "204", 2);
        assertEquals(28, back.size());
        assertStation("0611", "Ж.К. ДРУЖБА-2", back.get(0));
        assertStation("2845", "Ж.К. ГОЦЕ ДЕЛЧЕВ", back.get(27));
    }

    @Test
    public void stationsOfADirection_lineNotInTheDatabase() {
        assertTrue(droidTrans.getVehicleStations(VehicleTypeEnum.BUS, "999", 1).isEmpty());
    }

    @Test
    public void stationsOfADirection_apostropheInTheNumberOfTheLine() {
        TestSupport.execute(activity, "UPDATE SOF_VEHI SET VEHI_NUMBER = '20''4' WHERE VEHI_NUMBER = '204'");

        List<StationEntity> there = droidTrans.getVehicleStations(VehicleTypeEnum.BUS, "20'4", 1);
        assertEquals(29, there.size());
        assertStation("0600", "Ж.К. ГОЦЕ ДЕЛЧЕВ", there.get(0));
        assertEquals(28, droidTrans.getVehicleStationPosition(VehicleTypeEnum.BUS, "20'4", 1, "0612"));
        assertNull(droidTrans.getVehicleDirectionViaVehicleRoute("0' OR '1' = '1"));
    }

    @Test
    public void stationPosition() {
        assertEquals(0, droidTrans.getVehicleStationPosition(VehicleTypeEnum.BUS, "204", 1, "0600"));
        assertEquals(28, droidTrans.getVehicleStationPosition(VehicleTypeEnum.BUS, "204", 1, "0612"));
    }

    /**
     * Get the id of a route of bus 204
     */
    private String getRoute(int direction) {
        return TestSupport.query(activity, "SELECT VEST_SKGT_ROUTE_ID FROM SOF_VEST JOIN SOF_VEHI"
                + " ON PK_VEHI_ID = FK_VEST_VEHI_ID WHERE VEHI_NUMBER = '204' AND VEST_DIRECTION = " + direction).get(0);
    }

    private static void assertStation(String number, String name, StationEntity station) {
        assertEquals(number, station.getNumber());
        assertEquals(name, station.getName());
        assertEquals(VehicleTypeEnum.BUS, station.getType());
    }
}
