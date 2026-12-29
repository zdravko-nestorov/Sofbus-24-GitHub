package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the names of all stops in the rows of the lists
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NameTextViewTest {

    private static final String LONGEST_NAME = "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ";
    private static final String TOO_LONG_NAME = LONGEST_NAME + " - " + LONGEST_NAME + " - КРАЙ";

    // The rows with the name of a stop or a direction
    private static final int[][] ROWS = {
            {R.layout.activity_virtual_boards_list_item, R.id.vb_item_station_name},
            {R.layout.activity_public_transport_list_item, R.id.pt_item_station_name},
            {R.layout.activity_closest_stations_list_item, R.id.cs_list_item_station_caption},
            {R.layout.activity_history_list_item, R.id.history_item_search_text},
            {R.layout.activity_schedule_vehicle_list_item, R.id.schedule_item_vehicle_direction},
            {R.layout.activity_favourites_list_item, R.id.favourites_item_station_name},
            {R.layout.activity_favourites_info_list_item, R.id.favourites_info_item_name},
            {R.layout.activity_virtual_boards_time_list_item, R.id.vb_time_item_vehicle_direction}};

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void normalFont_allNamesAreWhole() {
        assertNamesAreWhole();
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 1.15f)
    public void largerFont_allNamesAreWhole() {
        assertNamesAreWhole();
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 1.3f)
    public void largeFont_allNamesAreWhole() {
        assertNamesAreWhole();
    }

    @Test
    @Config(qualifiers = "bg-w320dp-h568dp-port-xhdpi", fontScale = 2f)
    public void largestFont_allNamesAreWhole() {
        assertNamesAreWhole();
    }

    /**
     * The height of the tabs is fixed, so more lines would be under their edge
     */
    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 1.3f)
    public void largeFont_theTabsKeepTheirLines() {
        TextView tab = (TextView) TestSupport.createActivity().getLayoutInflater()
                .inflate(R.layout.activity_public_transport_tab, null);

        assertEquals(3, tab.getMaxLines());
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void tooLongName_onlyTheMiddleIsLeftOut() {
        Activity activity = TestSupport.createActivity();
        for (int[] row : ROWS) {
            View view = activity.getLayoutInflater().inflate(row[0], null);
            String shown = getShownName(view, row[1], TOO_LONG_NAME + " " + TOO_LONG_NAME);

            assertTrue(shown, shown.startsWith("РАЗКЛОНА ЗА ") && shown.endsWith(" - КРАЙ"));
            assertEquals(shown, 3, ((TextView) view.findViewById(row[1])).getLineCount());

            // The row is used again for a short name
            assertEquals("А - Б", getShownName(view, row[1], "А - Б"));
        }
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void tooLongName_talkBackReadsTheWholeName() {
        View view = TestSupport.createActivity().getLayoutInflater()
                .inflate(R.layout.activity_virtual_boards_list_item, null);
        String name = TOO_LONG_NAME + " " + TOO_LONG_NAME;
        assertFalse(name.equals(getShownName(view, R.id.vb_item_station_name, name)));

        AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
        view.findViewById(R.id.vb_item_station_name).onInitializeAccessibilityNodeInfo(node);
        assertEquals(name, node.getText().toString());
    }

    /**
     * The number of the stop is at the end of the second text, so nothing can be cut there
     */
    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 2f)
    public void largestFont_theNumberOfTheStopIsWhole() {
        Activity activity = TestSupport.createActivity();
        int[][] numbers = {
                {R.layout.activity_virtual_boards_list_item, R.id.vb_item_station_number},
                {R.layout.activity_public_transport_list_item, R.id.pt_item_station_number},
                {R.layout.activity_closest_stations_list_item, R.id.cs_list_item_station_distance},
                {R.layout.activity_history_list_item, R.id.history_item_search_type},
                {R.layout.activity_favourites_list_item, R.id.favourites_item_station_number}};
        for (int[] number : numbers) {
            View row = activity.getLayoutInflater().inflate(number[0], null);
            TextView view = row.findViewById(number[1]);
            view.setText("Метростанция номер: 3027");
            TestSupport.layoutRow(row);

            String id = activity.getResources().getResourceEntryName(number[1]);
            int lines = view.getLayout().getLineCount();
            assertEquals(id, "Метростанция номер: 3027", view.getText().toString());
            assertEquals(id, view.getText().length(), view.getLayout().getLineEnd(lines - 1));
            assertEquals(id, 0, view.getLayout().getEllipsisCount(lines - 1));
            assertTrue(id, lines <= view.getMaxLines());
            assertTrue(id, TestSupport.getBounds(row, number[1]).bottom <= row.getHeight());
        }
    }

    private static void assertNamesAreWhole() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        for (int[] row : ROWS) {
            View view = activity.getLayoutInflater().inflate(row[0], null);
            for (String name : getNames(activity)) {
                assertEquals(activity.getResources().getResourceEntryName(row[1]), name, getShownName(view, row[1], name));
            }
        }
    }

    /**
     * The longest names are enough, because the others need less space
     */
    private static List<String> getNames(Activity activity) {
        List<String> names = TestSupport.query(activity, "SELECT DISTINCT STAT_NAME "
                + "FROM SOF_STAT ORDER BY LENGTH(STAT_NAME) DESC LIMIT 40");
        assertTrue(names.get(0), names.get(0).length() > 45);
        return names;
    }

    private static String getShownName(View row, int viewId, String name) {
        TextView view = row.findViewById(viewId);
        view.setText(name);
        TestSupport.layoutRow(row);

        boolean isLargeFont = row.getResources().getConfiguration().fontScale >= 1.3f;
        assertTrue(name, view.getLineCount() <= 3 || isLargeFont);
        assertTrue(name, view.getHeight() >= view.getLayout().getHeight());
        assertTrue(name, TestSupport.getBounds(row, viewId).bottom <= row.getHeight());
        return view.getText().toString();
    }
}
