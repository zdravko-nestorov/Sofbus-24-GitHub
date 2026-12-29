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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the stations database that is bundled in the application
 */
@RunWith(RobolectricTestRunner.class)
public class VehiclesDataSourceTest {

    private Activity activity;
    private VehiclesDataSource vehicles;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        vehicles = new VehiclesDataSource(activity);
        vehicles.open();
    }

    @After
    public void tearDown() {
        vehicles.close();
    }

    @Test
    public void search_emptyTextReturnsAllLinesOfTheType() {
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY, VehicleTypeEnum.TRAM}) {
            assertEquals(TestSupport.count(activity, "SOF_VEHI WHERE VEHI_TYPE = '" + type + "'"),
                    vehicles.getVehiclesViaSearch(type, "").size());
        }
        assertEquals(Arrays.asList("M1", "M2", "M3", "M4"),
                getNumbers(vehicles.getVehiclesViaSearch(VehicleTypeEnum.METRO, "")));
    }

    @Test
    public void search_byNumber() {
        List<VehicleEntity> found = vehicles.getVehiclesViaSearch(VehicleTypeEnum.BUS, "204");

        assertEquals(1, found.size());
        assertEquals("204", found.get(0).getNumber());
        assertEquals(VehicleTypeEnum.BUS, found.get(0).getType());
        assertEquals("Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2", found.get(0).getDirection());
        assertEquals("A84", found.get(0).getSkgtExtId());
    }

    @Test
    public void search_byPartOfTheNumber() {
        assertEquals(Arrays.asList("20", "120", "204"),
                getNumbers(vehicles.getVehiclesViaSearch(VehicleTypeEnum.BUS, "20")));
    }

    @Test
    public void search_byDirection() {
        assertEquals(Arrays.asList("88", "204", "304", "404", "N4"),
                getNumbers(vehicles.getVehiclesViaSearch(VehicleTypeEnum.BUS, "дружба")));
        assertEquals(Arrays.asList("9"),
                getNumbers(vehicles.getVehiclesViaSearch(VehicleTypeEnum.TROLLEY, "БОРОВО")));
    }

    @Test
    public void search_apostropheInTheText() {
        TestSupport.execute(activity, "UPDATE SOF_VEHI SET VEHI_DIRECTION = 'КАФЕ О''НИЙЛ' WHERE VEHI_NUMBER = '204'");

        assertEquals(Arrays.asList("204"), getNumbers(vehicles.getVehiclesViaSearch(VehicleTypeEnum.BUS, "о'нийл")));
    }

    @Test
    public void search_nothingFound() {
        assertTrue(vehicles.getVehiclesViaSearch(VehicleTypeEnum.TRAM, "204").isEmpty());
    }

    @Test
    public void typesOfTheVehiclesOnAStop() {
        assertEquals(VehicleTypeEnum.BUS, vehicles.getVehicleTypesViaStation(createStation("0682")));
        assertEquals(VehicleTypeEnum.TRAM, vehicles.getVehicleTypesViaStation(createStation("1630")));
        assertEquals(VehicleTypeEnum.TROLLEY, vehicles.getVehicleTypesViaStation(createStation("0610")));
        assertEquals(VehicleTypeEnum.BUS_TROLLEY, vehicles.getVehicleTypesViaStation(createStation("1287")));
        assertEquals(VehicleTypeEnum.METRO, vehicles.getVehicleTypesViaStation(createStation("100007")));
    }

    @Test
    public void vehicleOnAStop() {
        VehicleEntity vehicle = vehicles.getVehicleViaStation(createStation("0610"));

        assertEquals(VehicleTypeEnum.TROLLEY, vehicle.getType());
        assertEquals("6", vehicle.getNumber());
        assertNull(vehicles.getVehicleViaStation(createStation("9999")));
    }

    @Test
    public void vehiclesOnSeveralStops() {
        Map<String, List<VehicleEntity>> found = vehicles.getVehiclesViaStations(
                Arrays.asList(createStation("0610"), createStation("100007"), createStation("9999")));

        assertEquals(3, found.size());
        assertEquals("6", found.get("0610").get(0).getNumber());
        assertEquals(VehicleTypeEnum.TROLLEY, found.get("0610").get(0).getType());
        assertEquals(VehicleTypeEnum.METRO,
                VehicleTypeEnum.getStationTypeByVehicleType(found.get("100007").get(0).getType()));
        assertTrue(found.get("9999").isEmpty());
        assertTrue(vehicles.getVehiclesViaStations(new ArrayList<>()).isEmpty());
    }

    /**
     * The direction is the one from this stop, and not the common one of the line
     */
    @Test
    public void vehiclesOnSeveralStops_haveTheirDirections() {
        for (String number : new String[]{"0610", "1287", "100007"}) {
            List<String> expected = TestSupport.query(activity, "SELECT DISTINCT VEHI_NUMBER || ' ' || VEST_SKGT_NAME"
                    + " FROM SOF_VEST JOIN SOF_VEHI ON PK_VEHI_ID = FK_VEST_VEHI_ID"
                    + " JOIN SOF_STAT ON PK_STAT_ID = FK_VEST_STAT_ID WHERE STAT_NUMBER = " + Integer.parseInt(number));
            assertFalse(expected.isEmpty());

            Set<String> found = new HashSet<>();
            for (VehicleEntity vehicle : vehicles.getVehiclesViaStations(
                    Arrays.asList(createStation(number), createStation("0682"))).get(number)) {
                assertTrue("Direction: " + vehicle.getDirection(), vehicle.getDirection().contains(" - "));
                found.add(vehicle.getNumber() + " " + vehicle.getDirection());
            }
            assertEquals(new HashSet<>(expected), found);
        }
    }

    @Test
    public void vehiclesOnSeveralStops_haveLatinDirectionsInEnglish() {
        vehicles.close();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        vehicles = new VehiclesDataSource(activity);
        vehicles.open();

        for (VehicleEntity vehicle : vehicles.getVehiclesViaStations(
                Arrays.asList(createStation("0610"), createStation("1287"))).get("1287")) {
            assertTrue("Direction: " + vehicle.getDirection(), vehicle.getDirection().matches("[^а-яА-Я]+"));
        }
    }

    private static StationEntity createStation(String number) {
        return new StationEntity("1", number, "", "", "", VehicleTypeEnum.BTT, "");
    }

    private static List<String> getNumbers(List<VehicleEntity> vehiclesList) {
        List<String> numbers = new ArrayList<>();
        for (VehicleEntity vehicle : vehiclesList) {
            numbers.add(vehicle.getNumber());
        }
        return numbers;
    }
}
