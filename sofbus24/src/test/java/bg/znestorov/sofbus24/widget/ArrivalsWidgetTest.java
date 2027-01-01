package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.preference.PreferenceManager;
import android.text.Html;
import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.RemoteViews;
import android.widget.TextView;

import com.google.gson.Gson;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.text.SimpleDateFormat;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.TreeMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeSet;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Direction;

/**
 * The arrivals widget: the choice of a station, the order of the arrivals and what is drawn
 */
@RunWith(RobolectricTestRunner.class)
public class ArrivalsWidgetTest {

    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");
    private static final String[] TIME_TYPES = {Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE,
            Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL, "timeBoth"};
    /**
     * The width and the height of a widget in dp: the narrow ones, the low ones and a large one
     */
    private static final int[][] SIZES = {{104, 74}, {110, 74}, {110, 233}, {120, 233}, {149, 120}, {150, 100},
            {170, 70}, {200, 100}, {250, 100}, {290, 100}, {340, 125}, {280, 233}};

    /**
     * There is no space for the name of the stop and the time of the last update
     */
    private static final int[][] NO_TITLE_SIZES = {{104, 50}, {104, 74}, {110, 50}, {110, 74}, {149, 110},
            {150, 60}, {170, 67}, {200, 60}, {250, 50}, {290, 60}, {330, 60}, {380, 60}};

    private Activity activity;

    @Before
    public void setUp() throws Exception {
        TestSupport.waitForTheMinute(10000);
        activity = TestSupport.createActivityWithStationsDb();
    }

    /**
     * With 50dp the home screen of Android 13 does not let the widget get one row high. The size of a new
     * widget is the same as before.
     */
    @Test
    public void widget_canBeOneRowHigh() throws Exception {
        Map<String, String> sizes = new TreeMap<>();
        try (android.content.res.XmlResourceParser parser =
                     activity.getResources().getXml(R.xml.arrivals_widget_info)) {
            while (sizes.isEmpty() && parser.next() != android.content.res.XmlResourceParser.END_DOCUMENT) {
                for (String name : new String[]{"minWidth", "minHeight", "minResizeWidth", "minResizeHeight"}) {
                    if (parser.getEventType() == android.content.res.XmlResourceParser.START_TAG) {
                        sizes.put(name, parser.getAttributeValue("http://schemas.android.com/apk/res/android", name));
                    }
                }
            }
        }
        assertEquals("{minHeight=110.0dip, minResizeHeight=30.0dip, minResizeWidth=100.0dip, minWidth=250.0dip}",
                sizes.toString());
    }

    /**
     * The row of a home screen can be lower than the widget needs with its whole space above and below. The
     * space gets smaller then, before a letter or a round field is cut. From 44dp on it is the same as before.
     */
    @Test
    @Config(qualifiers = "420dpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void lowRow_nothingIsCut() {
        int[][] spaces = {{32, 0, 0}, {36, 2, 2}, {40, 4, 4}, {44, 6, 6}, {56, 11, 6}};
        float density = activity.getResources().getDisplayMetrics().density;
        for (int[] space : spaces) {
            for (int width : new int[]{100, 149, 150, 250, 330, 640}) {
                String message = width + "x" + space[0];
                int[] size = {width, space[0]};
                ArrivalsWidgetData data = createData(
                        createVehicle("204", VehicleTypeEnum.BUS, getTime(9, "kk:mm"), getTime(21, "kk:mm")),
                        createVehicle("11", VehicleTypeEnum.TROLLEY, getTime(12, "kk:mm"), getTime(25, "kk:mm")));
                ViewGroup widget = (ViewGroup) drawSigned(activity, data, size);
                widget.measure(View.MeasureSpec.makeMeasureSpec(Math.round(width * density), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(Math.round(space[0] * density), View.MeasureSpec.EXACTLY));
                widget.layout(0, 0, widget.getMeasuredWidth(), widget.getMeasuredHeight());

                int expected = Math.round(space[width < 150 ? 1 : 2] * density);
                assertEquals(message, expected, widget.findViewById(android.R.id.background).getPaddingTop(), 1);
                int count = countWholeViews(widget, widget, message);
                assertTrue(message + ": " + count, count >= 3);
            }
        }
    }

    /**
     * Check that the letters and the round fields are inside of all their parents
     */
    private static int countWholeViews(ViewGroup widget, View view, String message) {
        if (view.getVisibility() != View.VISIBLE) {
            return 0;
        }
        int count = 0;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            count += countWholeViews(widget, ((ViewGroup) view).getChildAt(i), message);
        }
        boolean isText = view instanceof TextView && ((TextView) view).length() > 0;
        if (!isText && view.getId() != R.id.arrivals_widget_background) {
            return count;
        }

        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        if (isText) {
            String text = ((TextView) view).getText().toString();
            ((TextView) view).getPaint().getTextBounds(text, 0, text.length(), rect);
            rect.offset(0, view.getBaseline());
            message += " " + text;
        }
        for (View child = view; child != widget; child = (View) child.getParent()) {
            assertTrue(message + " " + rect, rect.top >= 0 && rect.bottom <= child.getHeight());
            rect.offset(0, child.getTop());
        }
        assertTrue(message + " " + rect, rect.top >= 0 && rect.bottom <= widget.getHeight());
        return count + 1;
    }

    /**
     * The list of widgets of Android shows this picture. Without it there is only the icon of the application.
     */
    @Test
    public void listOfWidgets_hasAPictureInBothLanguages() throws Exception {
        String picture = null;
        try (android.content.res.XmlResourceParser parser =
                     activity.getResources().getXml(R.xml.arrivals_widget_info)) {
            while (picture == null && parser.next() != android.content.res.XmlResourceParser.END_DOCUMENT) {
                if (parser.getEventType() == android.content.res.XmlResourceParser.START_TAG) {
                    picture = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "previewImage");
                }
            }
        }
        assertEquals("@" + R.drawable.arrivals_widget_preview, picture);

        List<Integer> sizes = new ArrayList<>();
        for (String language : new String[]{"bg", "en"}) {
            android.content.res.Configuration configuration = new android.content.res.Configuration(
                    activity.getResources().getConfiguration());
            configuration.setLocale(new Locale(language));
            try (java.io.InputStream in = activity.createConfigurationContext(configuration).getResources()
                    .openRawResource(R.drawable.arrivals_widget_preview)) {
                sizes.add(in.available());
            }
        }
        assertNotEquals(sizes.get(0), sizes.get(1));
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

    /**
     * The end of the name is not a part of it, and there is no place for it. The number next to the name is
     * left out only when it doesn't fit next to the short name
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void head_theNameIsWithoutOnRequest() {
        for (String[] name : new String[][]{{"bg", "ЛИФТА"}, {"en", "LIFTA"}}) {
            setLanguage(name[0]);
            StationEntity station = getStation("1007");
            assertEquals("ЛИФТА - ПО ЖЕЛАНИЕ", station.getOriginalName());

            ArrivalsWidgetData data = new ArrivalsWidgetData(station, Collections.emptyList());
            data.updatedAt = System.currentTimeMillis();
            data.setArrivals(Collections.singletonList(createVehicle("204", VehicleTypeEnum.BUS, getTime(5, "kk:mm"))));
            // It is saved and read again
            View widget = drawWidget(ArrivalsWidgetData.fromJson(data.toJson()), new int[]{250, 110});
            assertEquals(name[1], getText(widget, R.id.arrivals_widget_station));
            assertEquals("1007", getText(widget, R.id.arrivals_widget_station_number));
            assertEquals(View.VISIBLE, find(widget, R.id.arrivals_widget_station_number).getVisibility());
        }
    }

    /**
     * The metro stations have only an inner number of six digits
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void head_theInnerNumberOfTheMetroIsNotShown() {
        for (String[] metro : new String[][]{{"bg", "Метро"}, {"en", "Metro"}}) {
            Context context = createContext(metro[0], false);
            ArrivalsWidgetData data = new ArrivalsWidgetData(getStation("100001"), Collections.emptyList());
            for (int[] size : new int[][]{{110, 233}, {250, 110}, {360, 170}}) {
                data.updatedAt = 0;
                assertEquals(metro[1], getText(drawSigned(context, data, size), R.id.arrivals_widget_station_number));
            }
            data.updatedAt = System.currentTimeMillis();
            for (int[] size : new int[][]{{110, 233}, {250, 110}, {360, 170}}) {
                String text = getText(drawSigned(context, data, size), R.id.arrivals_widget_station_number);
                assertTrue(text, text.equals(metro[1]) || text.matches("(" + metro[1] + " · )?\\d{2}:\\d{2}"));
            }
        }
    }

    /**
     * The ending of a stop on request is in the small line, as in the lists of the application. The groups
     * of the search are still by the whole name
     */
    @Test
    public void settings_theNamesAreWithoutOnRequest() {
        for (String[] texts : new String[][]{{"bg", "ДЕТСКИ ДОМ"}, {"en", "DETSKI DOM"}}) {
            setLanguage(texts[0]);
            List<ArrivalsWidgetStation> found = new ArrayList<>();
            for (String number : new String[]{"0524", "0528", "0529"}) {
                found.add(ArrivalsWidgetStation.create(activity, Collections.singletonList(getStation(number))).get(0));
            }

            for (boolean areFavourites : new boolean[]{false, true}) {
                ArrivalsWidgetStationAdapter adapter = new ArrivalsWidgetStationAdapter(activity, found, areFavourites);
                for (int i = 0; i < found.size(); i++) {
                    View row = adapter.getView(i, null, new ListView(activity));
                    TextView header = row.findViewById(R.id.arrivals_widget_setup_header);
                    assertEquals(i == 0 || i == 1 && !areFavourites, header.getVisibility() == View.VISIBLE);
                    assertEquals(texts[1], areFavourites
                            ? getText(row, R.id.arrivals_widget_setup_name) : header.getText().toString());
                    String line = getText(row, R.id.arrivals_widget_setup_direction);
                    assertTrue(line, line.contains(found.get(i).direction));
                    assertEquals(line, i > 0, line.endsWith(" · " + activity.getString(R.string.app_station_on_request)));
                }
            }
        }
    }

