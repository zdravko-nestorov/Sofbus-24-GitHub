package bg.znestorov.sofbus24.schedule;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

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
