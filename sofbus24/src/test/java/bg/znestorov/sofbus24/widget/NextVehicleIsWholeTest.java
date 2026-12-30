package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;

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
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The next vehicle and the exact time next to the minutes are whole or missing, also when the first vehicle
 * comes after more than 99 minutes
 */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NextVehicleIsWholeTest {

    private static final int DENSITY = 3;
    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");

    private static final String[] BUSES = {"94", "304", "72", "204"};

    private Activity activity;

    @Before
    public void setUp() throws Exception {
        TestSupport.waitForTheMinute(20000);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    @Test
    public void narrowWidget_minutes() {
        assertNothingIsCut(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE, 110, 100, 149, BUSES);
    }

    @Test
    public void narrowWidget_bothTimes() {
        assertNothingIsCut("timeBoth", 110, 100, 149, BUSES);
    }

    @Test
    public void lowWidget_bothTimes() {
        assertNothingIsCut("timeBoth", 110, 150, 345, BUSES);
    }

    /**
     * Here the minutes are usual, but the hour takes a little more place than the counted one
     */
    @Test
    public void lowWidget_hours() {
        assertNothingIsCut(Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL, 5, 150, 200, "94", "72", "11", "5");
    }

    private void assertNothingIsCut(String timeType, int firstMinutes, int minWidth, int maxWidth,
                                    String... lines) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, Collections.emptyList());
        data.updatedAt = System.currentTimeMillis();
        data.checkedAt = data.updatedAt;
        List<VehicleEntity> vehicles = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            vehicles.add(createVehicle(lines[i], firstMinutes + i, firstMinutes + i + 20));
        }
        data.setArrivals(vehicles);

        Map<String, TreeSet<Integer>> cut = new TreeMap<>();
        for (int width = minWidth; width <= maxWidth; width++) {
            View widget = draw(data, width, 100);
            for (int id : new int[]{R.id.arrivals_widget_later, R.id.arrivals_widget_time}) {
                for (TextView text : findTexts(widget, id, new ArrayList<>())) {
                    boolean isShortened = text.length() > 0 && text.getLayout().getEllipsisCount(0) > 0;
                    boolean isLongerThanItsView = text.length() > 0
                            && text.getLayout().getLineEnd(0) < text.length();
                    int outside = text.getRight() - ((View) text.getParent()).getWidth();
                    if (isShortened || isLongerThanItsView || outside > 0) {
                        String name = activity.getResources().getResourceEntryName(id);
                        cut.computeIfAbsent(name + (isShortened ? " with dots" : " without its end")
                                + " at the widths", key -> new TreeSet<>()).add(width);
                    }
                }
            }
        }
        assertEquals(cut.toString(), 0, cut.size());
    }

    private static VehicleEntity createVehicle(String number, int... minutes) {
        VehicleEntity vehicle = new VehicleEntity(number, VehicleTypeEnum.BUS, "⮕ ТЕСТ");
        ArrayList<String> times = new ArrayList<>();
        for (int minute : minutes) {
            times.add(new SimpleDateFormat("kk:mm", Locale.ENGLISH)
                    .format(new Date(System.currentTimeMillis() + minute * 60000L)));
        }
        vehicle.setArrivalTimes(times);
        return vehicle;
    }

    private View draw(ArrivalsWidgetData data, int width, int height) {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height);
        View widget = new ArrivalsWidgetRenderer(activity, data, options, true).createViews(1)
                .apply(activity, new FrameLayout(activity));
        widget.measure(View.MeasureSpec.makeMeasureSpec(width * DENSITY, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height * DENSITY, View.MeasureSpec.EXACTLY));
        widget.layout(0, 0, width * DENSITY, height * DENSITY);
        return widget;
    }

    /**
     * Find the visible texts with this id
     */
    private static List<TextView> findTexts(View view, int viewId, List<TextView> found) {
        if (view.getVisibility() == View.VISIBLE) {
            if (view.getId() == viewId) {
                found.add((TextView) view);
            }
            for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
                findTexts(((ViewGroup) view).getChildAt(i), viewId, found);
            }
        }
        return found;
    }

}
