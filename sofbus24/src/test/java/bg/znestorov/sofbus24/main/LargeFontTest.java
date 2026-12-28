package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.TreeMap;

import bg.znestorov.sofbus24.TestSupport;

/**
 * Tests with the largest font: only the texts grow, the spaces and the pictures keep their size
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LargeFontTest {

    private static final float LARGEST_FONT = 2f;

    private static final String[] SCREENS = {
            "w320dp-h480dp-small-port-xhdpi", "w360dp-h640dp-normal-port-xhdpi", "w640dp-h360dp-normal-land-xhdpi",
            "sw600dp-w600dp-h960dp-large-port-xhdpi", "sw600dp-w960dp-h600dp-large-land-xhdpi",
            "sw800dp-w800dp-h1280dp-xlarge-port-xhdpi", "sw800dp-w1280dp-h800dp-xlarge-land-xhdpi"};

    private static final int[] LAYOUTS = {
            R.layout.activity_home_screen_select, R.layout.activity_schedule_fragment,
            R.layout.activity_metro_fragment, R.layout.activity_virtual_boards_time,
            R.layout.activity_closest_stations_list, R.layout.activity_about};

    @Test
    public void largestFont_theDimensionsKeepTheirSize() throws Exception {
        for (String screen : SCREENS) {
            Map<String, Float> normal = getDimensions(createActivity(screen, 1f).getResources());
            Map<String, Float> large = getDimensions(createActivity(screen, LARGEST_FONT).getResources());
            assertEquals(screen, normal, large);
        }
    }

    @Test
    public void largestFont_theSpacesKeepTheirSize() {
        for (String screen : SCREENS) {
            for (int layout : LAYOUTS) {
                View normal = createActivity(screen, 1f).getLayoutInflater().inflate(layout, null);
                View large = createActivity(screen, LARGEST_FONT).getLayoutInflater().inflate(layout, null);
                assertSameSpaces(screen, normal, large);
            }
        }
    }

    @Test
    public void largestFont_theTabsUseTheWidthOfThePhone() {
        Activity activity = createActivity("w360dp-h640dp-normal-port-xhdpi", LARGEST_FONT);
        int width = activity.getResources().getDisplayMetrics().widthPixels;
        View root = activity.getLayoutInflater().inflate(R.layout.activity_schedule_fragment, null);
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());

        // 15dp on the left and on the right
        Rect bounds = TestSupport.getBounds(root, R.id.schedule_layout);
        assertEquals(30, bounds.left);
        assertEquals(width - 30, bounds.right);
    }

    private static Activity createActivity(String screen, float fontScale) {
        RuntimeEnvironment.setQualifiers(screen);
        RuntimeEnvironment.setFontScale(fontScale);
        return TestSupport.createActivity();
    }

    /**
     * Get all dimensions (also these of the libraries) without the sizes of texts
     */
    private static Map<String, Float> getDimensions(Resources resources) throws Exception {
        Map<String, Float> dimensions = new TreeMap<>();
        for (Field field : R.dimen.class.getFields()) {
            TypedValue value = new TypedValue();
            resources.getValue(field.getInt(null), value, true);
            if (value.type == TypedValue.TYPE_DIMENSION && !isTextSize(field.getName())) {
                dimensions.put(field.getName(), resources.getDimension(field.getInt(null)));
            }
        }
        return dimensions;
    }

    private static boolean isTextSize(String name) {
        return name.contains("text_size") || name.contains("txt_size") || name.contains("legend_size");
    }

    private static void assertSameSpaces(String path, View normal, View large) {
        path += "/" + normal.getClass().getSimpleName();
        if (normal.getId() != View.NO_ID) {
            path += " " + normal.getResources().getResourceEntryName(normal.getId());
        }

        assertEquals(path, getSpaces(normal), getSpaces(large));
        if (normal instanceof ViewGroup) {
            ViewGroup normalGroup = (ViewGroup) normal;
            ViewGroup largeGroup = (ViewGroup) large;
            assertEquals(path, normalGroup.getChildCount(), largeGroup.getChildCount());
            for (int i = 0; i < normalGroup.getChildCount(); i++) {
                assertSameSpaces(path, normalGroup.getChildAt(i), largeGroup.getChildAt(i));
            }
        }
    }

    private static String getSpaces(View view) {
        String spaces = "padding " + view.getPaddingLeft() + "," + view.getPaddingTop() + ","
                + view.getPaddingRight() + "," + view.getPaddingBottom()
                + " min " + view.getMinimumWidth() + "x" + view.getMinimumHeight();
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params != null) {
            spaces += " size " + params.width + "x" + params.height;
        }
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            spaces += " margin " + margins.leftMargin + "," + margins.topMargin + ","
                    + margins.rightMargin + "," + margins.bottomMargin;
        }
        return spaces;
    }
}
