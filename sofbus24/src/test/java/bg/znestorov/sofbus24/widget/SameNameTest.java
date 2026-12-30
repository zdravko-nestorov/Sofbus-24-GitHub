package bg.znestorov.sofbus24.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.KeyguardManager;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAppWidgetManager;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

/**
 * Two stops of a street often have the same name, so their widgets differ only by the number of the stop.
 * It goes before the words of the live mode then. The real letters are measured here.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SameNameTest {

    private static final String NAME = "14-ТИ ДКЦ";

    private Activity activity;
    private ShadowAppWidgetManager widgets;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        widgets = shadowOf(AppWidgetManager.getInstance(activity));
        // Then nothing asks the site
        shadowOf((KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(true);
    }

    @Test
    public void sameName_theNumberGoesBeforeTheWords() {
        int first = addWidget("0010", NAME, 250);
        assertHead(first, null, true);
        int second = addWidget("0011", NAME, 250);
        assertHead(second, "0011", false);

        for (boolean isLive : new boolean[]{false, true}) {
            ArrivalsWidget.setLive(activity, first, isLive);
            assertHead(first, "0010", false);
        }

        // The words come back after a removal
        new ArrivalsWidget().onDeleted(activity, new int[]{second});
        assertHead(first, null, true);
    }

    /**
     * The settings have another context, but the head of the other widget should be the same with it
     */
    @Test
    public void drawnByTheSettings_hasTheSameHead() {
        int first = addWidget("0010", NAME, 250);
        int second = addWidget("0011", NAME, 250);
        Activity settings = openSettings(second);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        assertHead(first, "0010", false);

        settings = openSettings(second);
        ListView stations = settings.findViewById(R.id.arrivals_widget_setup_stations);
        stations.setAdapter(new ArrivalsWidgetStationAdapter(settings, ArrivalsWidgetStation.create(settings,
                Collections.singletonList(new StationEntity("1", "1287", "ПЛ. ОРЛОВ МОСТ", "", "",
                        VehicleTypeEnum.BTT, ""))), false));
        stations.performItemClick(null, 0, 0);
        settings.findViewById(R.id.arrivals_widget_setup_save).performClick();
        assertHead(first, null, true);
    }

    private Activity openSettings(int widgetId) {
        ActivityController<ArrivalsWidgetActivity> controller = Robolectric.buildActivity(
                ArrivalsWidgetActivity.class, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        // Each screen has its own list of the widgets in the tests
        ReflectionHelpers.<Map<Integer, Object>>getField(
                shadowOf(AppWidgetManager.getInstance(controller.get())), "widgetInfos")
                .putAll(ReflectionHelpers.<Map<Integer, Object>>getField(widgets, "widgetInfos"));
        return controller.setup().get();
    }

    /**
     * The names in the database are not always with the same letters
     */
    @Test
    public void nameWithSmallLetters_isTheSame() {
        int first = addWidget("2234", "УЛ. ХЕМУС", 250);
        assertHead(first, null, true);
        addWidget("2235", "Ул. Хемус", 250);
        draw(first);
        assertHead(first, "2234", false);
    }

    @Test
    public void otherWidgets_changeNothing() {
        int first = addWidget("0010", NAME, 250);
        addWidget("1287", "ПЛ. ОРЛОВ МОСТ", 250);
        int sameStop = addWidget("0010", NAME, 250);
        save(widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget), "3001", NAME,
                VehicleTypeEnum.METRO1);
        // This one is not on the home screen any more
        save(99, "0011", NAME, VehicleTypeEnum.BTT);

        for (int widgetId : new int[]{first, sameStop}) {
            draw(widgetId);
            assertHead(widgetId, null, true);
        }
    }

    /**
     * Both are shown where they fit, and in a widget without a place for the number nothing changes
     */
    @Test
    public void allSizes_onlyTheWordsGiveTheirPlaceToTheNumber() {
        int changed = 0;
        for (String name : new String[]{NAME, "ПЛ. ОРЛОВ МОСТ", "МНОГО ДЪЛГО ИМЕ НА СПИРКА В СОФИЯ"}) {
            for (int width = 110; width <= 500; width += 10) {
                String message = name + " " + width;
                int first = addWidget("0010", name, width);
                String number = getText(first, R.id.arrivals_widget_station_number);
                boolean hasWords = getText(first, R.id.arrivals_widget_live_words) != null;
                int second = addWidget("0011", name, width);
                draw(first);

                if (Objects.equals(number, getText(first, R.id.arrivals_widget_station_number))) {
                    assertEquals(message, hasWords, getText(first, R.id.arrivals_widget_live_words) != null);
                } else {
                    assertNull(message, number);
                    assertTrue(message, hasWords);
                    assertHead(first, "0010", false);
                    changed++;
                }
                new ArrivalsWidget().onDeleted(activity, new int[]{first, second});
            }
        }
        assertTrue("Changed: " + changed, changed > 0);

        // A wide widget has a place for all
        addWidget("0011", NAME, 360);
        assertHead(addWidget("0010", NAME, 360), "0010", true);
    }

    private int addWidget(String number, String name, int width) {
        int widgetId = widgets.createWidget(ArrivalsWidget.class, R.layout.arrivals_widget);
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110);
        AppWidgetManager.getInstance(activity).updateAppWidgetOptions(widgetId, options);
        save(widgetId, number, name, VehicleTypeEnum.BTT);
        draw(widgetId);
        return widgetId;
    }

    private void save(int widgetId, String number, String name, VehicleTypeEnum type) {
        ArrivalsWidgetData data = new ArrivalsWidgetData(
                new StationEntity("1", number, name, "", "", type, ""), Collections.emptyList());
        data.updatedAt = System.currentTimeMillis();
        data.checkedAt = data.updatedAt;
        ArrivalsWidget.save(activity, widgetId, data);
    }

    private void draw(int widgetId) {
        activity.sendBroadcast(ArrivalsWidget.createUpdateIntent(activity, widgetId));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void assertHead(int widgetId, String number, boolean hasWords) {
        assertEquals(number, getText(widgetId, R.id.arrivals_widget_station_number));
        assertEquals(hasWords, getText(widgetId, R.id.arrivals_widget_live_words) != null);
    }

    private String getText(int widgetId, int viewId) {
        TextView view = widgets.getViewFor(widgetId).findViewById(viewId);
        return view == null || view.getVisibility() != View.VISIBLE ? null : view.getText().toString();
    }

}
