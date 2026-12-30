package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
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
            R.layout.activity_virtual_boards_time, R.layout.activity_closest_stations_list, R.layout.activity_about};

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

    /**
     * The tabs that do not fit on the screen can be moved
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void innerTabs_noWordIsCut() {
        int[] tabs = {R.id.schedule_bus_tab, R.id.schedule_trolley_tab, R.id.schedule_tram_tab, R.id.schedule_metro_tab};
        for (String screen : new String[]{"bg-w360dp-h640dp-normal-port-xhdpi", "bg-w320dp-h568dp-normal-port-xhdpi",
                "en-w320dp-h568dp-normal-port-xhdpi", "bg-sw600dp-w600dp-h960dp-large-port-xhdpi"}) {
            for (float font : new float[]{1f, 1.3f, LARGEST_FONT}) {
                View root = createActivity(screen, font).getLayoutInflater().inflate(R.layout.activity_schedule_fragment, null);
                TestSupport.layoutRow(root);
                for (int tab : tabs) {
                    TextView view = root.findViewById(tab);
                    String text = screen + ", " + font + ", " + view.getText();
                    assertEquals(text, 1, view.getLineCount());
                    assertTrue(text, view.getLayout().getLineWidth(0)
                            <= view.getWidth() - view.getPaddingLeft() - view.getPaddingRight());
                }

                // With the normal font there is a place for all of them
                ViewGroup scroll = root.findViewById(R.id.schedule_layout);
                assertTrue(screen + ", " + font, scroll.getChildAt(0).getWidth() == scroll.getWidth() || font > 1f);
            }
        }
    }

    /**
     * With the largest font the button for the arrivals can have two lines
     */
    @Test
    public void vehicles_theButtonForTheArrivalsIsOnOneLine() {
        for (String screen : new String[]{"w320dp-h480dp-small-port-xhdpi", "w320dp-h568dp-normal-port-xhdpi",
                "w480dp-h320dp-small-land-xhdpi", "w568dp-h320dp-normal-land-xhdpi",
                "sw600dp-w600dp-h960dp-large-port-xhdpi", "sw600dp-w960dp-h600dp-large-land-xhdpi"}) {
            for (String language : new String[]{"bg-", "en-"}) {
                for (float font : new float[]{1f, 1.3f, LARGEST_FONT}) {
                    Activity activity = createActivity(language + screen, font);
                    View root = activity.getLayoutInflater().inflate(R.layout.activity_droidtrans, null);
                    root.measure(View.MeasureSpec.makeMeasureSpec(activity.getResources().getDisplayMetrics().widthPixels,
                            View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(
                            activity.getResources().getDisplayMetrics().heightPixels, View.MeasureSpec.EXACTLY));
                    root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());

                    TextView button = root.findViewById(R.id.droidtrans_schedule);
                    String text = language + screen + ", " + font + ", " + button.getText() + ", " + button.getLineCount();
                    assertTrue(text, button.getLineCount() <= (font < LARGEST_FONT ? 1 : 2));
                    assertTrue(text, button.getLayout().getHeight() <= button.getHeight()
                            - button.getPaddingTop() - button.getPaddingBottom());
                }
            }
        }
    }

    /**
     * The search field of the schedule has no place above the keyboard there. The second height is the one of
     * the same phone before Android 15, without the bars of the system
     */
    @Test
    public void smallPhoneWithTheLargestFont_theKeyboardMovesTheScreen() {
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN, getKeyboardMode("w360dp-h640dp-normal-port-xhdpi", LARGEST_FONT));
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN, getKeyboardMode("w360dp-h568dp-normal-port-xhdpi", LARGEST_FONT));
    }

    /**
     * The last rows of a list have to be seen above the keyboard, so all others keep the usual way
     */
    @Test
    public void allOthers_theKeyboardMakesTheScreenSmaller() {
        for (String screen : new String[]{"w360dp-h640dp-normal-port-xhdpi", "w640dp-h360dp-normal-land-xhdpi",
                "w411dp-h731dp-normal-port-420dpi", "w411dp-h659dp-normal-port-420dpi", "w411dp-h914dp-normal-port-420dpi", "w914dp-h411dp-normal-land-420dpi",
                "sw600dp-w600dp-h960dp-large-port-xhdpi", "sw800dp-w1280dp-h800dp-xlarge-land-xhdpi"}) {
            for (float font : new float[]{0.85f, 1f, 1.3f, 1.5f, LARGEST_FONT}) {
                if (!screen.startsWith("w360dp-h640dp") || font < LARGEST_FONT) {
                    assertEquals(screen + ", " + font, WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED, getKeyboardMode(screen, font));
                }
            }
        }
    }

    private static int getKeyboardMode(String screen, float fontScale) {
        createActivity(screen, fontScale);
        TestSupport.createActivityWithStationsDb();
        Activity activity = Robolectric.buildActivity(Sofbus24.class).setup().get();
        return activity.getWindow().getAttributes().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;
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
