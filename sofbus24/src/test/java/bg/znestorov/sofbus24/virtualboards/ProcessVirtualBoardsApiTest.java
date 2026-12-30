package bg.znestorov.sofbus24.virtualboards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import bg.znestorov.sofbus24.utils.Utils;
import java.util.TimeZone;
import java.time.OffsetDateTime;
import java.util.GregorianCalendar;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.databases.DroidTransDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The answers in the resources are from the transport site ("station-1287.json" is not changed,
 * the other JSON files are made from single rows of real answers)
 */
@RunWith(RobolectricTestRunner.class)
public class ProcessVirtualBoardsApiTest {

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
    }

    @Test
    public void goodAnswer_allLinesInOrder() throws Exception {
        VirtualBoardsStationEntity result = processResource("station-1287.json", 10, 0);

        assertEquals("1287", result.getNumber());
        assertEquals("ПЛ. ОРЛОВ МОСТ", result.getName());
        assertEquals("28.12.2026, 10:00", result.getTime(activity));
        assertEquals(Arrays.asList(
                "BUS 76", "BUS 84", "BUS 183", "BUS 204", "BUS 213", "BUS 280", "BUS 304",
                "BUS 604", "BUS N1", "TROLLEY 3", "TROLLEY 4", "TROLLEY 5", "TROLLEY 11"),
                getLines(result));
    }

    @Test
    public void goodAnswer_timesAndExtras() throws Exception {
        VehicleEntity vehicle = getVehicle(processResource("station-1287.json", 10, 0), "183");

        assertEquals(Arrays.asList("10:03", "11:02", "12:02"), vehicle.getArrivalTimes());
        assertEquals(Arrays.asList(true, true, true), vehicle.getHasAirConditioning());
        assertEquals(Arrays.asList(true, true, true), vehicle.getIsWheelchairAccessible());
        assertEquals(Arrays.asList(false, false, false), vehicle.getHasBicycleMount());
        assertEquals(Arrays.asList(false, false, false), vehicle.getIsDoubledecker());
        assertEquals(Arrays.asList(false, false, false), vehicle.getHasWifi());
    }

    @Test
    public void goodAnswer_directionIsTheNameOfTheLastStop() throws Exception {
        VirtualBoardsStationEntity result = processResource("station-1287.json", 10, 0);

        assertEquals("⮕ СЕЛО ДОЛНИ ПАСАРЕЛ", getVehicle(result, "183").getDirection());
        assertEquals("⮕ УМБАЛ СВ. АННА-УХО", getVehicle(result, "5").getDirection());
    }

    @Test
    public void goodAnswer_directionIsInLatinInTheEnglishApp() throws Exception {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        VirtualBoardsStationEntity result = processResource("station-1287.json", 10, 0);

        assertEquals("⮕ SELO DOLNI PASAREL", getVehicle(result, "183").getDirection());
    }

    @Test
    public void goodAnswer_arrivalsInTheFirstHourAfterMidnight() throws Exception {
        VirtualBoardsStationEntity result = processResource("station-1287.json", 23, 30);

        assertEquals(Arrays.asList("23:46", "00:06", "00:26"),
                getVehicle(result, "84").getArrivalTimes());
    }

    @Test
    public void goodAnswer_arrivalsAfterOneOClockSeenBeforeMidnight() throws Exception {
        VirtualBoardsStationEntity result = processResource("station-1287.json", 23, 30);

        assertEquals(Arrays.asList("00:15", "01:15", "02:13"),
                getVehicle(result, "304").getArrivalTimes());
        assertEquals(Arrays.asList("05:57", "06:57", "07:57"),
                getVehicle(result, "N1").getArrivalTimes());
    }

    /**
     * On the last Sunday of October the clock goes from 04:00 back to 03:00, and in March from 03:00 to 04:00
     */
    @Test
    public void changedClock_allVehiclesHaveTheRightTimes() {
        TimeZone defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Sofia"));
        try {
            String answer = "{\"1\":{\"name\":\"183\",\"ext_id\":\"A270\",\"type\":1,"
                    + "\"details\":[{\"t\":-1},{\"t\":0},{\"t\":5},{\"t\":20},{\"t\":75}]}}";
            assertTimes(answer, "2026-10-25T03:50:20+03:00", "03:50 0, 03:55 5, 03:10 20, 04:05 75");
            assertTimes(answer, "2026-10-25T03:50:20+02:00", "03:50 0, 03:55 5, 04:10 20, 05:05 75");
            assertTimes(answer, "2026-03-29T02:50:20+02:00", "02:50 0, 02:55 5, 04:10 20, 05:05 75");
            assertTimes(answer, "2026-12-28T23:50:20+02:00", "23:50 0, 23:55 5, 00:10 20, 01:05 75");
        } finally {
            TimeZone.setDefault(defaultTimeZone);
        }
    }

    private void assertTimes(String answer, String receivedAt, String expected) {
        VirtualBoardsStationEntity station = process(answer,
                Date.from(OffsetDateTime.parse(receivedAt).toInstant()));
        List<String> times = new ArrayList<>();
        for (String time : getVehicle(station, "183").getArrivalTimes()) {
            times.add(time + " " + Utils.getRemainingMinutes(
                    Utils.getTimeDifference(activity, time, station.getMillis())));
        }
        assertEquals(expected, String.join(", ", times));
    }

    @Test
    public void lateVehicle_isNotShown() {
        for (int hour : new int[]{0, 1, 10}) {
            VirtualBoardsStationEntity result = process("{\"1\":{\"name\":\"183\",\"ext_id\":\"A270\",\"type\":1,"
                    + "\"details\":[{\"t\":-2},{\"t\":-1},{\"t\":0},{\"t\":5}]}}", hour, 0);

            assertEquals(Arrays.asList(String.format("%02d:00", hour), String.format("%02d:05", hour)),
                    getVehicle(result, "183").getArrivalTimes());
        }
    }

    @Test
    public void notJson() throws Exception {
        assertNull(processResource("not-json.html", 10, 0));
        assertNull(process("", 10, 0));
    }

    @Test
    public void emptyArray() {
        assertNull(process("[]", 10, 0));
    }

    @Test
    public void emptyObject() {
        VirtualBoardsStationEntity result = process("{}", 10, 0);

        assertEquals("1287", result.getNumber());
        assertTrue(result.getVehiclesList().isEmpty());
    }

    @Test
    public void badRow_theGoodRowsStay() throws Exception {
        List<String> lines = getLines(processResource("bad-row.json", 10, 0));

        assertTrue("Lines: " + lines, lines.containsAll(Arrays.asList("BUS 183", "BUS 204")));
    }

    @Test
    public void badRows_onlyTheyAreMissing() {
        String good = "{\"name\":\"183\",\"ext_id\":\"A270\",\"type\":1,\"details\":[{\"t\":5}]}";
        for (String bad : Arrays.asList("null", "\"text\"", "[]", "{}", "{\"name\":\"94\",\"type\":1}",
                "{\"name\":\"94\",\"type\":1,\"details\":{}}",
                "{\"name\":\"94\",\"type\":1,\"details\":[null]}",
                "{\"name\":{},\"type\":1,\"details\":[{\"t\":5}]}")) {
            assertEquals("Row: " + bad, Arrays.asList("BUS 183"),
                    getLines(process("{\"1\":" + bad + ",\"2\":" + good + "}", 10, 0)));
        }
    }

    @Test
    public void badTime_theOtherTimesStay() {
        VirtualBoardsStationEntity result = process("{\"1\":{\"name\":\"183\",\"ext_id\":\"A270\",\"type\":1,"
                + "\"details\":[{\"t\":\"soon\"},{\"t\":null},{},{\"t\":5}]}}", 10, 0);

        assertEquals(Arrays.asList("10:05"), getVehicle(result, "183").getArrivalTimes());
    }

    @Test
    public void unknownVehicleType_isShownAsABus() throws Exception {
        List<String> lines = getLines(processResource("unknown-vehicle-type.json", 10, 0));

        assertEquals(Arrays.asList("BUS 5", "BUS 183", "BUS 204"), lines);
    }

    @Test
    public void unknownVehicleType_theOtherLinesStay() throws Exception {
        List<String> lines = getLines(processResource("unknown-vehicle-type.json", 10, 0));

        assertTrue("Lines: " + lines, lines.containsAll(Arrays.asList("BUS 183", "BUS 204")));
    }

    @Test
    public void lineNotInTheDatabase_isShownWithTheDataFromTheAnswer() throws Exception {
        VehicleEntity vehicle = getVehicle(processResource("unknown-line.json", 10, 0), "999");

        assertEquals(VehicleTypeEnum.BUS, vehicle.getType());
        assertEquals("⮕ СЕЛО ДОЛНИ ПАСАРЕЛ", vehicle.getDirection());
        assertEquals(Arrays.asList("10:03", "11:02", "12:02"), vehicle.getArrivalTimes());
    }

    @Test
    public void lineNotInTheDatabase_keepsItsNumberWhenThereIsASimilarOne() throws Exception {
        assertEquals(Arrays.asList("BUS 9", "BUS 999"),
                getLines(processResource("unknown-line.json", 10, 0)));
    }

    @Test
    public void allLinesInTheDatabase_areFoundByTheirNumber() {
        VehiclesDataSource vehicles = new VehiclesDataSource(activity);
        vehicles.open();
        List<VehicleEntity> dbLines = new ArrayList<>();
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.TRAM, VehicleTypeEnum.METRO}) {
            dbLines.addAll(vehicles.getVehiclesViaSearch(type, ""));
        }
        vehicles.close();
        assertEquals(TestSupport.count(activity, "SOF_VEHI"), dbLines.size());

        for (VehicleEntity dbLine : dbLines) {
            VirtualBoardsStationEntity result = process("{\"1\":{\"name\":\"" + dbLine.getNumber()
                    + "\",\"ext_id\":\"" + dbLine.getSkgtExtId() + "\",\"type\":" + dbLine.getSkgtType()
                    + ",\"details\":[{\"t\":5}]}}", 10, 0);

            // Only a line from the database has this id
            VehicleEntity line = getVehicle(result, dbLine.getNumber());
            assertEquals(dbLine.getSkgtExtId(), line.getSkgtExtId());
            assertEquals(dbLine.getType(), line.getType());
        }
    }

    @Test
    public void lastStopNotInTheDatabase_directionIsTheRouteName() throws Exception {
        VehicleEntity vehicle = getVehicle(processResource("unknown-last-stop.json", 10, 0), "183");

        assertEquals("УЛ. ГЕН. ГУРКО - СЕЛО ДОЛНИ ПАСАРЕЛ", vehicle.getDirection());
    }

    /**
     * The last stop is "TB0682", but the same stop is "A0682" in the database. The route name is
     * the one of the whole line, not of this run
     */
    @Test
    public void shortRun_directionIsTheRealLastStop() throws Exception {
        VehicleEntity vehicle = getVehicle(processResource("short-run.json", 10, 0), "73");

        assertEquals("⮕ Ж.К. ОВЧА КУПЕЛ-2", vehicle.getDirection());
    }

    /**
     * A tap on a line opens the direction of the vehicle. The names are Latin in the English application, so
     * only the numbers of the stops are compared
     */
    @Test
    public void realAnswer_eachLineHasOneDirection() throws Exception {
        for (String language : new String[]{"bg", "en"}) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            VirtualBoardsStationEntity result = processResource("station-1287.json", 10, 0);
            DroidTransDataSource droidTrans = new DroidTransDataSource(activity);
            droidTrans.open();
            for (VehicleEntity vehicle : result.getVehiclesList()) {
                String line = language + " " + vehicle.getType() + " " + vehicle.getNumber();
                assertTrue(line, vehicle.getLastStation().matches("\\d{4}"));

                ArrayList<ArrayList<StationEntity>> directions = new ArrayList<>();
                for (Integer route : droidTrans.getVehicleRoutes(vehicle.getType(), vehicle.getNumber())) {
                    directions.add(droidTrans.getVehicleStations(vehicle.getType(), vehicle.getNumber(), route));
                }
                int direction = new DirectionsEntity(vehicle, 0, new ArrayList<>(), directions)
                        .findDirection(result.getNumber(), vehicle.getLastStation());
                assertTrue(line, direction != -1);
                List<String> stops = new ArrayList<>();
                for (StationEntity station : directions.get(direction)) {
                    stops.add(station.getNumber());
                }
                assertTrue(line, stops.contains("1287"));
                assertTrue(line, stops.contains(vehicle.getLastStation()));
            }
            droidTrans.close();
        }

        assertNull(getVehicle(processResource("unknown-last-stop.json", 10, 0), "183").getLastStation());
    }

    private VirtualBoardsStationEntity processResource(String name, int hour, int minute) throws Exception {
        return process(TestSupport.readResource("/virtualboards/" + name), hour, minute);
    }

    /**
     * Process an answer that is received on 28.12.2026 at the given time
     */
    private VirtualBoardsStationEntity process(String answer, int hour, int minute) {
        return process(answer, new GregorianCalendar(2026, Calendar.DECEMBER, 28, hour, minute).getTime());
    }

    private VirtualBoardsStationEntity process(String answer, Date receivedAt) {
        StationEntity station = new StationEntity("1", "1287", "ПЛ. ОРЛОВ МОСТ", "42.689337378",
                "23.3389001392", VehicleTypeEnum.BTT, "");
        ProcessVirtualBoardsApi api = new ProcessVirtualBoardsApi(activity, station, null, answer);

        ReflectionHelpers.setField(api, "currentDate", receivedAt);

        return (VirtualBoardsStationEntity) api.getStationVehiclesFromJson();
    }

    private static List<String> getLines(VirtualBoardsStationEntity station) {
        List<String> lines = new ArrayList<>();
        for (VehicleEntity vehicle : station.getVehiclesList()) {
            lines.add(vehicle.getType() + " " + vehicle.getNumber());
        }
        return lines;
    }

    private static VehicleEntity getVehicle(VirtualBoardsStationEntity station, String number) {
        for (VehicleEntity vehicle : station.getVehiclesList()) {
            if (number.equals(vehicle.getNumber())) {
                return vehicle;
            }
        }
        throw new AssertionError("No line " + number + " in " + getLines(station));
    }
}
