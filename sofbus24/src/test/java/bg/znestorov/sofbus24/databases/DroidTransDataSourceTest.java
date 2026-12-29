package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;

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
                    assertEquals(type + " " + number, name.replaceAll(" +", " "),
                            droidTrans.getVehicleDirections(type, number).get(position));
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
