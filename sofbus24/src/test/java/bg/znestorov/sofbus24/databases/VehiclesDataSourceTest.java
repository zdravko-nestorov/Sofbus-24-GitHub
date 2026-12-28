package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;

/**
 * Tests with the stations database that is bundled in the application
 */
@RunWith(RobolectricTestRunner.class)
public class VehiclesDataSourceTest {

    private VehiclesDataSource vehicles;

    @Before
    public void setUp() {
        vehicles = new VehiclesDataSource(TestSupport.createActivityWithStationsDb());
        vehicles.open();
    }

    @After
    public void tearDown() {
        vehicles.close();
    }

    @Test
    public void search_emptyTextReturnsAllLinesOfTheType() {
        assertEquals(101, vehicles.getVehiclesViaSearch(VehicleTypeEnum.BUS, "").size());
        assertEquals(10, vehicles.getVehiclesViaSearch(VehicleTypeEnum.TROLLEY, "").size());
        assertEquals(16, vehicles.getVehiclesViaSearch(VehicleTypeEnum.TRAM, "").size());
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