    private void setLanguage(String language) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
    }

    private StationEntity getStation(String number) {
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        StationEntity station = stations.getStation(number);
        stations.close();
        return station;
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
        assertEquals("Ж.К. ДРУЖБА-2", Direction.getLastStation("Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2"));
        assertEquals("Ж.К. ЛЮЛИН-3 - УХО", Direction.getLastStation("Ж.К. ЛОЗЕНЕЦ - Ж.К. ЛЮЛИН-3 - УХО"));
        assertEquals("Ж.К. ЛОЗЕНЕЦ", Direction.getLastStation("Ж.К. ЛЮЛИН-3 - УХО - Ж.К. ЛОЗЕНЕЦ"));
        assertEquals("А - Б", Direction.getLastStation("⮕ А - Б"));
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

    /**
     * Only the chosen lines, in every size and with every type of the time. A small size has only the soonest one.
     */
    @Test
    public void arrivals_onlyTheChosenLines() {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Arrays.asList(
                createVehicle("11", VehicleTypeEnum.BUS), createVehicle("5", VehicleTypeEnum.TRAM)));
        data.updatedAt = System.currentTimeMillis();
        data.setArrivals(Arrays.asList(createVehicle("204", VehicleTypeEnum.BUS, getTime(2, "kk:mm")),
                createVehicle("11", VehicleTypeEnum.BUS, getTime(9, "kk:mm"), getTime(15, "kk:mm")),
                createVehicle("5", VehicleTypeEnum.TROLLEY, getTime(3, "kk:mm")),
                createVehicle("5", VehicleTypeEnum.TRAM, getTime(7, "kk:mm"), getTime(12, "kk:mm"))));

        List<String> numbers = new ArrayList<>();
        for (ArrivalsWidgetData.Arrival arrival : data.arrivals) {
            numbers.add(arrival.line + " " + arrival.type);
        }
        assertEquals(Arrays.asList("5 TRAM", "11 BUS", "5 TRAM", "11 BUS"), numbers);
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (int[] size : SIZES) {
                View widget = drawWidget(data, size);
                List<String> shown = new ArrayList<>();
                addTexts(shown, widget, R.id.arrivals_widget_line);
                assertEquals(timeType + " " + size[0] + "x" + size[1],
                        shown.size() == 1 ? Collections.singletonList("5") : Arrays.asList("11", "5"), shown);
            }
        }
    }

    private static void addTexts(List<String> texts, View view, int viewId) {
        if (view.getVisibility() != View.VISIBLE) {
            return;
        }
        if (view.getId() == viewId) {
            texts.add(((TextView) view).getText().toString());
        }
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            addTexts(texts, ((ViewGroup) view).getChildAt(i), viewId);
        }
    }

    /**
     * The letter of the saved line can be Latin or Cyrillic, it depends on the version of the stops
     */
    @Test
    public void arrivals_chosenLineWithTheOtherLetterX() {
        for (String[] numbers : new String[][]{{"X9", "\u04259"}, {"\u042543", "X43"}}) {
            ArrivalsWidgetData data = createData(createVehicle(numbers[0], VehicleTypeEnum.BUS), 10, 0,
                    createVehicle("9", VehicleTypeEnum.BUS, "10:01"),
                    createVehicle(numbers[1], VehicleTypeEnum.BUS, "10:02"));
            assertEquals(Collections.singletonList(numbers[1] + " 10:02"), getArrivals(data));
        }

        String station = TestSupport.query(activity, "SELECT STAT_NUMBER FROM SOF_STAT JOIN SOF_VEST"
                + " ON FK_VEST_STAT_ID = PK_STAT_ID JOIN SOF_VEHI ON FK_VEST_VEHI_ID = PK_VEHI_ID"
                + " WHERE VEHI_NUMBER = '\u04259'").get(0);
        ArrivalsWidgetStation chosen = ArrivalsWidgetStation.create(activity, Collections.singletonList(
                new StationEntity("1", station, "", "", "", VehicleTypeEnum.BTT, ""))).get(0);
        assertEquals("\u04259", chosen.findLine("X9", VehicleTypeEnum.BUS).getNumber());
    }

    @Test
    public void arrivals_afterMidnightAreOnTheNextDay() {
        ArrivalsWidgetData data = createData(null, 23, 50,
                createVehicle("N1", VehicleTypeEnum.BUS, "23:50", "24:05"));

        assertEquals(Arrays.asList("N1 23:50", "N1 00:05"), getArrivals(data));
        assertEquals(15 * 60 * 1000, data.arrivals.get(1).time - data.arrivals.get(0).time);
    }

    /**
     * The site shows a vehicle that is late with the time from before the midnight
     */
    @Test
    public void arrivals_lateVehicleFromBeforeMidnightIsOnThePreviousDay() {
        ArrivalsWidgetData data = createData(null, 0, 1,
                createVehicle("N1", VehicleTypeEnum.BUS, "24:05", "23:59"));

        assertEquals(Arrays.asList("N1 23:59", "N1 00:05"), getArrivals(data));
        assertEquals(6 * 60 * 1000, data.arrivals.get(1).time - data.arrivals.get(0).time);
        assertTrue(data.arrivals.get(0).time < data.updatedAt);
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

    /**
     * On the last Sunday of October the hour from 03:00 to 03:59 comes twice
     */
    @Test
    public void arrivals_whenTheClockGoesBack() {
        // In the first of both hours
        assertEquals(10, getMinutes("2026-10-25T02:50+03:00", "03:00"));
        assertEquals(10, getMinutes("2026-10-25T03:00+03:00", "03:10"));
        assertEquals(0, getMinutes("2026-10-25T03:50+03:00", "03:50"));
        assertEquals(10, getMinutes("2026-10-25T03:50+03:00", "03:00"));
        assertEquals(75, getMinutes("2026-10-25T03:50+03:00", "04:05"));

        // In the second one
        assertEquals(0, getMinutes("2026-10-25T03:00+02:00", "03:00"));
        assertEquals(10, getMinutes("2026-10-25T03:00+02:00", "03:10"));
        assertEquals(-2, getMinutes("2026-10-25T03:50+02:00", "03:48"));
        assertEquals(15, getMinutes("2026-10-25T03:50+02:00", "04:05"));

        // The day before, late in the longer day and the day after
        assertEquals(4 * 60 + 10, getMinutes("2026-10-24T23:00+03:00", "03:10"));
        assertEquals(-10, getMinutes("2026-10-25T00:05+03:00", "23:55"));
        assertEquals(-10, getMinutes("2026-10-26T00:05+02:00", "23:55"));
        assertEquals(10, getMinutes("2026-10-26T03:00+02:00", "03:10"));
    }

    /**
     * On the last Sunday of March the clock goes from 03:00 to 04:00
     */
    @Test
    public void arrivals_whenTheClockGoesForward() {
        assertEquals(20, getMinutes("2026-03-29T02:50+02:00", "04:10"));
        assertEquals(10, getMinutes("2026-03-29T04:00+03:00", "04:10"));
        assertEquals(-10, getMinutes("2026-03-29T00:05+02:00", "23:55"));
        assertEquals(15, getMinutes("2026-03-29T23:50+03:00", "24:05"));
        assertEquals(-10, getMinutes("2026-03-30T00:05+03:00", "23:55"));
        assertEquals(10, getMinutes("2026-03-30T03:00+03:00", "03:10"));
    }

    /**
     * Get the minutes from the load of the widget to a vehicle
     */
    private static long getMinutes(String updatedAt, String time) {
        TimeZone defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Sofia"));
        try {
            ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Collections.emptyList());
            data.updatedAt = OffsetDateTime.parse(updatedAt).toInstant().toEpochMilli() + 30000;
            data.setArrivals(Collections.singletonList(createVehicle("N1", VehicleTypeEnum.BUS, time)));
            return (data.arrivals.get(0).time - data.updatedAt + 30000) / 60000;
        } finally {
            TimeZone.setDefault(defaultTimeZone);
        }
    }

    /**
     * The number of the station is wrong, so there is an error before the request to the site
     */
    @Test
    public void load_errorHidesTheArrivalsOnlyIfTheUserWaitsForIt() {
        ArrivalsWidgetData data = new ArrivalsWidgetData(new StationEntity(
                "1", "ГРЕШКА", "ТЕСТ", "", "", VehicleTypeEnum.METRO1, ""), Collections.emptyList());
        data.updatedAt = System.currentTimeMillis() - 5 * 60 * 1000;
        long updatedAt = data.updatedAt;
        data.setArrivals(Collections.singletonList(
                createVehicle("204", VehicleTypeEnum.BUS, getTime(10, "kk:mm"))));

        data.load(activity, false);
        assertEquals(1, data.arrivals.size());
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
        assertEquals("204", ArrivalsWidgetData.fromJson(json).lines.get(0).number);
    }

    /**
     * A widget that was saved when only one line could be chosen, and one with all lines from that time
     */
    @Test
    public void data_ofAnOldWidgetKeepsItsLine() {
        String station = "{\"station\":" + new Gson().toJson(STATION) + ",\"arrivals\":[],\"updatedAt\":5";
        ArrivalsWidgetData one = ArrivalsWidgetData.fromJson(station + ",\"line\":\"5\",\"lineType\":\"TRAM\"}");
        ArrivalsWidgetData all = ArrivalsWidgetData.fromJson(station + "}");

        for (ArrivalsWidgetData data : new ArrivalsWidgetData[]{one, ArrivalsWidgetData.fromJson(one.toJson())}) {
            assertEquals(1, data.lines.size());
            assertTrue(data.isFor(STATION, TestSupport.toLines(createVehicle("5", VehicleTypeEnum.TRAM))));
            assertFalse(data.isFor(STATION, TestSupport.toLines(createVehicle("5", VehicleTypeEnum.TROLLEY))));
            assertFalse(data.isFor(STATION, Collections.emptyList()));
            assertEquals(5, data.updatedAt);
        }
        assertTrue(all.isFor(STATION, Collections.emptyList()));
        assertTrue(ArrivalsWidgetData.fromJson(all.toJson()).lines.isEmpty());
    }

    @Test
    public void data_theChosenLinesAreTheSameInAnyOrder() {
        VehicleEntity bus = createVehicle("5", VehicleTypeEnum.BUS);
        VehicleEntity tram = createVehicle("5", VehicleTypeEnum.TRAM);
        VehicleEntity trolley = createVehicle("5", VehicleTypeEnum.TROLLEY);
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Arrays.asList(bus, tram));

        assertTrue(data.isFor(STATION, Arrays.asList(tram, bus)));
        assertFalse(data.isFor(STATION, Arrays.asList(tram, trolley)));
        assertFalse(data.isFor(STATION, Collections.singletonList(bus)));
        assertFalse(data.isFor(STATION, Arrays.asList(bus, tram, trolley)));
        assertFalse(data.isFor(getStation("0682"), Arrays.asList(bus, tram)));
    }

    @Test
    public void widget_remainingTime() {
        View widget = drawWidget(280, 233);

        assertEquals("ПЛ. ОРЛОВ МОСТ", getText(widget, R.id.arrivals_widget_station));
        assertEquals("1287", getText(widget, R.id.arrivals_widget_station_number));
        assertEquals("204", getText(widget, R.id.arrivals_widget_line));
        assertEquals("5", getText(widget, R.id.arrivals_widget_minutes));
        assertEquals("12\n40", getText(widget, R.id.arrivals_widget_later));
        assertNull(getText(widget, R.id.arrivals_widget_time));
    }

    /**
     * In a narrow widget there is space only for two digits, and another number is a wrong time
     */
    @Test
    public void widget_threeDigitsAreWholeOrMissing() {
        VehicleEntity[] lines = new VehicleEntity[4];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = createVehicle(String.valueOf(204 + i), VehicleTypeEnum.BUS,
                    getTime(10, "kk:mm"), getTime(12, "kk:mm"), getTime(130, "kk:mm"));
        }

        Set<String> shown = new HashSet<>();
        for (int height : new int[]{100, 233}) {
            for (int width = 104; width <= 400; width++) {
                String later = getText(drawWidget(width, height, false, lines), R.id.arrivals_widget_later);
                shown.addAll(Arrays.asList(String.valueOf(later).split("\\D+")));
            }
        }

        shown.remove("");
        assertEquals(new HashSet<>(Arrays.asList("12", "130")), shown);
    }

    @Test
    public void widget_timeOfArrival() {
        setTimeType(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL);
        View widget = drawWidget(280, 233);

        assertEquals(getTime(5, "HH:mm"), getText(widget, R.id.arrivals_widget_minutes));
        assertNull(getText(widget, R.id.arrivals_widget_time));
    }

    @Test
    public void widget_bothTimes() {
        setTimeType("timeBoth");
        View widget = drawWidget(280, 233);

        assertEquals("5", getText(widget, R.id.arrivals_widget_minutes));
        assertEquals(getTime(5, ":mm"), getText(widget, R.id.arrivals_widget_time));
    }

    @Test
    public void widget_smallestSizeHasNoTitle() {
        View widget = drawWidget(110, 74);

        assertNull(getText(widget, R.id.arrivals_widget_station));
        assertEquals("5", getText(widget, R.id.arrivals_widget_minutes));
    }

    /**
     * The other sizes show the time of the last update
     */
    @Test
    public void errorSign_isShownIfThereIsNoTitle() {
        List<int[]> sizes = new ArrayList<>(Arrays.asList(SIZES));
        sizes.addAll(Arrays.asList(NO_TITLE_SIZES));
        for (int[] size : sizes) {
            String message = size[0] + "x" + size[1];
            ArrivalsWidgetData data = createData(createVehicle("204", VehicleTypeEnum.BUS, getTime(5, "kk:mm")),
                    createVehicle("94", VehicleTypeEnum.BUS, getTime(6, "kk:mm")));
            assertNull(message, find(drawWidget(data, size), R.id.arrivals_widget_error));

            data.errors = 1;
            data.shortMessage = "Няма интернет";
            View widget = drawWidget(data, size);
            View sign = find(widget, R.id.arrivals_widget_error);
            assertEquals(message, find(widget, R.id.arrivals_widget_refresh) == null, sign != null);
            List<String> shown = new ArrayList<>();
            addTexts(shown, widget, R.id.arrivals_widget_minutes);
            assertEquals(message, shown.size() == 1 ? Collections.singletonList("5") : Arrays.asList("6", "5"), shown);
            if (sign != null) {
                assertEquals("Няма интернет, Информация към " + getTime(0, "HH:mm"), sign.getContentDescription());
                assertNotNull(((ImageView) sign).getDrawable());
                assertNotNull(((ImageView) sign).getColorFilter());
            }

            // The message is shown in place of the arrivals
            data.arrivals.clear();
            data.message = "Няма интернет";
            widget = drawWidget(data, size);
            assertNull(message, find(widget, R.id.arrivals_widget_error));
            assertEquals("Няма интернет", getText(widget, R.id.arrivals_widget_text));
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void errorSign_leavesSpaceForTheTexts() {
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (boolean hasSameNumbers : new boolean[]{false, true}) {
                for (int[] size : NO_TITLE_SIZES) {
                    ArrivalsWidgetData data = createData(
                            createVehicle("304", VehicleTypeEnum.BUS, getTime(5, "kk:mm"), getTime(12, "kk:mm")),
                            createVehicle("11", VehicleTypeEnum.TRAM, getTime(6, "kk:mm"), getTime(130, "kk:mm")),
                            createVehicle("11", VehicleTypeEnum.BUS, getTime(27, "kk:mm"), getTime(40, "kk:mm")));
                    data.hasSameNumbers = hasSameNumbers;
                    data.errors = 1;
                    View widget = drawWidget(data, size);
                    layout(widget, size);
                    String message = timeType + " " + size[0] + "x" + size[1] + " " + hasSameNumbers;
                    assertTextsAreWhole(message, widget);
                    View sign = widget.findViewById(R.id.arrivals_widget_error);
                    assertTrue(message, sign.getWidth() == 13 && sign.getHeight() >= 12);
                }
            }
        }
    }

    @Test
    public void screenReader_saysTheTypeAndTheMinutes() {
        // The direction is said if it is visible, and always for the metro
        assertEquals("Автобус 204 към ТЕСТ след 5, 12, 40 минути", getDescription(drawWidget(280, 233)));
        assertEquals("Автобус 204 след 5, 12, 40 минути", getDescription(drawWidget(110, 74)));
        assertEquals("Трамвай 5 след 1 минута", getDescription(drawWidget(110, 233, false,
                createVehicle("5", VehicleTypeEnum.TRAM, getTime(1, "kk:mm")))));
        assertEquals("Метро M1 към ТЕСТ след 0, 21 минути", getDescription(drawWidget(110, 233, false,
                createVehicle("M1", VehicleTypeEnum.METRO1, getTime(0, "kk:mm"), getTime(21, "kk:mm")))));
        assertNull(find(drawWidget(280, 233), R.id.arrivals_widget_minutes).getContentDescription());
    }

    @Test
    public void screenReader_saysTheChosenTypeOfTheTime() {
        setTimeType(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL);
        String times = getTime(5, "HH:mm") + ", " + getTime(12, "HH:mm") + ", " + getTime(40, "HH:mm");
        assertEquals("Автобус 204 в " + times, getDescription(drawWidget(110, 74)));

        setTimeType("timeBoth");
        assertEquals("Автобус 204 след 5, 12, 40 минути в " + times, getDescription(drawWidget(110, 74)));
    }

    /**
     * At some stops a bus and a tram have the same number, and only one of them may be expected
     */
    @Test
    public void icon_isShownInEverySizeForTheSameNumbers() {
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (int[] size : SIZES) {
                String message = timeType + " " + size[0] + "x" + size[1];
                View widget = drawWidget(size[0], size[1], true,
                        createVehicle("11", VehicleTypeEnum.TRAM, getTime(5, "kk:mm")));
                assertNotNull(message, find(widget, R.id.arrivals_widget_icon));
            }
        }

        setTimeType(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE);
        assertNull(find(drawWidget(110, 233), R.id.arrivals_widget_icon));
        assertNull(find(drawWidget(200, 100), R.id.arrivals_widget_icon));
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void icon_leavesSpaceForTheTexts() {
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (int[] size : SIZES) {
                View widget = drawWidget(size[0], size[1], true,
                        createVehicle("11", VehicleTypeEnum.TRAM, getTime(5, "kk:mm"), getTime(12, "kk:mm")),
                        createVehicle("11", VehicleTypeEnum.BUS, getTime(6, "kk:mm"), getTime(130, "kk:mm")),
                        createVehicle("304", VehicleTypeEnum.BUS, getTime(27, "kk:mm"), getTime(40, "kk:mm")));
                layout(widget, size);
                assertTextsAreWhole(timeType + " " + size[0] + "x" + size[1], widget);
            }
        }
    }

    /**
     * The text of the time is longer than the minutes, so there is less space for the line
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void line_isWholeInEveryWidth() {
        List<String> cut = new ArrayList<>();
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (float fontScale : new float[]{1, 1.3f, 2}) {
                Configuration configuration = new Configuration(activity.getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                for (int height : new int[]{60, 100, 129, 140, 233}) {
                    for (int width = 100; width <= 400; width++) {
                        int[] size = {width, (int) (height * fontScale)};
                        View widget = createRenderer(context, createData(
                                createVehicle("304", VehicleTypeEnum.BUS, getTime(5, "kk:mm")),
                                createVehicle("404", VehicleTypeEnum.BUS, getTime(6, "kk:mm"))), size[0], size[1])
                                .createViews(1).apply(context, new FrameLayout(activity));
                        layout(widget, size);
                        TextView line = (TextView) find(widget, R.id.arrivals_widget_line);
                        if (line.getPaint().measureText("304") > line.getWidth() + 1) {
                            cut.add(timeType + " " + fontScale + " " + size[0] + "x" + size[1]);
                        }
                    }
                }
            }
        }
        assertEquals(Collections.emptyList(), cut);
    }

    /**
     * The narrow widget has the number of the line and the next vehicle on the same row. It can be
     * made as narrow as 100dp.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void narrowWidget_everyTextIsWhole() {
        Set<String> cut = new TreeSet<>();
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (float fontScale : new float[]{1, 1.3f, 2}) {
                Configuration configuration = new Configuration(activity.getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                for (int flags = 0; flags < 4; flags++) {
                    ArrivalsWidgetData data = createData(
                            createVehicle("304", VehicleTypeEnum.BUS, getTime(5, "kk:mm"), getTime(12, "kk:mm")),
                            createVehicle("M1", VehicleTypeEnum.METRO1, getTime(6, "kk:mm"), getTime(130, "kk:mm")));
                    data.hasSameNumbers = flags % 2 == 1;
                    data.errors = flags / 2;
                    for (int width = 100; width < 150 * fontScale; width++) {
                        int[] size = {width, (int) (74 * fontScale)};
                        View widget = createRenderer(context, data, size[0], size[1])
                                .createViews(1).apply(context, new FrameLayout(activity));
                        layout(widget, size);
                        addCutTexts(cut, timeType + " " + fontScale + " " + flags, widget);
                    }
                }
            }
        }
        assertEquals(Collections.emptySet(), cut);
    }

    /**
     * Find the visible texts that are wider than their view, or are outside of the row
     */
    private static void addCutTexts(Set<String> cut, String message, View view) {
        if (view.getVisibility() != View.VISIBLE) {
            return;
        }
        if (view instanceof TextView && view.getId() != R.id.arrivals_widget_direction
                && ((TextView) view).length() > 0) {
            TextView textView = (TextView) view;
            if (textView.getPaint().measureText(textView.getText().toString())
                    > textView.getWidth() - textView.getPaddingLeft() - textView.getPaddingRight()
                    || textView.getRight() > ((View) textView.getParent()).getWidth()) {
                cut.add(message + " " + textView.getResources().getResourceEntryName(textView.getId())
                        + " " + textView.getText());
            }
        }
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            addCutTexts(cut, message, ((ViewGroup) view).getChildAt(i));
        }
    }

    /**
     * What fits is still shown in its usual size
     */
    @Test
    public void narrowWidget_theNextVehicleIsShownIfItFits() {
        View widget = drawWidget(110, 74);
        assertEquals("12", getText(widget, R.id.arrivals_widget_later));
        assertEquals(13, ((TextView) find(widget, R.id.arrivals_widget_line)).getTextSize(), 0.01f);

        setTimeType("timeBoth");
        assertEquals(getTime(5, ":mm"), getText(drawWidget(110, 74), R.id.arrivals_widget_time));
    }

    /**
     * The standard width with exact times and two columns of tiles: the icons are left out, so the number of
     * a line is whole. Densities round the sizes differently, and this one needs it.
     */
    @Test
    @Config(qualifiers = "xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void tileWithTheHour_theNumberIsWholeAtTheStandardWidth() {
        setTimeType(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL);
        View widget = drawWidget(250, 140, false,
                createVehicle("304", VehicleTypeEnum.BUS, getTime(5, "kk:mm")),
                createVehicle("Х10", VehicleTypeEnum.BUS, getTime(6, "kk:mm")),
                createVehicle("204", VehicleTypeEnum.BUS, getTime(7, "kk:mm")),
                createVehicle("5", VehicleTypeEnum.TRAM, getTime(8, "kk:mm")));
        layout(widget, new int[]{500, 280});
        List<String> cut = new ArrayList<>();
        ViewGroup rows = (ViewGroup) find(widget, R.id.arrivals_widget_rows);
        for (int i = 0; i < rows.getChildCount(); i++) {
            ViewGroup row = (ViewGroup) rows.getChildAt(i);
            for (int j = 0; j < row.getChildCount(); j++) {
                TextView view = (TextView) find(row.getChildAt(j), R.id.arrivals_widget_line);
                if (view.getLayout().getLineEnd(0) < view.length()) {
                    cut.add(view.getText().toString());
                }
            }
        }
        assertEquals(cut.toString(), 0, cut.size());
    }

    /**
     * There are two lines next to each other when both fit
     */
    @Test
    public void line_takesTheWholeWidthOnlyIfItIsNeeded() {
        setTimeType(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL);
        assertEquals(1, getColumns(150, "304"));
        assertEquals(1, getColumns(167, "304"));
        assertEquals(2, getColumns(172, "304"));
        assertEquals(2, getColumns(160, "94"));

        setTimeType(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE);
        assertEquals(2, getColumns(150, "304"));
    }

    private int getColumns(int width, String line) {
        View widget = drawWidget(width, 100, false,
                createVehicle(line, VehicleTypeEnum.BUS, getTime(5, "kk:mm")),
                createVehicle("5", VehicleTypeEnum.TRAM, getTime(6, "kk:mm")));
        return ((ViewGroup) find(widget, R.id.arrivals_widget_row)).getChildCount();
    }

    /**
     * The launcher changes its mode before the widget is drawn again
     */
    @Test
    public void darkModeBeforeAndroid12_everythingIsFromTheModeOfTheDrawing() {
        int sdk = Build.VERSION.SDK_INT;
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", Build.VERSION_CODES.R);
        try {
            for (boolean isNight : new boolean[]{false, true}) {
                for (int[] size : new int[][]{{110, 233}, {280, 233}}) {
                    assertMode(createContext("bg", isNight), createContext("bg", !isNight), isNight, size);
                }
            }
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdk);
        }
    }

    @Test
    public void darkMode_everythingIsFromTheModeOfTheLauncher() {
        for (boolean isNight : new boolean[]{false, true}) {
            assertMode(createContext("bg", !isNight), createContext("bg", isNight), isNight, new int[]{280, 233});
        }
    }

    private void assertMode(Context widgetContext, Context launcherContext, boolean isNight, int[] size) {
        Context expected = createContext("bg", isNight);
        int text = expected.getColor(R.color.arrivals_widget_text);
        int secondaryText = expected.getColor(R.color.arrivals_widget_secondary_text);
        for (VehicleEntity[] vehicles : new VehicleEntity[][]{{}, {createVehicle(
                "204", VehicleTypeEnum.BUS, getTime(5, "kk:mm"), getTime(12, "kk:mm"))}}) {
            View widget = createRenderer(widgetContext, createData(vehicles), size[0], size[1])
                    .createViews(1).apply(launcherContext, new FrameLayout(activity));

            assertEquals(expected.getColor(R.color.arrivals_widget_background),
                    ((GradientDrawable) widget.getBackground()).getColor().getDefaultColor());
            assertEquals(text, getColor(widget, R.id.arrivals_widget_station));
            assertEquals(secondaryText, getColor(widget, R.id.arrivals_widget_station_number));
            assertEquals(secondaryText, getColor(widget, R.id.arrivals_widget_refresh));
            assertEquals(text, getColor(widget, vehicles.length == 0
                    ? R.id.arrivals_widget_text : R.id.arrivals_widget_minutes));

            Drawable icon = ((TextView) find(widget, R.id.arrivals_widget_refresh)).getCompoundDrawables()[2];
            Integer iconId = shadowOf(icon).getCreatedFromResId();
            assertEquals(Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                    ? isNight ? R.drawable.arrivals_widget_refresh_dark : R.drawable.arrivals_widget_refresh_light
                    : R.drawable.arrivals_widget_refresh, iconId.intValue());
        }
    }

    private static int getColor(View widget, int viewId) {
        return ((TextView) find(widget, viewId)).getCurrentTextColor();
    }

    private Context createContext(String language, boolean isNight) {
        Configuration configuration = new Configuration(activity.getResources().getConfiguration());
        configuration.setLocale(new Locale(language));
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (isNight ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return activity.createConfigurationContext(configuration);
    }

    /**
     * A message is whole: no word of it is on two rows and no row is missing
     */
    @Test
    @Config(qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void message_isWholeInEverySize() {
        int[][] messages = {{R.string.app_internet_error, R.string.arrivals_widget_internet_error_short},
                {R.string.app_site_error, R.string.arrivals_widget_site_error_short},
                {R.string.arrivals_widget_no_arrivals, R.string.arrivals_widget_no_arrivals_short},
                {R.string.app_station_number_changed, R.string.arrivals_widget_number_changed_short}};
        for (String language : new String[]{"bg", "en"}) {
            Context context = createContext(language, false);
            for (int[] ids : messages) {
                ArrivalsWidgetData data = createData();
                data.message = Html.fromHtml(context.getString(ids[0], "ПЛ. ОРЛОВ МОСТ (1287)")).toString();
                data.shortMessage = context.getString(ids[1]);
                for (int[] size : SIZES) {
                    View widget = createRenderer(context, data, size[0], size[1])
                            .createViews(1).apply(context, new FrameLayout(activity));
                    layout(widget, new int[]{size[0] * 3, size[1] * 3});
                    TextView view = widget.findViewById(R.id.arrivals_widget_text);
                    assertTrue(size[0] + "x" + size[1] + ": " + view.getText(), isWhole(view));
                    if (size[0] >= 280 && size[1] >= 125) {
                        assertEquals(data.message, view.getText().toString());
                    }
                }
            }
        }

        assertTheTapOfTheBatterySaverIsWhole();
    }

    /**
     * A narrow and high widget with a larger font has place for all rows of a long message, but not for its
     * longest word, so the short one is shown
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void message_noWordOfALongOneIsCut() {
        assertNoWordOfALongMessageIsCut();
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void message_noWordOfALongOneIsCutOnAScreenOf480Dpi() {
        assertNoWordOfALongMessageIsCut();
    }

    private void assertNoWordOfALongMessageIsCut() {
        int density = (int) activity.getResources().getDisplayMetrics().density;
        int[][] messages = {{R.string.app_internet_error, R.string.arrivals_widget_internet_error_short},
                {R.string.app_site_error, R.string.arrivals_widget_site_error_short},
                {R.string.arrivals_widget_no_arrivals, R.string.arrivals_widget_no_arrivals_short},
                {R.string.app_station_number_changed, R.string.arrivals_widget_number_changed_short}};
        List<String> cut = new ArrayList<>();
        for (String language : new String[]{"bg", "en"}) {
            for (float fontScale : new float[]{1.15f, 1.3f}) {
                Configuration configuration = new Configuration(createContext(language, false)
                        .getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                for (int[] ids : messages) {
                    ArrivalsWidgetData data = createData();
                    data.message = Html.fromHtml(context.getString(ids[0], "ПЛ. ОРЛОВ МОСТ (1287)")).toString();
                    data.shortMessage = context.getString(ids[1]);
                    for (int width = 100; width <= 150; width++) {
                        for (int height : new int[]{320, 362, 400}) {
                            View widget = createRenderer(context, data, width, height)
                                    .createViews(1).apply(context, new FrameLayout(activity));
                            layout(widget, new int[]{width * density, height * density});
                            TextView view = widget.findViewById(R.id.arrivals_widget_text);
                            if (!isWhole(view)) {
                                cut.add(language + " " + fontScale + " " + width + "x" + height + " " + view.getText());
                            }
                        }
                    }
                }
            }
        }
        assertEquals(cut.size() + " cut: " + cut, 0, cut.size());
    }

    /**
     * The message of the battery saver is short where the long one has no place. It is whole in all sizes and font
     * scales and not smaller than 11 sp. Only the short Bulgarian word at the largest font has no place in the
     * narrowest widgets, and these sizes should not grow.
     */
    private void assertTheTapOfTheBatterySaverIsWhole() {
        shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE)).setIsPowerSaveMode(true);
        List<String> cut = new ArrayList<>();
        for (String language : new String[]{"bg", "en"}) {
            for (float fontScale : new float[]{1, 1.3f, 2}) {
                Configuration configuration = new Configuration(createContext(language, false)
                        .getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                String longText = context.getString(R.string.arrivals_widget_tap);
                String shortText = context.getString(R.string.arrivals_widget_tap_short);
                float smallest = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
                        context.getResources().getDisplayMetrics());
                for (int width : new int[]{100, 104, 110, 120, 149, 150, 180, 200, 250, 300, 360, 400}) {
                    for (int height : new int[]{50, 60, 68, 74, 90, 100, 110, 115, 129, 130, 170, 233, 400}) {
                        View widget = createRenderer(context, new ArrivalsWidgetData(STATION, Collections.emptyList()), width, height)
                                .createViews(1).apply(context, new FrameLayout(activity));
                        layout(widget, new int[]{width * 3, height * 3});

                        TextView view = widget.findViewById(R.id.arrivals_widget_text);
                        String text = view.getText().toString();
                        String message = language + " " + fontScale + " " + width + "x" + height + " " + text;
                        assertTrue(message, text.equals(longText) || text.equals(shortText));
                        if (width >= 360 && height >= 233) {
                            assertEquals(message, longText, text);
                        } else if ("bg".equals(language) && fontScale == 1 && width <= 120) {
                            // Its longest word is wider than these widgets
                            assertEquals(message, shortText, text);
                        }
                        assertTrue(message + " " + view.getTextSize(), view.getTextSize() >= smallest - 0.01f);
                        boolean hasNoPlace = "bg".equals(language) && fontScale == 2 && width <= 120;
                        if (!hasNoPlace && !isWhole(view)) {
                            cut.add(message);
                        }
                    }
                }
            }
        }
        assertEquals(cut.toString(), 0, cut.size());
    }

    private static boolean isWhole(TextView view) {
        Layout layout = view.getLayout();
        if (layout.getHeight() > view.getHeight() - view.getPaddingTop() - view.getPaddingBottom()) {
            return false;
        }
        for (int i = 0; i < layout.getLineCount(); i++) {
            boolean isInsideAWord = i < layout.getLineCount() - 1
                    && !Character.isWhitespace(view.getText().charAt(layout.getLineEnd(i) - 1));
            if (isInsideAWord || layout.getEllipsisCount(i) > 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * With a large font the head of the widget is higher, so its texts are not cut
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void head_growsWithTheFont() {
        for (float fontScale : new float[]{1, 1.3f, 2}) {
            Configuration configuration = new Configuration(activity.getResources().getConfiguration());
            configuration.fontScale = fontScale;
            Context context = activity.createConfigurationContext(configuration);
            for (int[] size : new int[][]{{400, 233}, {190, 400}}) {
                View widget = createRenderer(context, createData(), size[0], size[1])
                        .createViews(1).apply(context, new FrameLayout(activity));
                layout(widget, size);
                for (int id : new int[]{R.id.arrivals_widget_station,
                        R.id.arrivals_widget_station_number, R.id.arrivals_widget_refresh}) {
                    TextView view = widget.findViewById(id);
                    if (view.getVisibility() == View.VISIBLE && view.length() > 0) {
                        assertTrue(fontScale + " " + size[0] + ": " + view.getText(), view.getLayout().getHeight()
                                <= view.getHeight() - view.getPaddingTop() - view.getPaddingBottom());
                    }
                }
            }
        }
    }

    /**
     * In the narrowest widgets the number of the stop and the hour don't fit together, so only
     * the hour is shown
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void narrowHead_theHourIsWholeAndTheNumberOnlyIfItFits() {
        assertNarrowHeads(106);
    }

    /**
     * On the denser screens the size of a text is rounded to whole pixels, and the paddings too
     */
    @Test
    @Config(qualifiers = "hdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void narrowHead_theHourIsWholeOnAScreenOf240Dpi() {
        assertNarrowHeads(110);
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void narrowHead_theHourIsWholeOnAScreenOf480Dpi() {
        assertNarrowHeads(108);
    }

    /**
     * @param numberWidth the smallest width in dp with the number of the stop at the normal font
     */
    private void assertNarrowHeads(int numberWidth) {
        float density = activity.getResources().getDisplayMetrics().density;
        for (float fontScale : new float[]{1, 1.3f, 2}) {
            Configuration configuration = new Configuration(activity.getResources().getConfiguration());
            configuration.fontScale = fontScale;
            Context context = activity.createConfigurationContext(configuration);
            for (int width = 100; width < 150 * fontScale; width++) {
                int[] size = {width, (int) (233 * fontScale)};
                ArrivalsWidgetData data = createData();
                View widget = createRenderer(context, data, size[0], size[1])
                        .createViews(1).apply(context, new FrameLayout(activity));
                layout(widget, new int[]{Math.round(size[0] * density), Math.round(size[1] * density)});
                TextView view = widget.findViewById(R.id.arrivals_widget_station_number);
                String text = view.getText().toString();
                String message = fontScale + " " + width + ": " + text;
                assertTrue(message, view.getPaint().measureText(text) <= view.getWidth());
                assertEquals(message, 1, view.getLayout().getLineCount());
                assertTrue(message, text.endsWith(
                        new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(data.updatedAt))));
                if (fontScale == 1) {
                    assertEquals(message, width >= numberWidth, text.startsWith("1287 · "));
                } else if (fontScale == 2 && width == 100) {
                    assertFalse(message, text.startsWith("1287"));
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_isOnlyWhereThereIsAPlaceForIt() {
        // Without a head, or without a place for two areas of a tap and the name of the stop
        for (int[] size : new int[][]{{104, 74}, {110, 233}, {150, 100}, {180, 100}, {180, 233}, {250, 60}}) {
            assertNull(size[0] + "x" + size[1], findSign(drawSigned(activity, createData(), size)));
        }
        for (int[] size : new int[][]{{200, 68}, {200, 100}, {200, 233}, {250, 110}, {400, 233}}) {
            assertNotNull(size[0] + "x" + size[1], findSign(drawSigned(activity, createData(), size)));
        }

        // With a large font it is drawn as a narrow widget, but there is a place in it
        assertNotNull(findSign(drawSigned(createFontContext(2), createData(), new int[]{250, 400})));
    }

    @Test
    public void sign_isNotShownForTheMetro() {
        StationEntity station = new StationEntity("1", "3309", "СУ СВ. КЛИМЕНТ ОХРИДСКИ", "", "",
                VehicleTypeEnum.METRO1, "");
        ArrivalsWidgetData data = new ArrivalsWidgetData(station, Collections.emptyList());
        data.updatedAt = System.currentTimeMillis();
        ArrivalsWidgetLive.turnOn(activity, 1);

        for (int[] size : new int[][]{{250, 110}, {400, 233}}) {
            View widget = drawSigned(activity, data, size);
            assertNull(findSign(widget));
            assertNull(find(widget, R.id.arrivals_widget_live_dot));
        }
    }

    @Test
    public void sign_isShownAlsoWithoutVehiclesAndAfterAnError() {
        ArrivalsWidgetData data = createData();
        assertNotNull(findSign(drawSigned(activity, data, new int[]{250, 110})));
        data.errors = 2;
        data.message = "Няма интернет";
        data.shortMessage = data.message;
        assertNotNull(findSign(drawSigned(activity, data, new int[]{250, 110})));
    }

    @Test
    public void sign_hasWordsInTheWideWidgets() {
        String[][] words = {{"bg", "На живо", "до %s", "На живо до %s"}, {"en", "Live", "until %s", "Live until %s"}};
        for (String[] language : words) {
            Context context = createContext(language[0], false);
            ArrivalsWidgetLive.turnOff(activity, 1);
            assertEquals(language[1], getText(drawSigned(context, createData(), new int[]{299, 233}),
                    R.id.arrivals_widget_live_words));
            assertEquals(language[1], getText(drawSigned(context, createData(), new int[]{300, 233}),
                    R.id.arrivals_widget_live_words));

            String before = getTime(60, "HH:mm");
            ArrivalsWidgetLive.turnOn(activity, 1);
            assertEquals(language[1], getText(drawSigned(context, createData(), new int[]{299, 233}),
                    R.id.arrivals_widget_live_words));
            String shorter = getText(drawSigned(context, createData(), new int[]{300, 233}),
                    R.id.arrivals_widget_live_words);
            String longer = getText(drawSigned(context, createData(), new int[]{360, 233}),
                    R.id.arrivals_widget_live_words);
            String after = getTime(60, "HH:mm");
            assertTrue(shorter, shorter.equals(String.format(language[2], before))
                    || shorter.equals(String.format(language[2], after)));
            assertTrue(longer, longer.equals(String.format(language[3], before))
                    || longer.equals(String.format(language[3], after)));
        }
    }

    /**
     * Turning the mode on does not change the name of the stop and its number
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_theNameStaysWhenTheModeIsTurnedOn() {
        for (float fontScale : new float[]{1, 1.3f, 2}) {
            for (int width = 100; width <= 760; width += 5) {
                int[] size = {width, (int) (233 * fontScale)};
                ArrivalsWidgetLive.turnOff(activity, 1);
                View off = drawSigned(createFontContext(fontScale), createData(), size);
                ArrivalsWidgetLive.turnOn(activity, 1);
                View on = drawSigned(createFontContext(fontScale), createData(), size);
                String message = fontScale + " " + width;
                assertEquals(message, STATION.getName(), getText(on, R.id.arrivals_widget_station));
                assertEquals(message, getText(off, R.id.arrivals_widget_station_number),
                        getText(on, R.id.arrivals_widget_station_number));
            }
        }
    }

    @Test
    public void sign_saysItsStateToAScreenReader() {
        String[][] texts = {
                {"bg", "На живо, изключено. Докоснете, за да включите за един час.",
                        "На живо, включено до %s. Докоснете, за да изключите."},
                {"en", "Live, off. Tap to turn on for one hour.", "Live, on until %s. Tap to turn off."}};
        for (String[] language : texts) {
            Context context = createContext(language[0], false);
            ArrivalsWidgetLive.turnOff(activity, 1);
            View off = findSign(drawSigned(context, createData(), new int[]{250, 110}));
            assertEquals(language[1], off.getContentDescription().toString());

            String before = getTime(60, "HH:mm");
            ArrivalsWidgetLive.turnOn(activity, 1);
            String on = findSign(drawSigned(context, createData(), new int[]{250, 110}))
                    .getContentDescription().toString();
            assertTrue(on, on.equals(String.format(language[2], before))
                    || on.equals(String.format(language[2], getTime(60, "HH:mm"))));
        }
    }

    /**
     * On and off differ without the color: the sign is full and has one more pair of arcs
     */
    @Test
    @Config(qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_onAndOffHaveDifferentShapes() {
        int off = countInk(R.drawable.arrivals_widget_live_off);
        int on = countInk(R.drawable.arrivals_widget_live_on);
        assertTrue(off + " " + on, on >= off * 1.3);

        int[][] icons = {{220, R.drawable.arrivals_widget_live_off, R.drawable.arrivals_widget_live_on},
                {290, R.drawable.arrivals_widget_live_words_off, R.drawable.arrivals_widget_live_words_on}};
        for (int[] icon : icons) {
            for (int state = 1; state <= 2; state++) {
                if (state == 1) {
                    ArrivalsWidgetLive.turnOff(activity, 1);
                } else {
                    ArrivalsWidgetLive.turnOn(activity, 1);
                }
                ImageView sign = (ImageView) find(drawSigned(activity, createData(), new int[]{icon[0], 110}),
                        R.id.arrivals_widget_live_sign);
                assertEquals(icon[state], shadowOf(sign.getDrawable()).getCreatedFromResId());
                // With its color it is still empty in the middle when it is off
                sign.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
                sign.layout(0, 0, sign.getMeasuredWidth(), sign.getMeasuredHeight());
                Bitmap picture = Bitmap.createBitmap(sign.getWidth(), sign.getHeight(),
                        Bitmap.Config.ARGB_8888);
                sign.draw(new Canvas(picture));
                int middle = picture.getPixel(sign.getWidth() / 2, sign.getHeight() / 2) >>> 24;
                assertTrue(icon[0] + " " + state + " " + middle, state == 1 ? middle < 60 : middle > 200);
            }
        }
    }

    /**
     * A tap on the first time opens the arrivals, so the areas of the sign and the arrow are only
     * in the head
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_andArrowHaveLargeAreasOnlyInTheHead() {
        VehicleEntity bus = createVehicle("204", VehicleTypeEnum.BUS, getTime(5, "kk:mm"));
        Object[][] cases = {{1f, 200, 68}, {1f, 200, 110}, {1f, 250, 110}, {1f, 360, 170}, {1f, 400, 233},
                {1.3f, 250, 233}, {2f, 250, 400}, {2f, 400, 233}};
        for (Object[] testCase : cases) {
            int[] size = {(int) testCase[1], (int) testCase[2]};
            View widget = drawSigned(createFontContext((float) testCase[0]), createData(bus), size);
            layout(widget, size);
            String message = testCase[0] + " " + size[0] + "x" + size[1];
            Rect sign = getRect(widget, findSign(widget));
            Rect arrow = getRect(widget, find(widget, R.id.arrivals_widget_refresh));
            Rect rows = getRect(widget, find(widget, R.id.arrivals_widget_rows));

            assertTrue(message + " " + sign, Math.min(sign.right, arrow.left) - sign.left >= 48);
            assertTrue(message + " " + arrow, arrow.width() >= 48);
            // They reach the top and the side of the widget, so nothing there opens the application by mistake
            assertEquals(message + " " + sign, 0, sign.top);
            assertEquals(message + " " + arrow, 0, arrow.top);
            assertEquals(message + " " + arrow, size[0], arrow.right);
            assertTrue(message + " " + sign, sign.height() >= 32);
            assertTrue(message + " " + arrow, arrow.height() >= 32);
            assertTrue(message + " " + sign + " " + rows, sign.bottom <= rows.top);
            assertTrue(message + " " + arrow + " " + rows, arrow.bottom <= rows.top);
            // Nothing of the line is cut by the higher head
            Rect time = getRect(widget, find(widget, R.id.arrivals_widget_minutes));
            assertTrue(message + " " + time, time.bottom <= size[1] && time.height() > 0);
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_theNameOfTheStopIsWholeNextToIt() {
        for (String language : new String[]{"bg", "en"}) {
            Context context = createContext(language, false);
            for (boolean isLive : new boolean[]{false, true}) {
                if (isLive) {
                    ArrivalsWidgetLive.turnOn(activity, 1);
                } else {
                    ArrivalsWidgetLive.turnOff(activity, 1);
                }
                for (int[] size : new int[][]{{250, 110}, {250, 233}, {300, 110}, {360, 170}, {400, 233}}) {
                    View widget = drawSigned(context, createData(), size);
                    layout(widget, size);
                    assertNotNull(findSign(widget));
                    TextView name = (TextView) find(widget, R.id.arrivals_widget_station);
                    assertEquals(size[0] + "x" + size[1], 0, name.getLayout().getEllipsisCount(0));
                }
            }
        }
    }

    /**
     * A name that just fits and one that ends with three dots, in a widget with no place for the sign
     */
    @Test
    @Config(qualifiers = "420dpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void head_theNameDoesNotTouchTheHour() {
        float density = activity.getResources().getDisplayMetrics().density;
        for (String stationName : new String[]{STATION.getName(), "УЛ. ЦАР БОРИС ТРЕТИ"}) {
            StationEntity station = new StationEntity("1", "1287", stationName, "", "", VehicleTypeEnum.BTT, "");
            Set<Boolean> cut = new HashSet<>();
            for (int width = 180; width <= 200; width++) {
                ArrivalsWidgetData data = new ArrivalsWidgetData(station, Collections.emptyList());
                data.updatedAt = System.currentTimeMillis();
                View widget = drawSigned(activity, data, new int[]{width, 110});
                layout(widget, new int[]{Math.round(width * density), Math.round(110 * density)});
                if (findSign(widget) != null) {
                    continue;
                }
                TextView name = (TextView) find(widget, R.id.arrivals_widget_station);
                TextView hour = (TextView) find(widget, R.id.arrivals_widget_refresh);
                float nameEnd = getRect(widget, name).left + name.getLayout().getLineRight(0);
                float hourStart = getRect(widget, hour).right - hour.getCompoundPaddingRight()
                        - hour.getPaint().measureText(hour.getText().toString());
                String message = stationName + " " + width + "dp: " + (hourStart - nameEnd) / density;
                assertTrue(message, hourStart - nameEnd >= 4 * density - 1);
                cut.add(name.getLayout().getEllipsisCount(0) > 0);
            }
            assertTrue(stationName + " " + cut, cut.contains(!stationName.equals(STATION.getName())));
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_theWordsDoNotTouchTheHour() {
        for (float fontScale : new float[]{1, 1.3f, 2}) {
            for (String language : new String[]{"bg", "en"}) {
                Configuration configuration = new Configuration(createContext(language, false)
                        .getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                for (boolean isLive : new boolean[]{false, true}) {
                    if (isLive) {
                        ArrivalsWidgetLive.turnOn(activity, 1);
                    } else {
                        ArrivalsWidgetLive.turnOff(activity, 1);
                    }
                    for (int width = 200; width <= 760; width += 5) {
                        int[] size = {width, (int) (233 * fontScale)};
                        View widget = drawSigned(context, createData(), size);
                        layout(widget, size);
                        View words = find(widget, R.id.arrivals_widget_live_words);
                        if (words == null || words.getVisibility() != View.VISIBLE) {
                            continue;
                        }
                        TextView hour = (TextView) find(widget, R.id.arrivals_widget_refresh);
                        float hourStart = getRect(widget, hour).right - hour.getCompoundPaddingRight()
                                - hour.getPaint().measureText(hour.getText().toString());
                        float gap = hourStart - getRect(widget, words).right;

                        assertTrue(fontScale + " " + language + " " + isLive + " " + width + ": " + gap,
                                gap >= 7);
                    }
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_noTextOfTheHeadIsCut() {
        int[] ids = {R.id.arrivals_widget_live_words, R.id.arrivals_widget_refresh,
                R.id.arrivals_widget_station_number};
        ArrivalsWidgetLive.turnOn(activity, 1);
        for (float fontScale : new float[]{1, 1.3f, 2}) {
            for (String language : new String[]{"bg", "en"}) {
                Configuration configuration = new Configuration(createContext(language, false)
                        .getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                for (int width = 190; width <= 480; width += 5) {
                    int[] size = {width, (int) (233 * fontScale)};
                    View widget = drawSigned(context, createData(), size);
                    layout(widget, size);
                    for (int id : ids) {
                        TextView view = (TextView) find(widget, id);
                        if (view != null && view.length() > 0) {
                            String message = fontScale + " " + width + ": " + view.getText();
                            assertTrue(message, view.getPaint().measureText(view.getText().toString())
                                    <= view.getWidth() - view.getCompoundPaddingLeft()
                                    - view.getCompoundPaddingRight() + 1);
                            assertTrue(message, view.getLayout().getHeight() <= view.getHeight());
                        }
                    }
                }
            }
        }
    }

    /**
     * The view that keeps the place has both words, so it measures the longer one by itself. Android 7 measures
     * a text in a view a little wider than the widget does. The head is not higher because of the second row.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_thePlaceIsForTheLongerWords() {
        String[][] words = {{"bg", "На живо\nдо 00:00", "На живо\nНа живо до 00:00"},
                {"en", "Live\nuntil 00:00", "Live\nLive until 00:00"}};
        for (String[] language : words) {
            for (float fontScale : new float[]{1, 2}) {
                Configuration configuration = new Configuration(createContext(language[0], false)
                        .getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                for (int i = 1; i <= 2; i++) {
                    int[] size = {(int) ((i == 1 ? 310 : 400) * fontScale), (int) (233 * fontScale)};
                    View widget = drawSigned(context, createData(), size);
                    layout(widget, size);
                    TextView space = widget.findViewById(R.id.arrivals_widget_live_space);
                    assertEquals(language[i], space.getText().toString());
                    assertEquals(View.INVISIBLE, space.getVisibility());
                    for (String row : language[i].split("\n")) {
                        float free = space.getWidth() - space.getPaddingLeft() - space.getPaddingRight()
                                - space.getPaint().measureText(row);
                        assertTrue(row + " " + free, free >= 0);
                    }
                    int headHeight = find(widget, R.id.arrivals_widget_header).getHeight();
                    ((ViewGroup) space.getParent()).removeView(space);
                    layout(widget, size);
                    assertEquals(headHeight, find(widget, R.id.arrivals_widget_header).getHeight());
                }
            }
        }
    }

    /**
     * "На живо" and "до 19:37" are almost equally long, so the round field should not get a pixel or two
     * wider or narrower. In English the words are very different and the field follows them.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_theFieldStaysTheSameWithSimilarWords() {
        for (int density : new int[]{160, 240, 320, 420, 480, 560, 640}) {
            for (float fontScale : new float[]{1, 1.15f, 1.3f, 2}) {
                Configuration configuration = new Configuration(createContext("bg", false)
                        .getResources().getConfiguration());
                configuration.fontScale = fontScale;
                configuration.densityDpi = density;
                Context context = activity.createConfigurationContext(configuration);
                int[] size = {(int) (310 * fontScale), (int) (233 * fontScale)};
                String[] fields = new String[2];
                for (int i = 0; i < 2; i++) {
                    if (i == 0) {
                        ArrivalsWidgetLive.turnOff(activity, 1);
                    } else {
                        ArrivalsWidgetLive.turnOn(activity, 1);
                    }
                    View widget = drawSigned(context, createData(), size);
                    float scale = density / 160f;
                    widget.measure(View.MeasureSpec.makeMeasureSpec((int) (size[0] * scale), View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec((int) (size[1] * scale), View.MeasureSpec.EXACTLY));
                    widget.layout(0, 0, widget.getMeasuredWidth(), widget.getMeasuredHeight());
                    assertEquals(i == 1, getText(widget, R.id.arrivals_widget_live_words).startsWith("до "));
                    fields[i] = getRect(widget, find(widget, R.id.arrivals_widget_live_background)) + " "
                            + getRect(widget, find(widget, R.id.arrivals_widget_live_sign));
                }
                assertEquals(density + " " + fontScale, fields[0], fields[1]);
            }
        }

        // The field of "Live" does not get the place of "until 19:37"
        View english = drawSigned(createContext("en", false), createData(), new int[]{310, 233});
        assertEquals(View.GONE, english.findViewById(R.id.arrivals_widget_live_words_space).getVisibility());
    }

    /**
     * The words are there only if the whole name of the stop is next to them. On and off have the same place,
     * and the field is as high as the picture that the owner chose, or more with a larger font.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sign_hasWordsOnlyNextToAWholeName() {
        int[] seen = new int[2];
        for (String name : new String[]{"НДК", "УЛ. ПИРОТСКА", "ПЛ. ОРЛОВ МОСТ", "МЕТРОСТАНЦИЯ СЕРДИКА",
                "БУЛ. ПРОФ. ЦВЕТАН ЛАЗАРОВ И УЛ. КАП. ДИМИТЪР СПИСАРЕВСКИ"}) {
            for (String language : new String[]{"bg", "en"}) {
                for (float fontScale : new float[]{1, 1.3f, 2}) {
                    Configuration configuration = new Configuration(createContext(language, false)
                            .getResources().getConfiguration());
                    configuration.fontScale = fontScale;
                    Context context = activity.createConfigurationContext(configuration);
                    for (int width = 180; width <= 760; width += 4) {
                        String message = name + " " + language + " " + fontScale + " " + width;
                        assertWords(context, name, new int[]{width, (int) (100 * fontScale)}, message, seen);
                    }
                }
            }
        }
        assertTrue("with words " + seen[0] + ", only a sign " + seen[1], seen[0] > 300 && seen[1] > 300);
    }

    private void assertWords(Context context, String name, int[] size, String message, int[] seen) {
        ArrivalsWidgetData data = createData(createVehicle("204", VehicleTypeEnum.BUS, getTime(5, "kk:mm")));
        data.station = new StationEntity("1", "1287", name, "", "", VehicleTypeEnum.BTT, "");
        Rect[] places = new Rect[2];
        boolean[] hasWords = new boolean[2];
        for (int state = 0; state < 2; state++) {
            if (state == 0) {
                ArrivalsWidgetLive.turnOff(activity, 1);
            } else {
                ArrivalsWidgetLive.turnOn(activity, 1);
            }
            View widget = drawSigned(context, data, size);
            layout(widget, size);
            View sign = findSign(widget);
            if (sign == null) {
                return;
            }
            places[state] = getRect(widget, sign);
            hasWords[state] = find(widget, R.id.arrivals_widget_live_words) != null;
            TextView station = (TextView) find(widget, R.id.arrivals_widget_station);
            boolean isWhole = station.getLayout().getEllipsisCount(0) == 0;
            boolean isWide = size[0] / fontScaleOf(context) >= 300;
            assertTrue(message, isWhole || !hasWords[state] || isWide);
            // A name is not cut because of the words, if it is whole next to the sign alone
            if (!isWhole && hasWords[state]) {
                float missing = station.getPaint().measureText(name) - station.getWidth();
                assertTrue(message + " " + missing, missing + 50 > places[state].width());
            }

            Rect field = getRect(widget, find(widget, R.id.arrivals_widget_live_background));
            assertTrue(message + " " + field, field.height() >= 22 && field.height() <= places[state].height());
            assertTrue(message + " " + field, fontScaleOf(context) > 1 || field.height() == 22);
            assertTrue(message + " " + field + places[state], places[state].contains(field));
            assertTrue(message + " " + field, field.width() >= 30);
        }
        assertEquals(message, hasWords[0], hasWords[1]);
        assertEquals(message, places[0], places[1]);
        seen[hasWords[0] ? 0 : 1]++;
    }

    private static float fontScaleOf(Context context) {
        return context.getResources().getConfiguration().fontScale;
    }

    @Test
    public void sign_isReadableOnItsField() {
        int[][] pairs = {{R.color.arrivals_widget_secondary_text, R.color.arrivals_widget_tile},
                {R.color.arrivals_widget_metro_3, R.color.arrivals_widget_metro_3_tint}};
        for (boolean isNight : new boolean[]{false, true}) {
            Context context = createContext("bg", isNight);
            for (int[] pair : pairs) {
                double text = getLuminance(context.getColor(pair[0]));
                double field = getLuminance(context.getColor(pair[1]));
                double contrast = (Math.max(text, field) + 0.05) / (Math.min(text, field) + 0.05);
                System.out.printf(Locale.ENGLISH, "  contrast of the button, dark %s, on %s: %.2f%n",
                        isNight, pair == pairs[1], contrast);
                assertTrue(isNight + " " + contrast, contrast >= 4.5);
            }
        }
    }

    private static double getLuminance(int color) {
        double luminance = 0;
        double[] shares = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) {
            double part = (color >> (16 - 8 * i) & 0xFF) / 255.0;
            luminance += shares[i] * (part <= 0.04045 ? part / 12.92 : Math.pow((part + 0.055) / 1.055, 2.4));
        }
        return luminance;
    }

    @Test
    public void dot_isAtTheSoonestTimeOnlyWhileALiveWidgetIsNew() {
        VehicleEntity[] vehicles = {createVehicle("204", VehicleTypeEnum.BUS, getTime(5, "kk:mm")),
                createVehicle("94", VehicleTypeEnum.BUS, getTime(9, "kk:mm"))};
        int[][] sizes = {{100, 120}, {250, 110}, {400, 233}};
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (int[] size : sizes) {
                ArrivalsWidgetData data = createData(vehicles);
                ArrivalsWidgetLive.turnOff(activity, 1);
                assertEquals(0, countDots(drawSigned(activity, data, size)));

                ArrivalsWidgetLive.turnOn(activity, 1);
                View widget = drawSigned(activity, data, size);
                assertEquals(timeType + " " + size[0], 1, countDots(widget));
                List<String> dotted = new ArrayList<>();
                addDottedLines(dotted, widget);
                assertEquals(Collections.singletonList("204"), dotted);

                data.errors = 1;
                assertEquals(0, countDots(drawSigned(activity, data, size)));
                data.errors = 0;
                data.updatedAt = System.currentTimeMillis() - 119000;
                assertEquals(1, countDots(drawSigned(activity, data, size)));
                data.updatedAt = System.currentTimeMillis() - 121000;
                assertEquals(0, countDots(drawSigned(activity, data, size)));
            }
        }
    }

    /**
     * In the battery saver the hours of the vehicles stay, although nothing new is loaded, so every size has to
     * say that they are old: with the hour of the last load or with the sign
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void batterySaver_everySizeSaysThatTheHoursAreOld() {
        shadowOf((PowerManager) activity.getSystemService(Context.POWER_SERVICE)).setIsPowerSaveMode(true);
        List<int[]> sizes = new ArrayList<>(Arrays.asList(SIZES));
        sizes.addAll(Arrays.asList(NO_TITLE_SIZES));
        for (float fontScale : new float[]{1, 1.3f, 2}) {
            Context context = createFontContext(fontScale);
            for (int[] size : sizes) {
                ArrivalsWidgetData data = createData(
                        createVehicle("94", VehicleTypeEnum.BUS, getTime(20, "kk:mm")));
                for (int age : new int[]{7, 90}) {
                    data.updatedAt = System.currentTimeMillis() - age * 60000L;
                    data.checkedAt = data.updatedAt;
                    String hour = new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(data.updatedAt));
                    View widget = drawSigned(context, data, size);
                    layout(widget, size);

                    String message = size[0] + "x" + size[1] + " font " + fontScale + ", " + age + " minutes";
                    assertEquals(message, View.GONE, widget.findViewById(R.id.arrivals_widget_text).getVisibility());
                    assertTrue(message, isSaidThatItIsOld(widget, hour));
                }
            }
        }
    }

    private static boolean isSaidThatItIsOld(View widget, String hour) {
        View sign = find(widget, R.id.arrivals_widget_error);
        if (sign != null) {
            return sign.getWidth() > 0 && sign.getHeight() > 0 && sign.getContentDescription().toString().equals("Информация към " + hour);
        }

        // The narrow widgets have it next to the number of the stop
        for (int id : new int[]{R.id.arrivals_widget_refresh, R.id.arrivals_widget_station_number}) {
            View view = find(widget, id);
            if (view instanceof TextView && ((TextView) view).getText().toString().contains(hour)) {
                TextView text = (TextView) view;
                return text.getLayout().getEllipsisCount(0) == 0 && text.getPaint().measureText(
                        text.getText().toString()) <= text.getWidth() - text.getCompoundPaddingLeft()
                        - text.getCompoundPaddingRight() + 1;
            }
        }
        return false;
    }

    /**
     * A home screen may measure the head before it knows if the texts go from left to right. The arrow
     * has to be counted then too, or the hour is cut. One letter is 1 px wide here.
     */
    @Test
    @Config(sdk = {24, 30, 35}, qualifiers = "420dpi")
    public void hour_hasAPlaceBeforeTheDirectionIsKnown() {
        ApplicationInfo launcherInfo = new ApplicationInfo(activity.getApplicationInfo());
        launcherInfo.flags |= ApplicationInfo.FLAG_SUPPORTS_RTL;
        Context launcher = new ContextWrapper(activity) {
            @Override
            public ApplicationInfo getApplicationInfo() {
                return launcherInfo;
            }
        };
        String hour = new String(new char[80]).replace('\0', '1');

        for (int[] size : new int[][]{{305, 175}, {120, 233}}) {
            RemoteViews views = createRenderer(activity, createData(createVehicle("204", VehicleTypeEnum.BUS,
                    getTime(5, "kk:mm"))), size[0], size[1]).createViews(1);
            if (size[0] == 305) {
                views.setTextViewText(R.id.arrivals_widget_refresh, hour);
            }
            FrameLayout host = new FrameLayout(launcher);
            View widget = views.apply(launcher, host);
            host.addView(widget);
            host.measure(View.MeasureSpec.makeMeasureSpec(size[0] * 420 / 160, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(size[1] * 420 / 160, View.MeasureSpec.EXACTLY));

            TextView refresh = (TextView) find(widget, R.id.arrivals_widget_refresh);
            assertNotNull("No arrow on the right: " + size[0], refresh.getCompoundDrawables()[2]);
            int needed = refresh.getText().length() + refresh.getPaddingLeft() + refresh.getPaddingRight()
                    + refresh.getCompoundDrawables()[2].getIntrinsicWidth() + refresh.getCompoundDrawablePadding();
            assertTrue(size[0] + ": " + refresh.getMeasuredWidth() + " of " + needed,
                    refresh.getMeasuredWidth() >= needed);
            assertTrue(size[0] + ": The hour is under the arrow", refresh.getCompoundPaddingRight()
                    >= refresh.getCompoundDrawables()[2].getIntrinsicWidth());
        }
    }

    private View drawSigned(Context context, ArrivalsWidgetData data, int[] size) {
        return createRenderer(context, data, size[0], size[1]).createViews(1)
                .apply(context, new FrameLayout(activity));
    }

    private Context createFontContext(float fontScale) {
        Configuration configuration = new Configuration(activity.getResources().getConfiguration());
        configuration.fontScale = fontScale;
        return activity.createConfigurationContext(configuration);
    }

    private static View findSign(View widget) {
        return find(widget, R.id.arrivals_widget_live);
    }

    /**
     * Get the numbers of the lines with a green dot
     */
    private static void addDottedLines(List<String> numbers, View view) {
        if (view.getId() == R.id.arrivals_widget_item && countDots(view) > 0) {
            numbers.add(getText(view, R.id.arrivals_widget_line));
        }
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            addDottedLines(numbers, ((ViewGroup) view).getChildAt(i));
        }
    }

    private static int countDots(View view) {
        if (view.getVisibility() != View.VISIBLE) {
            return 0;
        }

        int dots = view.getId() == R.id.arrivals_widget_live_dot ? 1 : 0;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            dots += countDots(((ViewGroup) view).getChildAt(i));
        }
        return dots;
    }

    /**
     * Count the pixels of a sign that are drawn
     */
    private int countInk(int drawableId) {
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Drawable drawable = activity.getDrawable(drawableId);
        drawable.setBounds(0, 0, 64, 64);
        drawable.draw(new Canvas(bitmap));

        int ink = 0;
        for (int x = 0; x < 64; x++) {
            for (int y = 0; y < 64; y++) {
                ink += Color.alpha(bitmap.getPixel(x, y)) > 127 ? 1 : 0;
            }
        }
        return ink;
    }

    private static Rect getRect(View widget, View view) {
        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        ((ViewGroup) widget).offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }

    private static void layout(View widget, int[] size) {
        widget.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
        widget.layout(0, 0, size[0], size[1]);
    }

    @Test
    public void station_withTheSameNumbers() {
        assertTrue(createStation("1050").hasSameNumbers());
        assertFalse(createStation("1287").hasSameNumbers());
    }

    private ArrivalsWidgetStation createStation(String number) {
        return ArrivalsWidgetStation.create(activity, Collections.singletonList(new StationEntity(
                "1", number, "ТЕСТ", "", "", VehicleTypeEnum.BTT, ""))).get(0);
    }

    /**
     * Check that no text of the lines is cut
     */
    private static void assertTextsAreWhole(String message, View view) {
        if (view.getVisibility() != View.VISIBLE || view.getId() == R.id.arrivals_widget_header) {
            return;
        }
        if (view instanceof TextView && view.getId() != R.id.arrivals_widget_direction) {
            TextView textView = (TextView) view;
            String text = message + ": " + textView.getText();
            assertTrue(text, textView.getPaint().measureText(textView.getText().toString().split("\n")[0])
                    <= textView.getWidth() - textView.getPaddingLeft() - textView.getPaddingRight() + 1);
        }
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            assertTextsAreWhole(message, ((ViewGroup) view).getChildAt(i));
        }
    }

    @Test
    public void widget_vehiclesThatHaveLeftAreNotShown() {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Collections.emptyList());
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
    private View drawWidget(int width, int height) {
        return drawWidget(width, height, false, createVehicle("204", VehicleTypeEnum.BUS,
                getTime(5, "kk:mm"), getTime(12, "kk:mm"), getTime(40, "kk:mm")));
    }

    private View drawWidget(int width, int height, boolean hasSameNumbers, VehicleEntity... vehicles) {
        ArrivalsWidgetData data = createData(vehicles);
        data.hasSameNumbers = hasSameNumbers;
        return drawWidget(data, new int[]{width, height});
    }

    private View drawWidget(ArrivalsWidgetData data, int[] size) {
        return createRenderer(activity, data, size[0], size[1]).createViews(1)
                .apply(activity, new FrameLayout(activity));
    }

    private static ArrivalsWidgetData createData(VehicleEntity... vehicles) {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Collections.emptyList());
        data.updatedAt = System.currentTimeMillis();
        data.setArrivals(Arrays.asList(vehicles));
        return data;
    }

    private static ArrivalsWidgetRenderer createRenderer(Context context, ArrivalsWidgetData data,
                                                         int width, int height) {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height);
        return new ArrivalsWidgetRenderer(context, data, options, true);
    }

    private static String getTime(int minutes, String format) {
        return new SimpleDateFormat(format, Locale.ENGLISH)
                .format(new Date(System.currentTimeMillis() + minutes * 60 * 1000));
    }

    /**
     * Get the text of the first visible view with this id or null if there isn't one
     */
    private static String getText(View view, int viewId) {
        TextView textView = (TextView) find(view, viewId);
        return textView == null ? null : textView.getText().toString();
    }

    private static String getDescription(View view) {
        return find(view, R.id.arrivals_widget_item).getContentDescription().toString();
    }

    private static View find(View view, int viewId) {
        if (view.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (view.getId() == viewId) {
            return view;
        }

        View found = null;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount() && found == null; i++) {
            found = find(((ViewGroup) view).getChildAt(i), viewId);
        }
        return found;
    }

    private static ArrivalsWidgetData createData(VehicleEntity line, int hour, int minute,
                                                 VehicleEntity... vehicles) {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, TestSupport.toLines(line));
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
