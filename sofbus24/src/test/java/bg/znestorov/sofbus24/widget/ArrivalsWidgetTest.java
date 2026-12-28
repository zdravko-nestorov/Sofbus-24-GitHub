package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The arrivals widget: the choice of a station, the order of the arrivals and what is drawn
 */
@RunWith(RobolectricTestRunner.class)
public class ArrivalsWidgetTest {

    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
    }

    @Test
    public void search_stationWithTheSameNumberIsFirst() {
        assertEquals("0012", ArrivalsWidgetStation.find(activity, "12").get(0).station.getNumber());
    }

    @Test
    public void search_stationsWithTheSameNameAreTogether() {
        List<String> names = new ArrayList<>();
        for (ArrivalsWidgetStation found : ArrivalsWidgetStation.find(activity, "орлов")) {
            String name = found.station.getName().toUpperCase(Locale.ROOT);
            if (names.isEmpty() || !names.get(names.size() - 1).equals(name)) {
                assertTrue("Twice: " + name, !names.contains(name));
                names.add(name);
            }
        }
        assertTrue("Names: " + names, names.contains("ПЛ. ОРЛОВ МОСТ"));
    }

    @Test
    public void search_nothingFound() {
        assertTrue(ArrivalsWidgetStation.find(activity, "qqqq").isEmpty());
        assertTrue(ArrivalsWidgetStation.find(activity, "").isEmpty());
    }

    @Test
    public void station_everyLineIsOnlyOnce() {
        ArrivalsWidgetStation chosen = ArrivalsWidgetStation.create(
                activity, Collections.singletonList(STATION)).get(0);

        List<String> lines = new ArrayList<>();
        for (VehicleEntity line : chosen.lines) {
            assertTrue("Twice: " + line.getNumber(), !lines.contains(line.getType() + line.getNumber()));
            lines.add(line.getType() + line.getNumber());
        }
        assertTrue("Lines: " + lines, lines.contains("BUS204"));
        assertEquals("204", chosen.findLine("204", VehicleTypeEnum.BUS).getNumber());
        assertNull(chosen.findLine("204", VehicleTypeEnum.TRAM));
        assertTrue(chosen.direction.contains(", "));
    }

    @Test
    public void lastStation() {
        assertEquals("Ж.К. ДРУЖБА-2", ArrivalsWidgetStation.getLastStation(
                new VehicleEntity("204", VehicleTypeEnum.BUS, "Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2")));
        assertEquals("Ж.К. ЛЮЛИН-3 - УХО", ArrivalsWidgetStation.getLastStation(
                new VehicleEntity("6", VehicleTypeEnum.TROLLEY, "Ж.К. ЛОЗЕНЕЦ - Ж.К. ЛЮЛИН-3 - УХО")));
        assertEquals("Ж.К. ЛОЗЕНЕЦ", ArrivalsWidgetStation.getLastStation(
                new VehicleEntity("6", VehicleTypeEnum.TROLLEY, "Ж.К. ЛЮЛИН-3 - УХО - Ж.К. ЛОЗЕНЕЦ")));
        assertEquals("А - Б", ArrivalsWidgetStation.getLastStation(
                new VehicleEntity("204", VehicleTypeEnum.BUS, "⮕ А - Б")));
    }

    @Test
    public void arrivals_soonestIsFirst() {
        ArrivalsWidgetData data = createData(null, 10, 0,
                createVehicle("204", VehicleTypeEnum.BUS, "10:03", "10:25"),
                createVehicle("5", VehicleTypeEnum.TROLLEY, "10:01", "10:12"));

        assertEquals(Arrays.asList("5 10:01", "204 10:03", "5 10:12", "204 10:25"), getArrivals(data));
    }

    @Test
    public void arrivals_onlyTheChosenLine() {
        ArrivalsWidgetData data = createData(createVehicle("5", VehicleTypeEnum.TRAM), 10, 0,
                createVehicle("5", VehicleTypeEnum.TROLLEY, "10:01"),
                createVehicle("5", VehicleTypeEnum.TRAM, "10:02"));

        assertEquals(Collections.singletonList("5 10:02"), getArrivals(data));
    }

    @Test
    public void arrivals_afterMidnightAreOnTheNextDay() {
        ArrivalsWidgetData data = createData(null, 23, 50,
                createVehicle("N1", VehicleTypeEnum.BUS, "23:50", "24:05"));

        assertEquals(Arrays.asList("N1 23:50", "N1 00:05"), getArrivals(data));
        assertEquals(15 * 60 * 1000, data.arrivals.get(1).time - data.arrivals.get(0).time);
    }

    /**
     * The widget is loaded again when all vehicles have left, so a night bus that is known during
     * the day should not look like one of them
     */
    @Test
    public void arrivals_nightBusSeenDuringTheDay() {
        ArrivalsWidgetData data = createData(null, 8, 0,
                createVehicle("N1", VehicleTypeEnum.BUS, "24:16", "01:16"),
                createVehicle("204", VehicleTypeEnum.BUS, "08:00", "08:05"));

        assertEquals(Arrays.asList("204 08:00", "204 08:05", "N1 00:16", "N1 01:16"), getArrivals(data));
        assertTrue(data.arrivals.get(2).time > data.updatedAt);
    }

    @Test
    public void maxAge_isShorterIfAVehicleComesSoon() {
        VehicleEntity line = createVehicle("204", VehicleTypeEnum.BUS);
        assertEquals(300, getMaxAge(line, "13:00"));
        assertEquals(39, getMaxAge(line, "10:20"));
        assertEquals(19, getMaxAge(line, "10:10"));
        assertEquals(17, getMaxAge(line, "10:05"));
        // It is late
        assertEquals(17, getMaxAge(line, "10:00"));

        assertEquals(239, getMaxAge(null, "12:00"));
        assertEquals(120, getMaxAge(null, "10:05"));
        assertEquals(300, getMaxAge(null));
    }

    /**
     * The number of the station is wrong, so there is an error before the request to the site
     */
    @Test
    public void load_errorHidesTheArrivalsOnlyIfTheUserWaitsForIt() {
        ArrivalsWidgetData data = new ArrivalsWidgetData(new StationEntity(
                "1", "ГРЕШКА", "ТЕСТ", "", "", VehicleTypeEnum.METRO1, ""), null);
        data.updatedAt = System.currentTimeMillis() - 5 * 60 * 1000;
        long updatedAt = data.updatedAt;
        data.setArrivals(Collections.singletonList(
                createVehicle("204", VehicleTypeEnum.BUS, getTime(10, "kk:mm"))));

        data.load(activity, false);
        assertEquals(1, data.arrivals.size());
        assertNull(data.message);
        assertEquals(updatedAt, data.updatedAt);
        assertTrue(data.checkedAt > updatedAt);

        data.load(activity, true);
        assertTrue(data.arrivals.isEmpty());
        assertNotNull(data.message);
    }

    @Test
    public void data_isTheSameAfterItIsSaved() {
        ArrivalsWidgetData data = createData(createVehicle("204", VehicleTypeEnum.BUS), 10, 0,
                createVehicle("204", VehicleTypeEnum.BUS, "10:03"));

        String json = data.toJson();
        assertEquals(json, ArrivalsWidgetData.fromJson(json).toJson());
        assertEquals("204", ArrivalsWidgetData.fromJson(json).line);
    }

    @Test
    public void widget_remainingTime() throws Exception {
        View widget = drawWidget(280, 233);

        assertEquals("ПЛ. ОРЛОВ МОСТ", getText(widget, R.id.arrivals_widget_station));
        assertEquals("1287", getText(widget, R.id.arrivals_widget_station_number));
        assertEquals("204", getText(widget, R.id.arrivals_widget_line));
        assertEquals("5", getText(widget, R.id.arrivals_widget_minutes));
        assertEquals("12\n40", getText(widget, R.id.arrivals_widget_later));
        assertNull(getText(widget, R.id.arrivals_widget_time));
    }

    @Test
    public void widget_timeOfArrival() throws Exception {
        setTimeType(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL);
        View widget = drawWidget(280, 233);

        assertEquals(getTime(5, "HH:mm"), getText(widget, R.id.arrivals_widget_minutes));
        assertNull(getText(widget, R.id.arrivals_widget_time));
    }

    @Test
    public void widget_bothTimes() throws Exception {
        setTimeType("timeBoth");
        View widget = drawWidget(280, 233);

        assertEquals("5", getText(widget, R.id.arrivals_widget_minutes));
        assertEquals(getTime(5, ":mm"), getText(widget, R.id.arrivals_widget_time));
    }

    @Test
    public void widget_smallestSizeHasNoTitle() throws Exception {
        View widget = drawWidget(110, 74);

        assertNull(getText(widget, R.id.arrivals_widget_station));
        assertEquals("5", getText(widget, R.id.arrivals_widget_minutes));
    }

    @Test
    public void widget_vehiclesThatHaveLeftAreNotShown() {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, null);
        data.updatedAt = System.currentTimeMillis() - 10 * 60 * 1000;
        data.setArrivals(Collections.singletonList(
                createVehicle("204", VehicleTypeEnum.BUS, getTime(-5, "kk:mm"))));

        assertTrue(new ArrivalsWidgetRenderer(activity, data, new Bundle(), true).isEmpty());
    }

    private void setTimeType(String timeType) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
    }

    /**
     * Draw a widget with one bus after 5, 12 and 40 minutes
     */
    private View drawWidget(int width, int height) throws Exception {
        // The minutes should not change during the test
        long left = 60000 - System.currentTimeMillis() % 60000;
        if (left < 5000) {
            Thread.sleep(left);
        }

        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, null);
        data.updatedAt = System.currentTimeMillis();
        data.setArrivals(Collections.singletonList(createVehicle("204", VehicleTypeEnum.BUS,
                getTime(5, "kk:mm"), getTime(12, "kk:mm"), getTime(40, "kk:mm"))));

        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height);
        return new ArrivalsWidgetRenderer(activity, data, options, true).createViews(1)
                .apply(activity, new FrameLayout(activity));
    }

    private static String getTime(int minutes, String format) {
        return new SimpleDateFormat(format, Locale.ENGLISH)
                .format(new Date(System.currentTimeMillis() + minutes * 60 * 1000));
    }

    /**
     * Get the text of the first visible view with this id or null if there isn't one
     */
    private static String getText(View view, int viewId) {
        if (view.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (view.getId() == viewId) {
            return ((TextView) view).getText().toString();
        }

        String text = null;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount() && text == null; i++) {
            text = getText(((ViewGroup) view).getChildAt(i), viewId);
        }
        return text;
    }

    /**
     * Get the time in seconds after which the arrivals from 10:00:30 are loaded again
     */
    private static long getMaxAge(VehicleEntity line, String... times) {
        ArrivalsWidgetData data = createData(line, 10, 0,
                createVehicle("204", VehicleTypeEnum.BUS, times));
        return data.getMaxAge(data.updatedAt) / 1000;
    }

    private static ArrivalsWidgetData createData(VehicleEntity line, int hour, int minute,
                                                 VehicleEntity... vehicles) {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, line);
        data.updatedAt = new GregorianCalendar(2026, 11, 28, hour, minute, 30).getTimeInMillis();
        data.setArrivals(Arrays.asList(vehicles));
        return data;
    }

    private static VehicleEntity createVehicle(String number, VehicleTypeEnum type, String... times) {
        VehicleEntity vehicle = new VehicleEntity(number, type, "⮕ ТЕСТ");
        vehicle.setArrivalTimes(new ArrayList<>(Arrays.asList(times)));
        return vehicle;
    }

    private static List<String> getArrivals(ArrivalsWidgetData data) {
        List<String> arrivals = new ArrayList<>();
        for (ArrivalsWidgetData.Arrival arrival : data.arrivals) {
            arrivals.add(arrival.line + " "
                    + new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(arrival.time)));
        }
        return arrivals;
    }

}
