package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Everything in the widget is vertically centred. It is measured on the drawn picture: the middle
 * of a text is the middle of its capital letters or digits, not of its view. The density is 1, so
 * the numbers are pixels and dp.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ArrivalsWidgetCentringTest {

    private static final double LIMIT = 1.0;
    /**
     * The distance of the dot from the top and from the right side of its field. The fields of the
     * tiles are large and their corners are rounder, so the dot is farther from them.
     */
    private static final int DOT_MARGIN = 4;
    private static final int TILE_DOT_MARGIN = 7;

    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");
    private static final int[][] SIZES = {{100, 120}, {110, 233}, {200, 68}, {200, 110}, {250, 110},
            {250, 233}, {280, 233}, {300, 110}, {360, 170}, {400, 233}, {250, 400}};
    private static final float[] FONT_SCALES = {1, 1.3f, 2};
    private static final String[] TIME_TYPES = {Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE,
            Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL, "timeBoth"};

    private Activity activity;
    /**
     * The largest difference of each measure and where it is
     */
    private final Map<String, Double> largest = new HashMap<>();
    private final Map<String, String> places = new HashMap<>();
    private final List<String> failures = new ArrayList<>();

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    @Test
    public void everythingIsCentred() throws InterruptedException {
        for (String timeType : TIME_TYPES) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
            for (int[] size : SIZES) {
                for (float fontScale : FONT_SCALES) {
                    for (String language : new String[]{"bg", "en"}) {
                        for (boolean isNight : new boolean[]{false, true}) {
                            measure(timeType, size, fontScale, language, isNight, false);
                            measure(timeType, size, fontScale, language, isNight, true);
                        }
                    }
                }
            }
        }

        for (String failure : failures) {
            System.out.println("DIFFERENCE " + failure);
        }
        System.out.println("The largest differences in pixels (the limit is " + LIMIT + "):");
        List<String> names = new ArrayList<>(largest.keySet());
        Collections.sort(names);
        for (String name : names) {
            System.out.printf(Locale.ENGLISH, "  %-55s %.2f  at %s%n", name, largest.get(name), places.get(name));
        }
        assertEquals(failures.size() + " differences: " + failures.subList(0, Math.min(20, failures.size())),
                0, failures.size());
    }

    private void measure(String timeType, int[] size, float fontScale, String language, boolean isNight,
                         boolean isOneLine)
            throws InterruptedException {
        Configuration configuration = new Configuration(activity.getResources().getConfiguration());
        configuration.fontScale = fontScale;
        configuration.setLocale(new Locale(language));
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (isNight ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        Context context = activity.createConfigurationContext(configuration);
        String place = size[0] + "x" + size[1] + " font " + fontScale + " " + language
                + (isNight ? " dark " : " light ") + timeType + (isOneLine ? " one line" : "");

        // The two states should be drawn in the same minute
        TestSupport.waitForTheMinute(3000);
        ArrivalsWidgetData data = createData(isOneLine);
        ArrivalsWidgetLive.turnOff(activity, 1);
        View off = draw(context, data, size);
        Bitmap offPicture = toBitmap(off, size);
        ArrivalsWidgetLive.turnOn(activity, 1);
        endLiveMessage();
        View on = draw(context, data, size);
        Bitmap onPicture = toBitmap(on, size);

        measureHead(off, size, place + " off");
        measureHead(on, size, place + " on");
        measureItems(on, place);
        compare(off, offPicture, on, onPicture, place);
    }

    /**
     * For the first 8 seconds the head says that the mode is on. Move the saved end of the hour
     * back, as if they have passed.
     */
    private void endLiveMessage() {
        SharedPreferences settings = ArrivalsWidget.getSettings(activity);
        settings.edit().putLong("live_end_1", settings.getLong("live_end_1", 0) - 9000).commit();
    }

    private View draw(Context context, ArrivalsWidgetData data, int[] size) {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, size[0]);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, size[1]);
        View widget = new ArrivalsWidgetRenderer(context, data, options, true).createViews(1)
                .apply(context, new FrameLayout(activity));
        widget.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
        widget.layout(0, 0, size[0], size[1]);
        return widget;
    }

    private static Bitmap toBitmap(View widget, int[] size) {
        Bitmap bitmap = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        widget.draw(new Canvas(bitmap));
        return bitmap;
    }

    /**
     * The name, the number, the sign, its words, the hour and the arrow have one middle line. The
     * sides of the head are as far from the edges of the widget as the cells.
     */
    private void measureHead(View widget, int[] size, String place) {
        TextView name = (TextView) find(widget, R.id.arrivals_widget_station);
        if (name == null) {
            return;
        }

        Map<String, Double> middles = new HashMap<>();
        RectF nameInk = ink(widget, name);
        TextView number = (TextView) find(widget, R.id.arrivals_widget_station_number);
        boolean isNarrow = number != null && ((LinearLayout) number.getParent()).getOrientation()
                == LinearLayout.VERTICAL;
        if (isNarrow) {
            // The name and the number below it are one block
            RectF numberInk = ink(widget, number);
            middles.put("name and number", (double) (nameInk.top + numberInk.bottom) / 2);
        } else {
            middles.put("name", (double) nameInk.centerY());
            if (number != null) {
                middles.put("number", (double) ink(widget, number).centerY());
            }
        }

        View sign = find(widget, R.id.arrivals_widget_live_sign);
        if (sign != null) {
            middles.put("sign", (double) ink(widget, sign).centerY());
        }
        TextView words = (TextView) find(widget, R.id.arrivals_widget_live_words);
        if (words != null) {
            middles.put("words", (double) inkOfCapitals(widget, words).centerY());
        }

        TextView refresh = (TextView) find(widget, R.id.arrivals_widget_refresh);
        RectF arrow = inkOfColumns(widget, refresh, refresh.getWidth() - 16, refresh.getWidth());
        middles.put("arrow", (double) arrow.centerY());
        if (refresh.length() > 0) {
            middles.put("hour", (double) ink(widget, refresh, 0, refresh.length()).centerY());
        }

        double spread = Collections.max(middles.values()) - Collections.min(middles.values());
        check("head: one middle line", spread, place + " " + middles);

        View rows = find(widget, R.id.arrivals_widget_rows);
        if (rows == null) {
            return;
        }
        // In the low layouts the right side of a cell is its text, so its box is measured without the
        // empty space in it
        double cellsLeft = size[0];
        double cellsRight = 0;
        for (View item : findAll(rows, R.id.arrivals_widget_item)) {
            Rect field = getRect(widget, find(item, R.id.arrivals_widget_background));
            cellsLeft = Math.min(cellsLeft, field.left);
            cellsRight = Math.max(cellsRight, item instanceof FrameLayout ? field.right
                    : getRect(widget, rows).right - rows.getPaddingRight() - item.getPaddingRight());
        }
        double left = nameInk.left;
        double right = size[0] - arrow.right;
        check("margin: left of the head and of the cells", Math.abs(left - cellsLeft),
                place + " " + left + " / " + cellsLeft);
        check("margin: right of the head and of the cells", Math.abs(right - (size[0] - cellsRight)),
                place + " " + right + " / " + (size[0] - cellsRight));
    }

    private void measureItems(View widget, String place) {
        View rows = find(widget, R.id.arrivals_widget_rows);
        if (rows == null) {
            return;
        }

        for (View item : findAll(rows, R.id.arrivals_widget_item)) {
            Rect field = getRect(widget, find(item, R.id.arrivals_widget_background));
            TextView minutes = (TextView) find(item, R.id.arrivals_widget_minutes);
            RectF number = ink(widget, minutes);
            TextView line = (TextView) find(item, R.id.arrivals_widget_line);
            RectF lineInk = ink(widget, line);
            View icon = find(item, R.id.arrivals_widget_icon);
            if (icon != null) {
                RectF iconInk = ink(widget, icon);
                check("cell: the line and its icon", Math.abs(iconInk.centerY() - lineInk.centerY()),
                        place + " " + iconInk.centerY() + " / " + lineInk.centerY());
            }

            TextView later = (TextView) find(item, R.id.arrivals_widget_later);
            TextView time = (TextView) find(item, R.id.arrivals_widget_time);
            boolean isTile = item instanceof FrameLayout
                    && ((LinearLayout) ((ViewGroup) item).getChildAt(1)).getOrientation() == LinearLayout.VERTICAL;
            if (isTile) {
                // The number is between the line above it and the exact time below it, or the end
                // of the tile
                double lineBottom = lineInk.bottom;
                double below = time == null ? field.bottom : ink(widget, time).top;
                double offset = (below - number.bottom - (number.top - lineBottom)) / 2;
                check("tile: the big number in its field", Math.abs(offset), place + " " + offset);
                if (later != null && later.length() > 0) {
                    RectF side = ink(widget, later);
                    check("tile: the later times around the number", Math.abs(side.centerY() - number.centerY()),
                            place + " " + side.centerY() + " / " + number.centerY());
                }
            } else {
                check("cell: the big number in its field", Math.abs(number.centerY() - field.exactCenterY()),
                        place + " " + number.centerY() + " / " + field.exactCenterY());
            }

            boolean hasLater = later != null && later.length() > 0;
            if (item instanceof LinearLayout && line.getParent() == minutesColumnRow(item)) {
                // The line, the later times and the exact time are on one or two rows
                TextView second = time != null ? time : hasLater ? later : null;
                boolean isOneRow = second == null || second.getParent() == line.getParent();
                if (isOneRow) {
                    check("cell: the line around the number", Math.abs(lineInk.centerY() - number.centerY()),
                            place + " " + lineInk.centerY() + " / " + number.centerY());
                    if (second != null) {
                        RectF secondInk = inkOfDigits(widget, second);
                        check("cell: one middle line of a row", Math.abs(secondInk.centerY() - lineInk.centerY()),
                                place + " " + secondInk.centerY() + " / " + lineInk.centerY());
                    }
                } else {
                    RectF secondInk = inkOfDigits(widget, second);
                    double middle = (lineInk.centerY() + secondInk.centerY()) / 2;
                    check("cell: the two rows around the number", Math.abs(middle - number.centerY()),
                            place + " " + middle + " / " + number.centerY());
                }
            } else if (item instanceof FrameLayout && !isTile) {
                double bottom = hasLater ? inkOfDigits(widget, later).bottom : lineInk.bottom;
                double middle = (lineInk.top + bottom) / 2;
                check("time tile: the line and the later times", Math.abs(middle - number.centerY()),
                        place + " " + middle + " / " + number.centerY());
            }

            View dot = find(item, R.id.arrivals_widget_live_dot);
            if (dot != null) {
                RectF dotInk = ink(widget, dot);
                double top = dotInk.top - field.top;
                double right = field.right - dotInk.right;
                check("dot: the same distance from the top and the right", Math.abs(top - right),
                        place + " " + top + " / " + right);
                // Only the tiles are a frame, the cells and the lines are rows
                int margin = item instanceof FrameLayout ? TILE_DOT_MARGIN : DOT_MARGIN;
                check("dot: the same in every size", Math.max(Math.abs(top - margin),
                        Math.abs(right - margin)), place + " " + top + " / " + right);
                // The dot is over the digits of the number, if their boxes meet
                double overlap = Math.min(number.right - dotInk.left, dotInk.bottom - number.top);
                check("dot: over the big number", Math.max(0, overlap), place + " " + number + " " + dotInk);
            }
        }
    }

    /**
     * Get the row of the line in a low layout, to tell it from the other layouts
     */
    private static Object minutesColumnRow(View item) {
        ViewGroup column = (ViewGroup) ((ViewGroup) item).getChildAt(1);
        return column.getChildAt(0);
    }

    /**
     * Turning the mode on changes only the sign, its words and the dot
     */
    private void compare(View off, Bitmap offPicture, View on, Bitmap onPicture, String place) {
        List<Rect> changing = new ArrayList<>();
        View sign = find(on, R.id.arrivals_widget_live);
        if (sign != null) {
            changing.add(getRect(on, sign));
        }
        for (View dot : findAll(on, R.id.arrivals_widget_live_dot)) {
            changing.add(getRect(on, dot));
        }

        int moved = 0;
        for (int x = 0; x < onPicture.getWidth(); x++) {
            for (int y = 0; y < onPicture.getHeight(); y++) {
                if (onPicture.getPixel(x, y) != offPicture.getPixel(x, y) && !contains(changing, x, y)) {
                    moved++;
                }
            }
        }
        check("on and off: pixels that change elsewhere", moved, place);
    }

    private static boolean contains(List<Rect> rects, int x, int y) {
        for (Rect rect : rects) {
            if (rect.contains(x, y)) {
                return true;
            }
        }
        return false;
    }

    private void check(String name, double difference, String place) {
        if (!largest.containsKey(name) || difference > largest.get(name)) {
            largest.put(name, difference);
            places.put(name, place);
        }
        // The dot and the digits should not meet at all
        double limit = name.startsWith("dot: over") || name.startsWith("on and off") ? 0 : LIMIT;
        if (difference > limit + 0.001) {
            failures.add(String.format(Locale.ENGLISH, "%s %.2f at %s", name, difference, place));
        }
    }

    /**
     * Get the bounds in the widget of what a view draws. It is drawn alone, so nothing else is
     * measured. A pixel that is partly covered counts partly, so the bounds are more exact than
     * a pixel.
     */
    private static RectF ink(View widget, View view) {
        return inkOfColumns(widget, view, 0, view.getWidth());
    }

    /**
     * Get the bounds of what a view draws between two of its columns
     */
    private static RectF inkOfColumns(View widget, View view, float from, float to) {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));

        int left = Math.max(0, (int) Math.floor(from));
        int right = Math.min(bitmap.getWidth(), (int) Math.ceil(to));
        double[] columns = new double[right - left];
        double[] rows = new double[bitmap.getHeight()];
        double full = 1;
        for (int x = left; x < right; x++) {
            for (int y = 0; y < bitmap.getHeight(); y++) {
                double alpha = bitmap.getPixel(x, y) >>> 24;
                columns[x - left] = Math.max(columns[x - left], alpha);
                rows[y] = Math.max(rows[y], alpha);
                full = Math.max(full, alpha);
            }
        }

        Rect rect = getRect(widget, view);
        float[] horizontal = getEnds(columns, full);
        float[] vertical = getEnds(rows, full);
        return new RectF(rect.left + left + horizontal[0], rect.top + vertical[0],
                rect.left + left + horizontal[1], rect.top + vertical[1]);
    }

    private static float[] getEnds(double[] line, double full) {
        int first = 0;
        while (first < line.length - 1 && line[first] < 0.1 * full) {
            first++;
        }
        int last = line.length - 1;
        while (last > first && line[last] < 0.1 * full) {
            last--;
        }
        return new float[]{(float) (first + 1 - line[first] / full), (float) (last + line[last] / full)};
    }

    private static Rect getRect(View widget, View view) {
        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        ((ViewGroup) widget).offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }

    /**
     * Get the bounds of the letters from start to end of a text
     */
    private static RectF ink(View widget, TextView view, int start, int end) {
        Layout layout = view.getLayout();
        float left = view.getCompoundPaddingLeft() + layout.getPrimaryHorizontal(start);
        float right = view.getCompoundPaddingLeft()
                + (end == view.length() ? layout.getLineRight(0) : layout.getPrimaryHorizontal(end));
        return inkOfColumns(widget, view, left, right);
    }

    /**
     * Only the digits or a capital letter of the words, because some letters have tails
     */
    private static RectF inkOfCapitals(View widget, TextView words) {
        String text = words.getText().toString();
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) {
                return ink(widget, words, i, text.length());
            }
        }
        return ink(widget, words, 0, 1);
    }

    /**
     * The commas go below the other characters
     */
    private static RectF inkOfDigits(View widget, TextView view) {
        int comma = view.getText().toString().indexOf(',');
        return comma < 0 ? ink(widget, view) : ink(widget, view, 0, comma);
    }

    private static View find(View view, int viewId) {
        List<View> found = findAll(view, viewId);
        return found.isEmpty() ? null : found.get(0);
    }

    /**
     * Find the visible views with this id
     */
    private static List<View> findAll(View view, int viewId) {
        List<View> found = new ArrayList<>();
        if (view.getVisibility() != View.VISIBLE) {
            return found;
        }
        if (view.getId() == viewId) {
            found.add(view);
        }
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            found.addAll(findAll(((ViewGroup) view).getChildAt(i), viewId));
        }
        return found;
    }

    private static ArrivalsWidgetData createData(boolean isOneLine) {
        VehicleEntity line = createVehicle("94", VehicleTypeEnum.BUS, 4, 12, 27);
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, isOneLine ? line : null);
        data.updatedAt = System.currentTimeMillis();
        data.setArrivals(isOneLine ? Collections.singletonList(line) : Arrays.asList(line,
                createVehicle("11", VehicleTypeEnum.TROLLEY, 6, 15), createVehicle("204", VehicleTypeEnum.BUS, 9, 31),
                createVehicle("5", VehicleTypeEnum.TRAM, 11, 24), createVehicle("72", VehicleTypeEnum.BUS, 14, 29),
                createVehicle("1", VehicleTypeEnum.TROLLEY, 18, 33)));
        return data;
    }

    private static VehicleEntity createVehicle(String number, VehicleTypeEnum type, int... minutes) {
        VehicleEntity vehicle = new VehicleEntity(number, type, "⮕ ТЕСТ");
        ArrayList<String> times = new ArrayList<>();
        for (int minute : minutes) {
            times.add(new SimpleDateFormat("kk:mm", Locale.ENGLISH)
                    .format(new Date(System.currentTimeMillis() + minute * 60 * 1000)));
        }
        vehicle.setArrivalTimes(times);
        return vehicle;
    }
}
