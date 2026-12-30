package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.URLSpan;
import android.view.MotionEvent;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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

    /**
     * The language of the phone can be another one
     */
    @Test
    public void title_isInTheLanguageOfTheApplication() {
        RuntimeEnvironment.setQualifiers("en");
        assertEquals("Софбус 24", ((Activity) open("bg").getContext()).getActionBar().getTitle());
        RuntimeEnvironment.setQualifiers("bg");
        assertEquals("Sofbus 24", ((Activity) open("en").getContext()).getActionBar().getTitle());
    }

    @Test
    public void text_whatStaysOnThePhone() {
        String bulgarian = open("bg").getText().toString();
        assertFalse(bulgarian, bulgarian.contains("не събира"));
        assertTrue(bulgarian, bulgarian.contains("няма реклами"));
        assertTrue(bulgarian, bulgarian.contains("се пазят на телефона ви"));
        assertTrue(bulgarian, bulgarian.contains("не е официално"));

        String english = open("en").getText().toString();
        assertFalse(english, english.contains("does not collect"));
        assertTrue(english, english.contains("no ads"));
        assertTrue(english, english.contains("are kept on your phone"));
        assertTrue(english, english.contains("not officially"));
    }

    /**
     * The licence of the open data wants the name of the source and a link to the licence
     */
    @Test
    public void text_whereTheRouteChangesAreFrom() {
        String bulgarian = open("bg").getText().toString().replace('\u00a0', ' ');
        assertTrue(bulgarian, bulgarian.contains("Маршрутни промени: Отворени данни на "
                + "Център за градска мобилност и Столична община, CC BY 4.0"));

        String english = open("en").getText().toString().replace('\u00a0', ' ');
        assertTrue(english, english.contains("Route changes: Open data of "
                + "the Sofia Urban Mobility Centre and Sofia Municipality, CC BY 4.0"));
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    public void links_openTheRightAddress() {
        List<String> addresses = Arrays.asList(
                "https://www.sofiatraffic.bg",
                "https://creativecommons.org/licenses/by/4.0/",
                "https://maps.google.com/help/terms_maps/",
                "https://policies.google.com/privacy",
                "https://zdravko-nestorov.github.io/Sofbus-24/privacy/");

        assertEquals(addresses, touchAllLinks(open("bg")));
        assertEquals(addresses, touchAllLinks(open("en")));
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

    private static List<String> touchAllLinks(TextView text) {
        Spanned content = (Spanned) text.getText();
        List<String> addresses = new ArrayList<>();
        for (URLSpan link : content.getSpans(0, content.length(), URLSpan.class)) {
            Layout layout = text.getLayout();
            int start = content.getSpanStart(link);
            int line = layout.getLineForOffset(start);
            touch(text, layout.getPrimaryHorizontal(start) + 5 + text.getTotalPaddingLeft(),
                    (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f + text.getTotalPaddingTop());

            Intent intent = shadowOf((Activity) text.getContext()).getNextStartedActivity();
            assertNotNull(link.getURL(), intent);
            assertEquals(Intent.ACTION_VIEW, intent.getAction());
            addresses.add(intent.getDataString());
        }
        return addresses;
    }

    private static void touch(TextView text, float x, float y) {
        long now = SystemClock.uptimeMillis();
        text.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        text.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_UP, x, y, 0));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static TextView open(String language) {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        return Robolectric.buildActivity(About.class).setup().get().findViewById(R.id.about_information);
    }
}
