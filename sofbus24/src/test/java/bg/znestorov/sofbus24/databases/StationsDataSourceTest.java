package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.location.Location;

import com.google.android.gms.maps.model.LatLng;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;

/**
 * Tests with the stations database that is bundled in the application
 */
@RunWith(RobolectricTestRunner.class)
public class StationsDataSourceTest {

    // The coordinates of stop 1287
    private static final LatLng ORLOV_MOST = new LatLng(42.689337378, 23.3389001392);

    private Activity activity;
    private StationsDataSource stations;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        stations = new StationsDataSource(activity);
        stations.open();
    }

    @After
    public void tearDown() {
        stations.close();
    }

    @Test
    public void getStation_byNumber() {
        StationEntity station = stations.getStation("0682");

        assertEquals("0682", station.getNumber());
        assertEquals("Ж.К. ОВЧА КУПЕЛ-2", station.getName());
        assertEquals("42.6826621079", station.getLat());
        assertEquals("23.2436037379", station.getLon());
        assertEquals(VehicleTypeEnum.BTT, station.getType());
        assertEquals("A0682", station.getSkgtExtId());
        assertArrayEquals(new String[]{"42.6826621079", "23.2436037379"}, station.getSkgtPosition());
        assertEquals("0682", stations.getStation(682).getNumber());
        assertNull(stations.getStation("9999"));
    }

    @Test
    public void getStation_metro() {
        StationEntity station = stations.getStation("100007");

        assertEquals("СЕРДИКА", station.getName());
        assertEquals(VehicleTypeEnum.METRO, station.getType());
        assertTrue(station.isMetroStation());
    }

    @Test
    public void getStation_byExtId() {
        assertEquals("1287", stations.getStationViaExtId("A1287").getNumber());
        assertEquals("УМБАЛ СВ. АННА-УХО", stations.getStationViaExtId("TB1197").getName());
        assertNull(stations.getStationViaExtId("A9999"));
    }

    @Test
    public void getStation_byAnotherExtIdOfTheSameStation() {
        assertEquals("A0682", stations.getStationViaExtId("TB0682").getSkgtExtId());
        assertEquals("TB0610", stations.getStationViaExtId("A0610").getSkgtExtId());
        assertNull(stations.getStationViaExtId("TM9999"));
        assertNull(stations.getStationViaExtId("M0682"));
        assertNull(stations.getStationViaExtId(""));
    }

    @Test
    public void search_byNumber() {
        assertEquals(Arrays.asList("0682", "1682"), getNumbers(stations.getStationsViaSearch("682")));
        assertEquals(Arrays.asList("1287"), getNumbers(stations.getStationsViaSearch("1287")));
    }

    @Test
    public void search_byNumberWithLeadingZeroFindsOnlyThisStop() {
        assertEquals(Arrays.asList("0682"), getNumbers(stations.getStationsViaSearch("0682")));
    }

    @Test
    public void search_byName() {
        List<String> expected = Arrays.asList("0303", "0691", "0692", "2107", "2108",
                "2736", "2789", "2821", "100305");

        assertEquals(expected, getNumbers(stations.getStationsViaSearch("ХАДЖИ ДИМИТЪР")));
        assertEquals(expected, getNumbers(stations.getStationsViaSearch("хаджи димитър")));
        assertEquals(expected, getNumbers(stations.getStationsViaSearch("hadzhi dimityr")));
    }

    @Test
    public void search_apostropheInTheText() {
        renameOrlovMost("КАФЕ О'НИЙЛ");

        assertEquals(Arrays.asList("1287"), getNumbers(stations.getStationsViaSearch("о'нийл")));
        assertEquals(Arrays.asList("1287"), getNumbers(stations.getClosestStationsByPage(ORLOV_MOST, 1, "о'нийл")));
        assertEquals(Arrays.asList("1287"), getNumbers(stations.getClosestStations(ORLOV_MOST, 3, "о'нийл")));
    }

    /**
     * These symbols stand for any text and for any symbol
     */
    @Test
    public void search_percentAndUnderscore() {
        List<String> expected = getNumbers(stations.getStationsViaSearch("ХАДЖИ ДИМИТЪР"));

        assertEquals(expected, getNumbers(stations.getStationsViaSearch("ХАДЖИ%ДИМИТЪР")));
        assertEquals(expected, getNumbers(stations.getStationsViaSearch("ХАДЖИ_ДИМИТЪР")));
        assertEquals("1287", stations.getClosestStationsByPage(ORLOV_MOST, 1, "ОРЛОВ_МОСТ").get(0).getNumber());
        assertEquals("1287", stations.getClosestStationsByPage(ORLOV_MOST, 1, "ОРЛОВ%МОСТ").get(0).getNumber());
    }

    @Test
    public void search_nothingFound() {
        assertTrue(stations.getStationsViaSearch("няма такава спирка").isEmpty());
    }

    @Test
    public void search_returnsAtMost300Stops() {
        assertEquals(300, stations.getStationsViaSearch("а").size());
    }

    @Test
    public void closest_pagesOfTenStopsOrderedByDistance() {
        assertEquals(Arrays.asList("1287", "1288", "1290", "1289", "100308",
                "100008", "1700", "2827", "0442", "0441"),
                getNumbers(stations.getClosestStationsByPage(ORLOV_MOST, 1, "")));
        assertEquals(Arrays.asList("1394", "2601", "1903", "1395", "1697",
                "1913", "0440", "100009", "1902", "1698"),
                getNumbers(stations.getClosestStationsByPage(ORLOV_MOST, 2, "")));
    }

    @Test
    public void closest_withSearchText() {
        List<StationEntity> found = stations.getClosestStationsByPage(ORLOV_MOST, 1, "стадион");

        assertEquals("100009", found.get(0).getNumber());
        for (StationEntity station : found) {
            assertTrue(station.getName(), station.getName().contains("СТАДИОН"));
        }
        assertTrue(stations.getClosestStationsByPage(ORLOV_MOST, 1, "няма такава спирка").isEmpty());
    }

    @Test
    public void closest_databaseError() {
        TestSupport.execute(activity, "ALTER TABLE SOF_STAT RENAME TO SOF_STAT_OLD");
        List<StationEntity> found = stations.getClosestStationsByPage(ORLOV_MOST, 1, "");

        assertNotNull("The list of stops is null", found);
        assertTrue(found.isEmpty());
    }

    @Test
    public void closest_numberOfStops() {
        assertEquals(Arrays.asList("1287", "1288", "1290"),
                getNumbers(stations.getClosestStations(ORLOV_MOST, 3, "")));
    }

    @Test
    public void closest_inRadius() {
        assertEquals(Arrays.asList("1287", "1288", "1290", "1289"),
                getNumbers(stations.getClosestStations(activity, ORLOV_MOST, new BigDecimal(250))));
    }

    @Test
    public void closest_oneStop() {
        Location location = new Location("test");
        location.setLatitude(42.7217);
        location.setLongitude(23.2405);

        assertEquals("0610", stations.getClosestStation(activity, location).getNumber());
    }

    private void renameOrlovMost(String name) {
        TestSupport.execute(activity, "UPDATE SOF_STAT SET STAT_NAME = '" + name.replace("'", "''")
                + "' WHERE STAT_NUMBER = 1287");
    }

    private static List<String> getNumbers(List<StationEntity> stationsList) {
        List<String> numbers = new ArrayList<>();
        for (StationEntity station : stationsList) {
            numbers.add(station.getNumber());
        }
        return numbers;
    }
}
