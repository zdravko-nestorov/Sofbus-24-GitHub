package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Rect;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.Layout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;

import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the screen "Information"
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AboutTest {

    private static final String PORTRAIT = "w360dp-h640dp-port-xhdpi";
    private static final String LANDSCAPE = "w640dp-h360dp-land-xhdpi";

    @Test
    @Config(qualifiers = PORTRAIT)
    public void portrait_theWholeTextCanBeRead() {
        assertWholeTextCanBeRead();
    }

    @Test
    @Config(qualifiers = PORTRAIT, fontScale = 2f)
    public void portraitWithTheLargestFont_theWholeTextCanBeRead() {
        assertWholeTextCanBeRead();
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    public void landscape_theWholeTextCanBeRead() {
        assertWholeTextCanBeRead();
    }

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 2f)
    public void landscapeWithTheLargestFont_theWholeTextCanBeRead() {
        assertWholeTextCanBeRead();
    }

    @Test
    public void text_whatStaysOnThePhone() {
        String bulgarian = open("bg").getText().toString();
        assertFalse(bulgarian, bulgarian.contains("не събира"));
        assertTrue(bulgarian, bulgarian.contains("няма реклами"));
        assertTrue(bulgarian, bulgarian.contains("не е официално"));

        String english = open("en").getText().toString();
        assertFalse(english, english.contains("does not collect"));
        assertTrue(english, english.contains("no ads"));
        assertTrue(english, english.contains("not officially"));
    }

    private static void assertWholeTextCanBeRead() {
        for (String language : Arrays.asList("bg", "en")) {
            TextView text = open(language);
            Layout layout = text.getLayout();

            for (int line : new int[]{0, layout.getLineCount() - 1}) {
                Rect bounds = new Rect();
                text.getLineBounds(line, bounds);
                text.requestRectangleOnScreen(new Rect(bounds), true);
                shadowOf(Looper.getMainLooper()).idle();

                Rect visible = new Rect();
                assertTrue(text.getLocalVisibleRect(visible));
                assertTrue(language + ", line " + line + ": " + bounds + " is in " + visible, visible.contains(bounds));
            }
        }
    }

    private static TextView open(String language) {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        return Robolectric.buildActivity(About.class).setup().get().findViewById(R.id.about_information);
    }
}
