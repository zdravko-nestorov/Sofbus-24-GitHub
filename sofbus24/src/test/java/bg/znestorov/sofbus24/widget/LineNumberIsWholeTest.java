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
import java.util.ArrayList;
import java.util.Collections;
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
 * Without its last character the number of a line is of another line, so it must always be whole. A text
 * that has no space goes on a second row, and only the first row is visible.
 */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LineNumberIsWholeTest {

    private static final int DENSITY = 3;
    private static final StationEntity STATION = new StationEntity(
            "1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "", VehicleTypeEnum.BTT, "");
    private static final String ARRIVAL = Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL;
    private static final String REMAINING = Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE;

    private Activity activity;

    @Before
    public void setUp() throws Exception {
        TestSupport.waitForTheMinute(20000);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    /**
     * A low widget of two columns at a metro station, where M1 and M4 stop at the same place
     */
    @Test
    public void metroWithHours_lowWidget() {
        assertNothingIsCut(ARRIVAL, 5, 100, 150, 200, VehicleTypeEnum.METRO1, "M1", "M4");
    }

    @Test
    public void nightBusesWithHours_lowWidget() {
        assertNothingIsCut(ARRIVAL, 5, 100, 150, 200, VehicleTypeEnum.BUS, "N1", "N2", "N3", "N4");
    }

    /**
     * The minutes of three digits take more place than the counted 32dp
     */
    @Test
    public void busesAfterMoreThan99Minutes_lowWidget() {
        assertNothingIsCut(REMAINING, 110, 100, 150, 345, VehicleTypeEnum.BUS, "304", "204", "Х10", "94");
    }

    /**
     * Four lines in two rows, so there are two columns
     */
    @Test
    public void busesWithHours_largeWidget() {
        assertNothingIsCut(ARRIVAL, 5, 140, 150, 345, VehicleTypeEnum.BUS, "304", "204", "94", "5");
    }

    private void assertNothingIsCut(String timeType, int firstMinutes, int height, int minWidth, int maxWidth,
                                    VehicleTypeEnum type, String... lines) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
        List<VehicleEntity> vehicles = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            VehicleTypeEnum lineType = "M4".equals(lines[i]) ? VehicleTypeEnum.METRO4 : type;
            VehicleEntity vehicle = new VehicleEntity(lines[i], lineType, "⮕ ТЕСТ");
            vehicle.setArrivalTimes(new ArrayList<>(Collections.singletonList(
                    new SimpleDateFormat("kk:mm", Locale.ENGLISH).format(
                            new Date(System.currentTimeMillis() + (firstMinutes + i) * 60000L)))));
            vehicles.add(vehicle);
        }
        ArrivalsWidgetData data = new ArrivalsWidgetData(STATION, null);
        data.updatedAt = System.currentTimeMillis();
        data.checkedAt = data.updatedAt;
        data.setArrivals(vehicles);

        Map<String, TreeSet<Integer>> cut = new TreeMap<>();
        for (int width = minWidth; width <= maxWidth; width++) {
            View widget = draw(data, width, height);
            for (TextView line : findTexts(widget, R.id.arrivals_widget_line, new ArrayList<>())) {
                String text = line.getText().toString();
                String shown = text.substring(0, line.getLayout().getLineEnd(0));
                if (!shown.equals(text)) {
                    cut.computeIfAbsent(text + " is shown as " + shown + " at the widths",
                            key -> new TreeSet<>()).add(width);
                }
            }
        }
        assertEquals(cut.toString(), 0, cut.size());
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
