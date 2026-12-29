package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.res.Resources;
import android.os.Looper;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.About;
import bg.znestorov.sofbus24.main.History;
import bg.znestorov.sofbus24.main.Preferences;
import bg.znestorov.sofbus24.main.Sofbus24;

/**
 * Tests with the title of the screens and a large font
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ActionBarTitleTest {

    private static final String PHONE = "bg-w360dp-h640dp-port-xhdpi";

    @Test
    public void normalFont_theUsualSize() {
        for (float font : new float[]{0.85f, 1f}) {
            Activity activity = open(Sofbus24.class, PHONE, font);
            assertEquals(1, getScale(activity, "action_bar_title", 16), 0);
            assertEquals(1, getScale(activity, "action_bar_subtitle", 14), 0);
        }
    }

    @Test
    public void largeFont_theTitleIsLargerAndWhole() {
        for (float font : new float[]{1.3f, 2f}) {
            for (Class<? extends Activity> screen : Arrays.asList(Sofbus24.class, About.class,
                    History.class, Preferences.class)) {
                Activity activity = open(screen, PHONE, font);
                assertEquals(screen.getSimpleName(), 1.3f, getScale(activity, "action_bar_title", 16), 0.06f);
                assertWhole(activity);
            }
        }
    }

    @Test
    public void largeFontInLandscape_theTitleIsWhole() {
        for (Class<? extends Activity> screen : Arrays.asList(Sofbus24.class, About.class)) {
            Activity activity = open(screen, "bg-w640dp-h360dp-land-xhdpi", 2f);
            assertTrue(screen.getSimpleName() + " " + getScale(activity, "action_bar_title", 16), getScale(activity, "action_bar_title", 16) >= 1.15f);
            assertWhole(activity);
        }
    }

    /**
     * There is no place for larger letters, and then there is for the next title
     */
    @Test
    public void longTitle_isAsLargeAsPossible() {
        Activity activity = open(History.class, PHONE, 2f);
        List<Float> scales = new ArrayList<>();
        String title = "Най-близки спирки до теб";
        for (int length = 10; length <= title.length(); length += 2) {
            activity.getActionBar().setTitle(title.substring(0, length));
            draw(activity);
            scales.add(getScale(activity, "action_bar_title", 16));
            if (scales.get(scales.size() - 1) > 1) {
                assertWhole(activity);
            }
        }
        List<Float> sorted = new ArrayList<>(scales);
        Collections.sort(sorted, Collections.reverseOrder());
        assertEquals(sorted, scales);
        assertTrue(scales.toString(), scales.get(0) > 1.29f && new HashSet<>(scales).size() > 3);

        activity.getActionBar().setTitle("История");
        draw(activity);
        assertEquals(1.3f, getScale(activity, "action_bar_title", 16), 0.01f);
        assertWhole(activity);
    }

    private static Activity open(Class<? extends Activity> screen, String qualifiers, float fontScale) {
        RuntimeEnvironment.setQualifiers(qualifiers);
        RuntimeEnvironment.setFontScale(fontScale);
        TestSupport.createActivityWithStationsDb();
        Activity activity = Robolectric.buildActivity(screen).setup().get();
        draw(activity);
        return activity;
    }

    /**
     * The size is found with some drawings one after another
     */
    private static void draw(Activity activity) {
        for (int i = 0; i < 10; i++) {
            activity.getWindow().getDecorView().invalidate();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
        }
    }

    private static TextView find(Activity activity, String id) {
        return activity.getWindow().getDecorView().findViewById(
                Resources.getSystem().getIdentifier(id, "id", "android"));
    }

    private static float getScale(Activity activity, String id, int normalSize) {
        return find(activity, id).getTextSize() / 2 / normalSize;
    }

    private static void assertWhole(Activity activity) {
        for (String id : new String[]{"action_bar_title", "action_bar_subtitle"}) {
            TextView view = find(activity, id);
            if (view.getVisibility() == TextView.VISIBLE) {
                String text = activity.getClass().getSimpleName() + ", " + view.getText();
                assertEquals(text, 0, view.getLayout().getEllipsisCount(0));
                assertTrue(text, view.getHeight() >= view.getLayout().getHeight());
            }
        }
    }
}
