package bg.znestorov.sofbus24.schedule;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.preference.PreferenceManager;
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

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.OldSpelling;

/**
 * Tests with the rows of the lines
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScheduleVehicleAdapterTest {

    private static final int HEIGHT_OF_ALL_ROWS = 200000;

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
        assertGridIsRight(true);
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w960dp-h600dp-land-xhdpi")
    public void smallTabletInLandscape_theWholeDirectionIsVisible() {
        assertGridIsRight(true);
    }

    @Test
    @Config(qualifiers = "bg-sw800dp-w1280dp-h800dp-land-xhdpi")
    public void largeTablet_theWholeDirectionIsVisible() {
        assertGridIsRight(true);
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w600dp-h960dp-port-xhdpi", fontScale = 1.3f)
    public void smallTabletWithALargeFont_theEndOfTheDirectionIsVisible() {
        assertGridIsRight(false);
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

    /**
     * Every line of the database is found by its direction, written in the official and in the old
     * Latin spelling
     */
    @Test
    public void search_everyLineByBothSpellings() throws Exception {
        Activity activity = TestSupport.createActivityWithStationsDb();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        VehiclesDataSource vehiclesDataSource = new VehiclesDataSource(activity);
        vehiclesDataSource.open();
        List<VehicleEntity> vehicles = vehiclesDataSource.getAllVehicles();
        vehiclesDataSource.close();
        ScheduleVehicleAdapter adapter = new ScheduleVehicleAdapter(activity,
                new View(activity), new TextView(activity), "", vehicles);

        assertEquals(TestSupport.count(activity, "SOF_VEHI"), vehicles.size());
        for (VehicleEntity vehicle : vehicles) {
            String direction = vehicle.getOriginalDirection();
            for (String text : new String[]{vehicle.getDirection(), OldSpelling.of(direction),
                    direction, vehicle.getNumber()}) {
                TestSupport.filter(adapter.getFilter(), text);

                assertTrue(direction + " - " + text, getRows(adapter).contains(vehicle));
            }
        }
    }

    private static List<VehicleEntity> getRows(ScheduleVehicleAdapter adapter) {
        List<VehicleEntity> rows = new ArrayList<>();
        for (int i = 0; i < adapter.getCount(); i++) {
            rows.add(adapter.getItem(i));
        }
        return rows;
    }

    private static List<String> search(ScheduleVehicleAdapter adapter, String text) throws Exception {
        TestSupport.filter(adapter.getFilter(), text);

        List<String> numbers = new ArrayList<>();
        for (int i = 0; i < adapter.getCount(); i++) {
            numbers.add(adapter.getItem(i).getNumber());
        }
        return numbers;
    }

    /**
     * The grid looks only at the last item of a row, so all items of a row must be as high as the highest one
     */
    private static void assertGridIsRight(boolean isEachWhole) {
        Activity activity = TestSupport.createActivityWithStationsDb();
        DisplayMetrics screen = activity.getResources().getDisplayMetrics();
        View list = activity.getLayoutInflater().inflate(R.layout.activity_schedule_vehicle_fragment, null);
        GridView grid = list.findViewById(R.id.schedule_vehicle_list_grid_view);
        List<VehicleEntity> vehicles = getVehicles(activity);
        grid.setAdapter(new ScheduleVehicleAdapter(activity, null, null, "", vehicles));
        grid.getLayoutParams().height = HEIGHT_OF_ALL_ROWS;
        list.measure(View.MeasureSpec.makeMeasureSpec(screen.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT_OF_ALL_ROWS, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, screen.widthPixels, HEIGHT_OF_ALL_ROWS);

        int columns = grid.getNumColumns();
        assertTrue(columns > 1);
        assertEquals("All rows are on the screen, " + grid.getHeight(), vehicles.size(), grid.getChildCount());
        Set<Integer> heights = new HashSet<>();
        for (int first = 0; first < vehicles.size(); first += columns) {
            Set<Integer> rowHeights = new HashSet<>();
            int highestText = 0;
            for (int position = first; position < Math.min(first + columns, vehicles.size()); position++) {
                View item = grid.getChildAt(position);
                TextView direction = getDirection(item);
                assertIsWholeOrHasItsEnd(vehicles.get(position).getDirection(), direction.getText().toString(), isEachWhole);
                rowHeights.add(item.getHeight());
                highestText = Math.max(highestText, item.getPaddingBottom()
                        + TestSupport.getBounds(item, R.id.schedule_item_vehicle_direction).bottom);
            }
            assertEquals("row " + first / columns + ": " + rowHeights, 1, rowHeights.size());
            assertTrue(rowHeights.iterator().next() >= highestText);
            heights.addAll(rowHeights);
        }
        assertTrue("A row is higher only when it needs that: " + heights, heights.size() > 1);
    }

    private static void assertIsWholeOrHasItsEnd(String direction, String shown, boolean isWhole) {
        int dots = shown.indexOf('\u2026');
        if (isWhole || dots < 0) {
            assertEquals(direction, shown);
        } else {
            assertTrue(shown, shown.length() > 40 && direction.endsWith(shown.substring(dots + 1)));
        }
    }

    private static List<String> getCutDirections(List<View> rows) {
        List<String> cut = new ArrayList<>();
        for (View row : rows) {
            String direction = getDirection(row).getText().toString();
            if (direction.contains("\u2026")) {
                cut.add(direction);
            }
        }
        return cut;
    }

    /**
     * Create the rows of all lines in the database, as wide as they are on this screen
     */
    private static List<View> createRows() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        List<VehicleEntity> vehicles = getVehicles(activity);
        ScheduleVehicleAdapter adapter = new ScheduleVehicleAdapter(activity, null, null, "", vehicles);
        List<View> rows = new ArrayList<>();
        int width = activity.getResources().getDisplayMetrics().widthPixels;
        for (int i = 0; i < vehicles.size(); i++) {
            rows.add(layoutRow(adapter.getView(i, null, null), width));
        }
        return rows;
    }

    private static List<VehicleEntity> getVehicles(Activity activity) {
        List<VehicleEntity> vehicles = new ArrayList<>();
        VehiclesDataSource vehiclesDatasource = new VehiclesDataSource(activity);
        vehiclesDatasource.open();
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.TRAM, VehicleTypeEnum.METRO}) {
            vehicles.addAll(vehiclesDatasource.getVehiclesViaSearch(type, ""));
        }
        vehiclesDatasource.close();
        assertFalse(vehicles.isEmpty());
        return vehicles;
    }

    private static View createRow(String direction, int width) {
        List<VehicleEntity> vehicles = Collections.singletonList(
                new VehicleEntity("98", VehicleTypeEnum.BUS, direction));
        return layoutRow(new ScheduleVehicleAdapter(TestSupport.createActivity(), null, null, "", vehicles)
                .getView(0, null, null), width);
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

    @Test
    public void search_theTypedTextIsShownAsItIs() throws Exception {
        Activity activity = TestSupport.createActivity();
        TextView message = new TextView(activity);
        ScheduleVehicleAdapter adapter = new ScheduleVehicleAdapter(activity, new View(activity), message,
                "Автобуси", new ArrayList<>());

        TestSupport.filter(adapter.getFilter(), "<b>5 & 7");

        assertEquals("Няма намерени резултати за <b>5 & 7 в секция Автобуси. Моля, опитайте с други критерии за"
                + " търсене.", message.getText().toString());
    }
}
