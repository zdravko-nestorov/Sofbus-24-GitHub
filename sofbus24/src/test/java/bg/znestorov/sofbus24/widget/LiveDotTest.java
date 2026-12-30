package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The green dot of a live widget has a free space around it: to every letter and digit in its field, and
 * to the round edge of the field. It is measured on the drawn pictures, in dp.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LiveDotTest {

    /**
     * The smallest space in dp to a text and to the edge of the field
     */
    private static final float SPACE = 0.8f;

    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");
    /**
     * From the smallest size that Android allows. The rows are the lowest just before one more row fits.
     */
    private static final int[] WIDTHS = {100, 120, 149, 150, 200, 249, 250, 280, 330, 400};
    private static final int[] HEIGHTS = {50, 60, 67, 68, 73, 74, 84, 105, 110, 115, 129, 130, 149, 164, 182, 187, 233, 400};
    private static final int[] MINUTES = {1, 5, 7, 15, 58, 115, 188};

    private final Map<String, String> closest = new TreeMap<>();
    private final Map<String, Float> spaces = new TreeMap<>();
    private final List<String> failures = new ArrayList<>();

    /**
     * Only very old tablets have it. Everything is rounded to whole pixels of 1dp, so the dot may be right next to
     * a digit, but never over it.
     */
    @Test
    @Config(qualifiers = "mdpi")
    public void dot_onAScreenOf160Dpi() throws InterruptedException {
        assertDots(0);
    }

    /**
     * One pixel is 0.67dp there
     */
    @Test
    @Config(qualifiers = "hdpi")
    public void dot_onAScreenOf240Dpi() throws InterruptedException {
        assertDots(0.66f);
    }

    @Test
    @Config(qualifiers = "420dpi")
    public void dot_onAScreenOf420Dpi() throws InterruptedException {
        assertDots(SPACE);
    }

    private void assertDots(float space) throws InterruptedException {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ArrivalsWidgetLive.turnOn(activity, 1);
        int dots = 0;
        for (String timeType : new String[]{Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE,
                Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL, "timeBoth"}) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
            for (float fontScale : new float[]{1, 1.3f, 2}) {
                Configuration configuration = new Configuration(activity.getResources().getConfiguration());
                configuration.fontScale = fontScale;
                Context context = activity.createConfigurationContext(configuration);
                for (int width : WIDTHS) {
                    for (int height : HEIGHTS) {
                        for (int minutes : MINUTES) {
                            // The names of the lines are of different lengths too
                            String number = minutes % 2 == 0 ? "204" : "N4";
                            dots += measure(activity, context, space, new int[]{width, height}, number, minutes,
                                    timeType + " font " + fontScale + " " + width + "x" + height + " " + number
                                            + " in " + minutes);
                        }
                    }
                }
            }
        }

        for (String name : spaces.keySet()) {
            System.out.printf(Locale.ENGLISH, "  %-30s %.2f dp at %s%n", name, spaces.get(name), closest.get(name));
        }
        assertTrue("Dots: " + dots, dots > 3000);
        assertEquals(failures.size() + " dots: " + failures.subList(0, Math.min(10, failures.size())), 0, failures.size());
    }

    private int measure(Activity activity, Context context, float space, int[] size, String number, int minutes,
                        String place)
            throws InterruptedException {
        TestSupport.waitForTheMinute(1000);
        VehicleEntity vehicle = new VehicleEntity(number, VehicleTypeEnum.BUS, "⮕ ТЕСТ");
        List<String> times = new ArrayList<>();
        for (int next : new int[]{0, 13}) {
            times.add(new SimpleDateFormat("kk:mm", Locale.ENGLISH).format(
                    new Date(System.currentTimeMillis() + (minutes + next) * 60000L)));
        }
        vehicle.setArrivalTimes(new ArrayList<>(times));
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Collections.emptyList());
        data.updatedAt = System.currentTimeMillis();
        data.setArrivals(Collections.singletonList(vehicle));

        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, size[0]);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, size[1]);
        float density = context.getResources().getDisplayMetrics().density;
        ViewGroup widget = (ViewGroup) new ArrivalsWidgetRenderer(context, data, options, true).createViews(1)
                .apply(context, new FrameLayout(activity));
        widget.measure(View.MeasureSpec.makeMeasureSpec(Math.round(size[0] * density), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.round(size[1] * density), View.MeasureSpec.EXACTLY));
        widget.layout(0, 0, widget.getMeasuredWidth(), widget.getMeasuredHeight());

        View dot = widget.findViewById(R.id.arrivals_widget_live_dot);
        if (dot == null || dot.getVisibility() != View.VISIBLE) {
            return 0;
        }
        Rect dotRect = getRect(widget, dot);
        float x = dotRect.exactCenterX();
        float y = dotRect.exactCenterY();
        float radius = dotRect.width() / 2f;
        ViewGroup item = widget.findViewById(R.id.arrivals_widget_item);
        String layout = item instanceof FrameLayout ? "tile" : "row";

        float text = Float.MAX_VALUE;
        for (TextView view : findTexts(item, new ArrayList<>())) {
            text = Math.min(text, getDistance(widget, view, x, y, true));
        }
        check(layout + ": to the texts", (text - radius) / density, space, place);
        View field = item.findViewById(R.id.arrivals_widget_background);
        check(layout + ": to the edge", (getDistance(widget, field, x, y, false) - radius) / density, space, place);
        return 1;
    }

    private void check(String name, float space, float needed, String place) {
        if (!spaces.containsKey(name) || space < spaces.get(name)) {
            spaces.put(name, space);
            closest.put(name, place);
        }
        if (space < needed) {
            failures.add(String.format(Locale.ENGLISH, "%s %.2f dp, %s", name, space, place));
        }
    }

    /**
     * Get the distance in pixels from a point to the nearest pixel that a view draws, or to the nearest one
     * that it leaves empty (outside of it everything is empty)
     */
    private static float getDistance(ViewGroup widget, View view, float x, float y, boolean isDrawn) {
        Rect rect = getRect(widget, view);
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, view.getWidth()), Math.max(1, view.getHeight()),
                Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));

        double distance = Double.MAX_VALUE;
        int border = isDrawn ? 0 : 1;
        for (int row = -border; row < bitmap.getHeight() + border; row++) {
            for (int column = -border; column < bitmap.getWidth() + border; column++) {
                boolean isInside = row >= 0 && column >= 0 && row < bitmap.getHeight() && column < bitmap.getWidth();
                int alpha = isInside ? bitmap.getPixel(column, row) >>> 24 : 0;
                if (isDrawn == alpha > 127) {
                    // To the nearest side of the pixel
                    double toX = Math.max(0, Math.abs(rect.left + column + 0.5 - x) - 0.5);
                    double toY = Math.max(0, Math.abs(rect.top + row + 0.5 - y) - 0.5);
                    distance = Math.min(distance, Math.hypot(toX, toY));
                }
            }
        }
        return (float) distance;
    }

    private static Rect getRect(ViewGroup widget, View view) {
        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        widget.offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }

    private static List<TextView> findTexts(View view, List<TextView> texts) {
        if (view.getVisibility() == View.VISIBLE) {
            if (view instanceof TextView) {
                texts.add((TextView) view);
            }
            for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
                findTexts(((ViewGroup) view).getChildAt(i), texts);
            }
        }
        return texts;
    }
}
