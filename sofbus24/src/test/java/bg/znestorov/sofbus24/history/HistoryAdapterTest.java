package bg.znestorov.sofbus24.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Collections;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the rows of the history
 */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "bg-w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HistoryAdapterTest {

    @Test
    @Config(fontScale = 2f)
    public void largestFont_theDateIsBelowTheText() {
        View row = createRow();

        Rect type = TestSupport.getBounds(row, R.id.history_item_search_type);
        Rect date = TestSupport.getBounds(row, R.id.history_item_search_date);
        assertTrue(type + " is above " + date, type.bottom <= date.top);
    }

    @Test
    public void normalFont_theDateIsRightBelowTheImage() {
        for (String density : TestSupport.DENSITIES) {
            RuntimeEnvironment.setQualifiers("+" + density);
            View row = createRow();

            View imageView = row.findViewById(R.id.history_item_image_layout);
            int margin = ((ViewGroup.MarginLayoutParams) imageView.getLayoutParams()).bottomMargin;
            Rect image = TestSupport.getBounds(row, R.id.history_item_image_layout);
            Rect date = TestSupport.getBounds(row, R.id.history_item_search_date);
            assertEquals(density, image.bottom + margin, date.top);
            assertEquals(density, image.left, date.left);
        }
    }

    private static View createRow() {
        Activity activity = TestSupport.createActivity();
        HistoryEntity search = new HistoryEntity("ПЛ. ОРЛОВ МОСТ (1287)", "28.12.2026, 12:00:00", VehicleTypeEnum.BTT);
        View row = new HistoryAdapter(activity, Collections.singletonList(search)).getView(0, null, null);
        TestSupport.layoutRow(row);
        return row;
    }
}
