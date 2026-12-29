package bg.znestorov.sofbus24.schedule;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.Layout;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.GridView;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the rows of the lines
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScheduleVehicleAdapterTest {

    @Test
    @Config(qualifiers = "bg-w320dp-h568dp-port-xhdpi")
    public void smallPhone_theWholeDirectionIsVisible() {
        assertEquals(Collections.emptyList(), getCutDirections(createRows()));
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 1.3f)
    public void phoneWithALargeFont_theWholeDirectionIsVisible() {
        assertEquals(Collections.emptyList(), getCutDirections(createRows()));
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void phone_theShortDirectionHasOneLine() {
        TextView direction = getDirection(createRow("ЗООПАРКА - КМЕТСТВО ЖЕЛЕЗНИЦА", 360 * 2));

        assertEquals(1, direction.getLineCount());
        assertEquals(direction.getLineHeight(), direction.getHeight(), 6);
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w600dp-h960dp-port-xhdpi")
    public void smallTablet_theWholeDirectionIsVisible() {
        // The rows of the grid have two lines, and that is not enough for the longest names
        assertGridIsRight(54);
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w960dp-h600dp-land-xhdpi")
    public void smallTabletInLandscape_theWholeDirectionIsVisible() {
        assertGridIsRight(Integer.MAX_VALUE);
    }

    @Test
    @Config(qualifiers = "bg-sw800dp-w1280dp-h800dp-land-xhdpi")
    public void largeTablet_theWholeDirectionIsVisible() {
        assertGridIsRight(Integer.MAX_VALUE);
    }

    /**
     * The letter is Cyrillic in the first two lines and Latin in the last one, but it looks the same
     */
    @Test
    public void search_bothLettersXAreTheSame() throws Exception {
        for (String language : new String[]{"bg", "en"}) {
            Activity activity = TestSupport.createActivity();
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            List<VehicleEntity> vehicles = new ArrayList<>();
            for (String number : new String[]{"9", "\u04259", "\u042510", "X43", "N1", "204"}) {
                vehicles.add(new VehicleEntity(number, VehicleTypeEnum.BUS, ""));
            }
            ScheduleVehicleAdapter adapter = new ScheduleVehicleAdapter(activity,
                    new View(activity), new TextView(activity), "", vehicles);

            for (String letter : new String[]{"X", "x", "\u0425", "\u0445"}) {
                assertEquals(Arrays.asList("\u04259"), search(adapter, letter + "9"));
                assertEquals(Arrays.asList("\u042510"), search(adapter, letter + "10 "));
                assertEquals(Arrays.asList("X43"), search(adapter, letter + "43"));
                assertEquals(Arrays.asList("\u04259", "\u042510", "X43"), search(adapter, letter));
            }
            assertEquals(Arrays.asList("9", "\u04259"), search(adapter, "9"));
            assertEquals(Arrays.asList("N1"), search(adapter, "n1"));
        }
    }

    private static List<String> search(ScheduleVehicleAdapter adapter, String text) throws Exception {
        CountDownLatch filtered = new CountDownLatch(1);
        adapter.getFilter().filter(text, count -> filtered.countDown());
        // The filter works in another thread and publishes the result in this one
        for (int i = 0; i < 500 && filtered.getCount() > 0; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(0, filtered.getCount());

        List<String> numbers = new ArrayList<>();
        for (int i = 0; i < adapter.getCount(); i++) {
            numbers.add(adapter.getItem(i).getNumber());
        }
        return numbers;
    }

    /**
     * The grid takes the height of a row from its last item only, so all of them have the same one
     */
    private static void assertGridIsRight(int longestName) {
        List<View> rows = createRows();
        Set<Integer> heights = new HashSet<>();
        for (View row : rows) {
            heights.add(row.getHeight());
        }

        for (String direction : getCutDirections(rows)) {
            assertTrue(direction, direction.length() > longestName);
        }
        assertEquals("heights " + heights, 1, heights.size());
    }

    private static List<String> getCutDirections(List<View> rows) {
        List<String> cut = new ArrayList<>();
        for (View row : rows) {
            TextView direction = getDirection(row);
            Layout layout = direction.getLayout();
            if (layout.getEllipsisCount(layout.getLineCount() - 1) > 0) {
                cut.add(direction.getText().toString());
            }
        }
        return cut;
    }

    /**
     * Create the rows of all lines in the database, as wide as they are on this screen
     */
    private static List<View> createRows() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        List<VehicleEntity> vehicles = new ArrayList<>();
        VehiclesDataSource vehiclesDatasource = new VehiclesDataSource(activity);
        vehiclesDatasource.open();
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.TRAM, VehicleTypeEnum.METRO}) {
            vehicles.addAll(vehiclesDatasource.getVehiclesViaSearch(type, ""));
        }
        vehiclesDatasource.close();
        assertFalse(vehicles.isEmpty());

        ScheduleVehicleAdapter adapter = new ScheduleVehicleAdapter(activity, null, null, "", vehicles);
        List<View> rows = new ArrayList<>();
        int width = getRowWidth(activity);
        for (int i = 0; i < vehicles.size(); i++) {
            rows.add(layoutRow(adapter.getView(i, null, null), width));
        }
        return rows;
    }

    private static View createRow(String direction, int width) {
        List<VehicleEntity> vehicles = Collections.singletonList(
                new VehicleEntity("98", VehicleTypeEnum.BUS, direction));
        return layoutRow(new ScheduleVehicleAdapter(TestSupport.createActivity(), null, null, "", vehicles)
                .getView(0, null, null), width);
    }

    private static int getRowWidth(Activity activity) {
        DisplayMetrics screen = activity.getResources().getDisplayMetrics();
        View list = activity.getLayoutInflater().inflate(R.layout.activity_schedule_vehicle_fragment, null);
        list.measure(View.MeasureSpec.makeMeasureSpec(screen.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screen.heightPixels, View.MeasureSpec.EXACTLY));

        // Only the tablets have a grid
        GridView grid = list.findViewById(R.id.schedule_vehicle_list_grid_view);
        return grid == null ? screen.widthPixels : grid.getColumnWidth();
    }

    private static View layoutRow(View row, int width) {
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
        return row;
    }

    private static TextView getDirection(View row) {
        return row.findViewById(R.id.schedule_item_vehicle_direction);
    }
}
