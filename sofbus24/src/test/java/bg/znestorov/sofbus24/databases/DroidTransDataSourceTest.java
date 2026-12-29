package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.List;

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

    @Ignore("known defect: the opposite direction is mixed up when there is \" - \" inside the name of a stop")
    @Test
    public void directions_separatorInsideTheNameOfAStop() {
        assertEquals(Arrays.asList("ЗООПАРКА - СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА",
                "СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА - ЗООПАРКА"),
                droidTrans.getVehicleDirections(VehicleTypeEnum.BUS, "83"));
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
