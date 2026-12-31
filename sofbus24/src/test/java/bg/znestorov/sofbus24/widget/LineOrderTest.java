package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The order of the lines in the widget: by number or by the time in which they come. The lines are the same,
 * and the soonest one is in its own color.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "bg-xhdpi")
public class LineOrderTest {

    private static final int DENSITY = 2;
    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");
    private static final String REMAINING = Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE;
    private static final String[] TIME_TYPES = {REMAINING, Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL,
            "timeBoth"};
    /**
     * The width and the height in dp: from the smallest widget to a whole screen
     */
    private static final int[][] SIZES = {{100, 50}, {104, 74}, {110, 233}, {149, 120}, {150, 60}, {200, 60},
            {200, 110}, {250, 60}, {250, 110}, {290, 110}, {340, 60}, {340, 125}, {280, 233}, {400, 233}, {400, 500}};
    private static final int[] LARGE = {400, 233};
    private static final String DASH = "\u2013";

    /**
     * In the order in which they come. The number of the tram is the smallest, but the trams are the last ones.
     */
    private static final VehicleEntity[] LINES = {
            createVehicle("3", VehicleTypeEnum.TRAM, 3, 13), createVehicle("11", VehicleTypeEnum.TROLLEY, 6, 21),
            createVehicle("204", VehicleTypeEnum.BUS, 8, 30), createVehicle("N1", VehicleTypeEnum.BUS, 10),
            createVehicle("76", VehicleTypeEnum.BUS, 12, 125)};
    private static final List<String> BY_NUMBER = Arrays.asList("76", "204", "N1", "11", "3");

    private Activity activity;

    @Before
    public void setUp() throws Exception {
        TestSupport.waitForTheMinute(10000);
        activity = TestSupport.createActivityWithStationsDb();
    }

