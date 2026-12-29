package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.ViewGroup;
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

    // The rows with the name of a stop or a direction. A name of a stop is on one line in the first five
    private static final int[][] ROWS = {
            {R.layout.activity_virtual_boards_list_item, R.id.vb_item_station_name},
            {R.layout.activity_public_transport_list_item, R.id.pt_item_station_name},
            {R.layout.activity_closest_stations_list_item, R.id.cs_list_item_station_caption},
            {R.layout.activity_history_list_item, R.id.history_item_search_text},
            {R.layout.activity_favourites_list_item, R.id.favourites_item_station_name},
            {R.layout.activity_schedule_vehicle_list_item, R.id.schedule_item_vehicle_direction},
            {R.layout.activity_favourites_info_list_item, R.id.favourites_info_item_name},
            {R.layout.activity_virtual_boards_time_list_item, R.id.vb_time_item_vehicle_direction}};

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void normalFont_allNamesAreWholeOrCutInTheMiddle() {
        assertNamesAreWhole();
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 1.15f)
    public void largerFont_allNamesAreWholeOrCutInTheMiddle() {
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
        String name = TOO_LONG_NAME + " " + TOO_LONG_NAME;
        for (int[] row : ROWS) {
            View view = activity.getLayoutInflater().inflate(row[0], null);
            String shown = getShownName(view, row[1], name);
            TextView text = view.findViewById(row[1]);

            assertTrue(shown, shown.startsWith("РАЗКЛОНА") && shown.endsWith(" - КРАЙ"));
            assertEquals(shown, text.getMaxLines(), text.getLineCount());

            // The row is used again for a short name and for a long one
            assertEquals("А - Б", getShownName(view, row[1], "А - Б"));
            assertEquals(shown, getShownName(view, row[1], name));
        }
    }

    /**
     * The height of the row stays the same, so all rows of a list are equal
     */
    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void longNameOfAStop_getsSmallerLettersBeforeItIsCut() {
        Activity activity = TestSupport.createActivity();
        float smallest = 13 * activity.getResources().getDisplayMetrics().scaledDensity;
        for (int i = 0; i < 5; i++) {
            View row = activity.getLayoutInflater().inflate(ROWS[i][0], null);
            assertEquals("А - Б", getShownName(row, ROWS[i][1], "А - Б"));
            TextView view = row.findViewById(ROWS[i][1]);
            int height = view.getHeight();
            int rowHeight = row.getHeight();
            int baseline = view.getBaseline();
            float space = ((View) view.getParent()).getWidth() - ((View) view.getParent()).getPaddingRight()
                    - view.getLeft() - ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).rightMargin
                    - view.getCompoundPaddingLeft() - view.getCompoundPaddingRight();

            // Longer than its line, but not with the smallest letters
            StringBuilder name = new StringBuilder("А");
            while (view.getPaint().measureText(name.toString()) <= space) {
                name.append("Б");
            }
            String id = activity.getResources().getResourceEntryName(ROWS[i][1]);
            assertEquals(id, name.toString(), getShownName(row, ROWS[i][1], name.toString()));

            Spanned shown = (Spanned) view.getText();
            float size = view.getTextSize()
                    * shown.getSpans(0, shown.length(), RelativeSizeSpan.class)[0].getSizeChange();
            assertTrue(id + " " + size, size >= smallest - 0.01f && size < view.getTextSize());
            assertTrue(id, view.getLayout().getLineWidth(0) <= space);
            assertEquals(id, height, view.getHeight());
            assertEquals(id, rowHeight, row.getHeight());
            assertEquals(id, baseline, view.getBaseline());

            // The next name of the reused row has the normal letters
            assertEquals("А - Б", getShownName(row, ROWS[i][1], "А - Б"));
            assertFalse(id, view.getText() instanceof Spanned
                    && ((Spanned) view.getText()).getSpans(0, view.length(), RelativeSizeSpan.class).length > 0);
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
            assertTrue(id, view.getHeight() >= view.getLayout().getHeight());
            assertTrue(id, TestSupport.getBounds(row, number[1]).bottom <= row.getHeight());
        }
    }

    private static void assertNamesAreWhole() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        boolean isLargeFont = activity.getResources().getConfiguration().fontScale >= 1.3f;
        for (int i = 0; i < ROWS.length; i++) {
            View view = activity.getLayoutInflater().inflate(ROWS[i][0], null);
            String id = activity.getResources().getResourceEntryName(ROWS[i][1]);
            for (String name : getNames(activity)) {
                String shown = getShownName(view, ROWS[i][1], name);
                if (i >= 5 || isLargeFont) {
                    assertEquals(id, name, shown);
                } else if (!shown.equals(name)) {
                    int dots = shown.indexOf('\u2026');
                    assertTrue(id + " " + shown, name.startsWith(shown.substring(0, dots))
                            && name.endsWith(shown.substring(dots + 1)));
                }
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
        assertTrue(name, view.getLineCount() <= view.getMaxLines());
        assertTrue(name, view.getMaxLines() <= 3 || isLargeFont);
        assertTrue(name, view.getHeight() >= view.getLayout().getHeight());
        assertTrue(name, TestSupport.getBounds(row, viewId).bottom <= row.getHeight());
        return view.getText().toString();
    }
}
