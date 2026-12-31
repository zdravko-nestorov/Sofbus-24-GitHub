package bg.znestorov.sofbus24.route.changes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Rect;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;
import java.util.Collections;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the rows of the route changes
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RouteChangesAdapterTest {

    private static final String[] SIZES = {"w320dp-h480dp", "w360dp-h640dp", "sw600dp-w600dp-h960dp",
            "sw800dp-w800dp-h1280dp"};
    private static final String LONG_TITLE = "Автобус 78, 85, 305, 413; Трамвай 3, 4, 12, 27";
    private static final String DATE = "29.12.2026";

    @Test
    public void icon_isTheOneOfTheLines() {
        assertIcon(R.drawable.ic_history_bus, VehicleTypeEnum.BUS);
        assertIcon(R.drawable.ic_history_trolley, VehicleTypeEnum.TROLLEY);
        assertIcon(R.drawable.ic_history_tram, VehicleTypeEnum.TRAM);
        assertIcon(R.drawable.ic_history_metro, VehicleTypeEnum.METRO);
        assertIcon(R.drawable.ic_history_station, VehicleTypeEnum.BTT);
    }

    /**
     * A row is used again for another notice when the list moves
     */
    @Test
    public void usedRow_showsTheNewNotice() {
        RouteChangesAdapter adapter = new RouteChangesAdapter(TestSupport.createActivity(), Arrays.asList(
                notice("Автобус 9", "", VehicleTypeEnum.BUS), notice("Трамвай 5", DATE, VehicleTypeEnum.TRAM)));

        View row = adapter.getView(0, null, null);
        assertEquals(View.GONE, getText(row, R.id.route_changes_item_valid_from_date).getVisibility());
        row = adapter.getView(1, row, null);
        assertEquals(View.VISIBLE, getText(row, R.id.route_changes_item_valid_from_date).getVisibility());
        assertEquals("Валидна от: " + DATE, getText(row, R.id.route_changes_item_valid_from_date).getText().toString());
        assertEquals(R.drawable.ic_history_tram, getIcon(row));
        row = adapter.getView(0, row, null);
        assertEquals(View.GONE, getText(row, R.id.route_changes_item_valid_from_date).getVisibility());
        assertEquals(R.drawable.ic_history_bus, getIcon(row));
    }

    /**
     * On phones and tablets, with the usual and with a large font, nothing is cut and nothing covers the icon
     */
    @Test
    public void row_showsEverything() {
        for (String size : SIZES) {
            for (float fontScale : new float[]{1, 1.3f, 2}) {
                RuntimeEnvironment.setQualifiers("bg-" + size + "-port-xhdpi");
                RuntimeEnvironment.setFontScale(fontScale);
                for (String title : new String[]{"Градски транспорт", "Автобус 72, 75, 213", LONG_TITLE}) {
                    for (String date : new String[]{DATE, ""}) {
                        checkRow(createRow(title, date), size + " " + fontScale + " " + title + " " + date);
                    }
                }
            }
        }
    }

    /**
     * A very long title ends with three dots. The whole one is on the page of the notice.
     */
    @Test
    public void veryLongTitle_isFourLines() {
        RuntimeEnvironment.setQualifiers("bg-w320dp-h480dp-port-xhdpi");
        TextView title = getText(createRow(String.join("; ", Collections.nCopies(6, LONG_TITLE)), DATE),
                R.id.route_changes_item_title);

        assertEquals(4, title.getLineCount());
        assertTrue(title.getLayout().getEllipsisCount(3) > 0);
    }

    private static void checkRow(View row, String place) {
        Rect icon = TestSupport.getBounds(row, R.id.route_changes_item_image_layout);
        Rect title = TestSupport.getBounds(row, R.id.route_changes_item_title);
        Rect date = TestSupport.getBounds(row, R.id.route_changes_item_valid_from_date);
        TextView dateView = getText(row, R.id.route_changes_item_valid_from_date);
        float density = row.getResources().getDisplayMetrics().density;

        assertTrue(place + " " + icon, icon.width() >= 40 * density && icon.height() >= 40 * density);
        assertTrue(place + " " + icon + " " + title, title.left >= icon.right && title.right <= row.getWidth());
        assertWhole(place, getText(row, R.id.route_changes_item_title));
        int bottom = title.bottom;
        if (dateView.getVisibility() == View.VISIBLE) {
            assertTrue(place + " " + title + " " + date, date.top >= title.bottom && date.left == title.left);
            assertWhole(place, dateView);
            bottom = date.bottom;
        }
        assertTrue(place + " " + title + " " + bottom, title.top >= 0 && bottom <= row.getHeight());

        // The icon and the texts are in the middle of the row, the texts are 1sp up
        double middle = row.getHeight() / 2.0;
        assertEquals(place, middle, icon.exactCenterY(), density);
        assertEquals(place, middle, (title.top + bottom) / 2.0, 2 * density * RuntimeEnvironment.getFontScale());
    }

    private static void assertWhole(String place, TextView text) {
        int last = text.getLineCount() - 1;
        assertEquals(place + " is cut", 0, text.getLayout().getEllipsisCount(last));
        assertEquals(place + " is cut", text.length(), text.getLayout().getLineEnd(last));
        for (int i = 0; i <= last; i++) {
            assertTrue(place + " is too wide", text.getLayout().getLineMax(i) <= text.getWidth());
        }
        assertTrue(place + " is too high", text.getLayout().getHeight() <= text.getHeight());
    }

    private static void assertIcon(int expected, VehicleTypeEnum type) {
        View row = new RouteChangesAdapter(TestSupport.createActivity(),
                Collections.singletonList(notice("Линия", DATE, type))).getView(0, null, null);
        assertEquals(type.toString(), expected, getIcon(row));
    }

    private static int getIcon(View row) {
        return shadowOf(((ImageView) row.findViewById(R.id.route_changes_item_image)).getDrawable())
                .getCreatedFromResId();
    }

    private static View createRow(String title, String date) {
        View row = new RouteChangesAdapter(TestSupport.createActivity(),
                Collections.singletonList(notice(title, date, VehicleTypeEnum.BTT))).getView(0, null, null);
        TestSupport.layoutRow(row);
        return row;
    }

    private static RouteChangesEntity notice(String title, String date, VehicleTypeEnum type) {
        return new RouteChangesEntity(title, date, "<p>text</p>", type);
    }

    private static TextView getText(View row, int id) {
        return row.findViewById(id);
    }
}