    /**
     * In every size both orders show the lines that come first
     */
    @Test
    public void bothOrders_haveTheSameLines() {
        int differences = 0;
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (int[] size : SIZES) {
                String place = timeType + " " + size[0] + "x" + size[1];
                ArrivalsWidgetData data = createData(LINES);
                data.isByTime = true;
                List<String> byTime = getNumbers(draw(activity, data, size));
                assertEquals(place, Arrays.asList("3", "11", "204", "N1", "76").subList(0, byTime.size()), byTime);
                assertFalse(place, byTime.isEmpty());

                data.isByTime = false;
                List<String> expected = new ArrayList<>(BY_NUMBER);
                expected.retainAll(byTime);
                assertEquals(place, expected, getNumbers(draw(activity, data, size)));
                differences += byTime.equals(expected) ? 0 : 1;
            }
        }
        assertTrue("The orders differ only " + differences + " times", differences > 20);
    }

    /**
     * The color and the green dot of the live mode are at the line that comes first, in both themes of the phone
     */
    @Test
    public void soonestLine_hasTheColorAndTheDot() {
        ArrivalsWidgetLive.turnOn(activity, 1);
        for (int night : new int[]{Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES}) {
            Context context = createContext(1, night);
            for (boolean isByTime : new boolean[]{false, true}) {
                for (int[] size : SIZES) {
                    ArrivalsWidgetData data = createData(LINES);
                    data.isByTime = isByTime;
                    List<View> items = getItems(draw(context, data, size));
                    for (View item : items) {
                        String number = getNumber(item);
                        String place = night + " " + isByTime + " " + size[0] + "x" + size[1] + " " + number;
                        boolean isSoonest = "3".equals(number);
                        assertEquals(place, new PorterDuffColorFilter(context.getColor(isSoonest
                                        ? R.color.arrivals_widget_tram_tint : R.color.arrivals_widget_tile),
                                        PorterDuff.Mode.SRC_ATOP),
                                ((ImageView) item.findViewById(R.id.arrivals_widget_background)).getColorFilter());
                        assertEquals(place, isSoonest ? View.VISIBLE : View.GONE,
                                item.findViewById(R.id.arrivals_widget_live_dot).getVisibility());
                    }
                }
            }
        }
    }

    /**
     * When several lines come in the same minute, only the first one of them has the color, in every drawing
     */
    @Test
    public void sameMinute_theFirstOneHasTheColor() {
        for (boolean isByTime : new boolean[]{false, true}) {
            ArrivalsWidgetData data = createData(createVehicle("76", VehicleTypeEnum.BUS, 9),
                    createVehicle("204", VehicleTypeEnum.BUS, 4), createVehicle("4", VehicleTypeEnum.TROLLEY, 4));
            data.isByTime = isByTime;
            for (int i = 0; i < 3; i++) {
                assertEquals("204", getSoonest(draw(activity, data, LARGE)));
            }
        }
    }

    /**
     * The trains in both directions have the same order as in the arrivals of the application, no matter which
     * one comes first
     */
    @Test
    public void metro_theDirectionsStay() {
        for (int first : new int[]{2, 7}) {
            VehicleEntity[] trains = {createVehicle("M4", VehicleTypeEnum.METRO4, 5),
                    createVehicle("M1", VehicleTypeEnum.METRO1, first), createVehicle("M1", VehicleTypeEnum.METRO1, 4)};
            trains[1].setDirection("⮕ СЛИВНИЦА");
            trains[2].setDirection("⮕ БИЗНЕС ПАРК");
            List<String> expected = new ArrayList<>();
            List<VehicleEntity> sorted = new ArrayList<>(Arrays.asList(trains));
            Collections.sort(sorted);
            for (VehicleEntity train : sorted) {
                expected.add(train.getNumber() + train.getDirection().substring(1));
            }

            List<String> shown = new ArrayList<>();
            for (View item : getItems(draw(activity, createData(trains), LARGE))) {
                shown.add(getNumber(item) + " " + getText(item, R.id.arrivals_widget_direction));
            }
            assertEquals(expected, shown);
        }
    }

    /**
     * A chosen line without expected vehicles has a dash in its place, and the vehicle comes back there
     */
    @Test
    public void missingLine_keepsItsPlace() {
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            ArrivalsWidgetData data = createChosen(LINES[0], LINES[1], LINES[2], LINES[4]);
            assertEquals(Arrays.asList("76", "204", "11", "3"), getNumbers(draw(activity, data, LARGE)));

            setArrivals(data, LINES[0], LINES[4]);
            List<View> items = getItems(draw(activity, data, LARGE));
            assertEquals(Arrays.asList("76", "204", "11", "3"), getNumbers(items));
            for (View item : items) {
                boolean isMissing = Arrays.asList("204", "11").contains(getNumber(item));
                assertEquals(timeType + " " + getNumber(item), isMissing,
                        DASH.equals(getText(item, R.id.arrivals_widget_minutes)));
                if (isMissing) {
                    for (int id : new int[]{R.id.arrivals_widget_time, R.id.arrivals_widget_later,
                            R.id.arrivals_widget_next_time, R.id.arrivals_widget_direction}) {
                        TextView text = item.findViewById(id);
                        assertTrue(timeType, text == null || text.getVisibility() == View.GONE || text.length() == 0);
                    }
                }
            }
            assertEquals("3", getSoonest(items));

            setArrivals(data, LINES[0], LINES[1], LINES[2], LINES[4]);
            assertFalse(getTexts(draw(activity, data, LARGE), R.id.arrivals_widget_minutes).contains(DASH));
        }
    }

    /**
     * The order by time has no place for a line that does not come, and without any vehicles there is a message
     */
    @Test
    public void missingLine_isNotShownByTimeOrAlone() {
        ArrivalsWidgetData data = createChosen(LINES[0], LINES[1], LINES[4]);
        setArrivals(data, LINES[0], LINES[4]);
        data.isByTime = true;
        assertEquals(Arrays.asList("3", "76"), getNumbers(draw(activity, data, LARGE)));

        data.isByTime = false;
        setArrivals(data);
        data.message = "Няма";
        View widget = draw(activity, data, LARGE);
        assertEquals(0, getItems(widget).size());
        assertEquals("Няма", getText(widget, R.id.arrivals_widget_text));

        // All lines are not a choice, so nobody waits for one of them
        assertEquals(Collections.singletonList("3"), getNumbers(draw(activity, createData(LINES[0]), LARGE)));
    }

    /**
     * A dash never takes the place of a vehicle, in every width, also when its number is wider than the others
     */
    @Test
    public void missingLine_doesNotTakeThePlaceOfAVehicle() {
        VehicleEntity[] vehicles = {createVehicle("5", VehicleTypeEnum.TRAM, 3),
                createVehicle("4", VehicleTypeEnum.TRAM, 5), createVehicle("7", VehicleTypeEnum.TRAM, 9)};
        int full = 0;
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (int height : new int[]{60, 110, 125, 150, 233}) {
                for (int width = 100; width <= 400; width += 5) {
                    ArrivalsWidgetData data = createChosen(vehicles[0], vehicles[1], vehicles[2],
                            createVehicle("Х43", VehicleTypeEnum.BUS), createVehicle("604", VehicleTypeEnum.BUS));
                    data.hasSameNumbers = true;
                    setArrivals(data, vehicles);
                    data.isByTime = true;
                    List<String> byTime = getNumbers(draw(activity, data, new int[]{width, height}));
                    data.isByTime = false;
                    List<String> byNumber = getNumbers(draw(activity, data, new int[]{width, height}));
                    String place = timeType + " " + width + "x" + height + " " + byTime + " " + byNumber;
                    assertTrue(place, byNumber.containsAll(byTime));
                    full += byNumber.size() == 3 && byTime.size() == 3 ? 1 : 0;
                }
            }
        }
        assertTrue(String.valueOf(full), full > 0);
    }

    /**
     * No text is cut next to a dash, in every size and with a large font
     */
    @Test
    public void missingLine_everyTextIsWhole() {
        ArrivalsWidgetData data = createChosen(LINES[1], LINES[2], LINES[4], createVehicle("Х43", VehicleTypeEnum.BUS),
                createVehicle("M4", VehicleTypeEnum.METRO4));
        setArrivals(data, LINES[1], LINES[4]);
        int dashes = 0;
        for (float fontScale : new float[]{1, 1.3f, 2}) {
            Context context = createContext(fontScale, Configuration.UI_MODE_NIGHT_NO);
            for (String timeType : TIME_TYPES) {
                setTimeType(timeType);
                for (int[] size : SIZES) {
                    for (View item : getItems(draw(context, data, size))) {
                        if (!DASH.equals(getText(item, R.id.arrivals_widget_minutes))) {
                            continue;
                        }
                        dashes++;
                        for (int id : new int[]{R.id.arrivals_widget_line, R.id.arrivals_widget_minutes}) {
                            TextView text = item.findViewById(id);
                            Layout layout = text.getLayout();
                            String place = fontScale + " " + timeType + " " + size[0] + "x" + size[1] + " " + text.getText();
                            assertTrue(place, layout.getEllipsisCount(0) == 0 && layout.getLineEnd(0) == text.length()
                                    && text.getRight() <= ((View) text.getParent()).getWidth());
                        }
                    }
                }
            }
        }
        assertTrue(String.valueOf(dashes), dashes > 50);
    }

    /**
     * The field of the dash is as large as the ones of the other lines and in the same row or column, and the number
     * is as far from it
     */
    @Test
    public void missingLine_isStraightWithTheOthers() {
        for (String timeType : TIME_TYPES) {
            setTimeType(timeType);
            for (int[] size : new int[][]{{110, 100}, {110, 233}, {340, 60}, {280, 233}, {400, 233}}) {
                ArrivalsWidgetData data = createChosen(LINES[2], LINES[4]);
                setArrivals(data, LINES[4]);
                List<View> items = getItems(draw(activity, data, size));
                String place = timeType + " " + size[0] + "x" + size[1];
                assertEquals(place, Arrays.asList("76", "204"), getNumbers(items));
                assertEquals(place, DASH, getText(items.get(1), R.id.arrivals_widget_minutes));

                Rect field = getRect(items.get(0), R.id.arrivals_widget_background);
                assertEquals(place, field, getRect(items.get(1), R.id.arrivals_widget_background));
                assertEquals(place, getRect(items.get(0), R.id.arrivals_widget_line).left,
                        getRect(items.get(1), R.id.arrivals_widget_line).left);
                // The hour of a large tile is at its end, so there the dash is only on the same height
                assertEquals(place, getRect(items.get(0), R.id.arrivals_widget_minutes).top,
                        getRect(items.get(1), R.id.arrivals_widget_minutes).top);
            }
        }
    }

    /**
     * The color says nothing to a screen reader, so there are words for it
     */
    @Test
    public void screenReader_saysWhichLineIsTheSoonest() {
        ArrivalsWidgetData data = createChosen(LINES[0], LINES[1], LINES[4]);
        setArrivals(data, LINES[0], LINES[4]);
        List<View> items = getItems(draw(activity, data, LARGE));
        assertEquals("Автобус 76 към ТЕСТ след 12, 125 минути", items.get(0).getContentDescription().toString());
        assertEquals("Тролейбус 11: Няма превозни средства", items.get(1).getContentDescription().toString());
        assertEquals("Трамвай 3 към ТЕСТ след 3, 13 минути, идва най-скоро", items.get(2).getContentDescription().toString());

        // A single line is not compared with anything
        assertEquals("Трамвай 3 след 3, 13 минути", getItems(draw(activity, data, new int[]{100, 50})).get(0)
                .getContentDescription().toString());
    }

    /**
     * The order changes only the picture. The saved arrivals stay by time, because the next load depends on it.
     */
    @Test
    public void order_doesNotChangeTheDataAndTheLoads() {
        ArrivalsWidgetData data = createChosen(LINES[0], LINES[1], LINES[2], LINES[4]);
        setArrivals(data, LINES[0], LINES[4]);
        String json = data.toJson();
        assertFalse(json, json.contains(String.valueOf(Long.MAX_VALUE)));
        for (boolean isLive : new boolean[]{false, true}) {
            data.isByTime = true;
            long timeToLoad = data.getTimeToLoad(data.updatedAt, isLive);
            data.isByTime = false;
            draw(activity, data, LARGE);
            assertEquals(json, data.toJson());
            assertEquals(timeToLoad, data.getTimeToLoad(data.updatedAt, isLive));
        }

        // The choice is saved, and a widget from before it is by number
        data.isByTime = true;
        assertTrue(ArrivalsWidgetData.fromJson(data.toJson()).isByTime);
        String old = json.replace("\"isByTime\":false,", "");
        assertNotEquals(json, old);
        assertFalse(ArrivalsWidgetData.fromJson(old).isByTime);
    }

    /**
     * The letter of the chosen line can be Latin or Cyrillic. It is the same line, so it has only one place.
     */
    @Test
    public void otherLetterX_isNotAMissingLine() {
        ArrivalsWidgetData data = createChosen(createVehicle("X9", VehicleTypeEnum.BUS), LINES[1]);
        setArrivals(data, createVehicle("\u04259", VehicleTypeEnum.BUS, 5));
        assertEquals(Arrays.asList("\u04259", "11"), getNumbers(draw(activity, data, LARGE)));
        assertNull(data.message);
    }

    /**
     * On a small phone and with a large font no text of the settings is cut, and the button for saving is on the
     * screen without scrolling. With the normal font the explanations are on one row.
     */
    @Test
    public void settings_theOrderFitsOnEveryScreen() {
        for (String size : new String[]{"w320dp-h480dp", "w360dp-h640dp", "w480dp-h320dp", "sw600dp-w600dp-h960dp"}) {
            for (String language : new String[]{"bg", "en"}) {
                for (float fontScale : new float[]{1, 1.3f, 2}) {
                    RuntimeEnvironment.setQualifiers(language + "-" + size + "-xhdpi");
                    RuntimeEnvironment.setFontScale(fontScale);
                    PreferenceManager.getDefaultSharedPreferences(activity).edit()
                            .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
                    Activity settings = openSettings();
                    String place = size + " " + language + " " + fontScale;
                    for (int id : new int[]{R.id.arrivals_widget_setup_by_number, R.id.arrivals_widget_setup_by_time}) {
                        RadioButton button = settings.findViewById(id);
                        Layout layout = button.getLayout();
                        System.out.println("MEASURE order " + place + " lines " + layout.getLineCount() + " height "
                                + button.getHeight() + " " + button.getText().toString().replace("\n", " | "));
                        assertEquals(place, button.length(), layout.getLineEnd(layout.getLineCount() - 1));
                        assertTrue(place, layout.getHeight() + button.getPaddingTop() + button.getPaddingBottom()
                                <= button.getHeight());
                        assertTrue(place, button.getHeight() >= 48 * settings.getResources().getDisplayMetrics().density);
                        if (fontScale == 1 && !size.startsWith("w320")) {
                            assertEquals(place, 2, layout.getLineCount());
                        }
                    }

                    View save = settings.findViewById(R.id.arrivals_widget_setup_save);
                    Rect seen = new Rect();
                    assertTrue(place, save.getGlobalVisibleRect(seen));
                    assertEquals(place, save.getHeight(), seen.height());
                }
            }
        }
    }

    /**
     * Open the settings of a new widget with a chosen stop
     */
    private static Activity openSettings() {
        Activity settings = Robolectric.buildActivity(ArrivalsWidgetActivity.class,
                new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 1)).setup().get();
        ListView stations = settings.findViewById(R.id.arrivals_widget_setup_stations);
        stations.setAdapter(new ArrivalsWidgetStationAdapter(settings,
                ArrivalsWidgetStation.create(settings, Collections.singletonList(STATION)), false));
        stations.performItemClick(null, 0, 0);
        ShadowLooper.idleMainLooper();
        return settings;
    }

    private static Rect getRect(View item, int viewId) {
        Rect rect = new Rect();
        View view = item.findViewById(viewId);
        view.getDrawingRect(rect);
        ((ViewGroup) item).offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }

    private void setTimeType(String timeType) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
    }

    private Context createContext(float fontScale, int night) {
        Configuration configuration = new Configuration(activity.getResources().getConfiguration());
        configuration.fontScale = fontScale;
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
        return activity.createConfigurationContext(configuration);
    }

    /**
     * Create a widget with these chosen lines and all their vehicles
     */
    private static ArrivalsWidgetData createChosen(VehicleEntity... lines) {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Arrays.asList(lines));
        setArrivals(data, lines);
        return data;
    }

    /**
     * Create a widget with all lines
     */
    private static ArrivalsWidgetData createData(VehicleEntity... vehicles) {
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Collections.emptyList());
        setArrivals(data, vehicles);
        return data;
    }

    private static void setArrivals(ArrivalsWidgetData data, VehicleEntity... vehicles) {
        data.updatedAt = System.currentTimeMillis();
        data.checkedAt = data.updatedAt;
        List<VehicleEntity> expected = new ArrayList<>();
        for (VehicleEntity vehicle : vehicles) {
            ArrayList<String> times = new ArrayList<>();
            for (String minutes : vehicle.getArrivalTimes()) {
                times.add(new SimpleDateFormat("kk:mm", Locale.ENGLISH).format(
                        new Date(data.updatedAt + Integer.parseInt(minutes) * 60000L)));
            }
            expected.add(new VehicleEntity(vehicle.getNumber(), vehicle.getType(), vehicle.getDirection(), times));
        }
        // The site gives them in the order of the application
        Collections.sort(expected);
        data.setArrivals(expected);
    }

    /**
     * Create a line whose vehicles come after these minutes. The minutes are changed to hours in setArrivals().
     */
    private static VehicleEntity createVehicle(String number, VehicleTypeEnum type, Integer... minutes) {
        ArrayList<String> times = new ArrayList<>();
        for (int minute : minutes) {
            times.add(String.valueOf(minute));
        }
        return new VehicleEntity(number, type, "⮕ ТЕСТ", times);
    }

    private static View draw(Context context, ArrivalsWidgetData data, int[] size) {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, size[0]);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, size[1]);
        View widget = new ArrivalsWidgetRenderer(context, data, options, true).createViews(1)
                .apply(context, new FrameLayout(context));
        widget.measure(View.MeasureSpec.makeMeasureSpec(size[0] * DENSITY, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(size[1] * DENSITY, View.MeasureSpec.EXACTLY));
        widget.layout(0, 0, size[0] * DENSITY, size[1] * DENSITY);
        return widget;
    }

    /**
     * Get the visible lines in the order in which they are drawn
     */
    private static List<View> getItems(View widget) {
        return findAll(widget, R.id.arrivals_widget_item, new ArrayList<>());
    }

    private static List<View> findAll(View view, int viewId, List<View> found) {
        if (view.getVisibility() == View.VISIBLE) {
            if (view.getId() == viewId) {
                found.add(view);
            }
            for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
                findAll(((ViewGroup) view).getChildAt(i), viewId, found);
            }
        }
        return found;
    }

    private static List<String> getNumbers(View widget) {
        return getNumbers(getItems(widget));
    }

    private static List<String> getNumbers(List<View> items) {
        List<String> numbers = new ArrayList<>();
        for (View item : items) {
            numbers.add(getNumber(item));
        }
        return numbers;
    }

    private static List<String> getTexts(View widget, int viewId) {
        List<String> texts = new ArrayList<>();
        for (View item : getItems(widget)) {
            texts.add(getText(item, viewId));
        }
        return texts;
    }

    private static String getNumber(View item) {
        return getText(item, R.id.arrivals_widget_line);
    }

    private static String getText(View view, int viewId) {
        return ((TextView) view.findViewById(viewId)).getText().toString();
    }

    private String getSoonest(View widget) {
        return getSoonest(getItems(widget));
    }

    /**
     * Get the number of the only line that has a color behind it
     */
    private String getSoonest(List<View> items) {
        PorterDuffColorFilter tile = new PorterDuffColorFilter(
                activity.getColor(R.color.arrivals_widget_tile), PorterDuff.Mode.SRC_ATOP);
        List<String> colored = new ArrayList<>();
        for (View item : items) {
            if (!tile.equals(((ImageView) item.findViewById(R.id.arrivals_widget_background)).getColorFilter())) {
                colored.add(getNumber(item));
            }
        }
        assertEquals(colored.toString(), 1, colored.size());
        return colored.get(0);
    }

}
