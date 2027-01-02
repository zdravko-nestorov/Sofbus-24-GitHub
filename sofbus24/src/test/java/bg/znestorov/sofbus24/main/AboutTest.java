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
import android.view.View;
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
        String bulgarian = read(open("bg"));
        assertFalse(bulgarian, bulgarian.contains("не събира"));
        assertTrue(bulgarian, bulgarian.contains("няма реклами и регистрация"));
        assertTrue(bulgarian, bulgarian.contains("се пазят на телефона ви"));
        assertTrue(bulgarian, bulgarian.contains("не е официално свързано"));

        String english = read(open("en"));
        assertFalse(english, english.contains("does not collect"));
        assertTrue(english, english.contains("no ads and no registration"));
        assertTrue(english, english.contains("are kept on your phone"));
        assertTrue(english, english.contains("not officially affiliated"));
    }

    /**
     * The licence of the open data wants the name of the source and a link to the licence
     */
    @Test
    public void text_whereTheRouteChangesAreFrom() {
        String bulgarian = read(open("bg"));
        assertTrue(bulgarian, bulgarian.contains("Данните са от ЦГМ и Столична община: https://www.sofiatraffic.bg. "
                + "Маршрутните промени са с лиценз CC BY 4.0."));

        String english = read(open("en"));
        assertTrue(english, english.contains("The data is from CGM and Sofia Municipality: https://www.sofiatraffic.bg. "
                + "The route changes are licensed under CC BY 4.0."));
    }

    /**
     * Under the name and the version there are only these two paragraphs and two lines with links. The name of the
     * application stays on one line
     */
    @Test
    public void text_isShort() throws Exception {
        String version = RuntimeEnvironment.getApplication().getPackageManager()
                .getPackageInfo(RuntimeEnvironment.getApplication().getPackageName(), 0).versionName;
        String copyright = "\n© 2012 by Zdravko Nestorov. All rights reserved\n\n";

        assertEquals("Софбус 24 версия " + version + copyright
                + "Приложението показва след колко минути идва вашият транспорт в София: автобусите, трамваите и "
                + "тролеите на живо, а метрото по разписание. Има още маршрута на всяка линия, най-близките спирки, "
                + "любими спирки, маршрутните промени и уиджет за началния екран.\n\n"
                + "Важно: Софбус 24 няма реклами и регистрация. Любимите спирки и историята се пазят на телефона ви и, "
                + "ако е включен, в архива на вашия Google профил. Авторът не ги получава. Приложението не е официално "
                + "свързано с ЦГМ, Столична община или друга държавна институция. Данните са от ЦГМ и Столична община: "
                + "https://www.sofiatraffic.bg. Маршрутните промени са с лиценз CC BY 4.0.\n\n"
                + "Условия на Google Maps\nПоверителност: Google · Софбус 24", read(open("bg")));
        assertTrue(open("bg").getText().toString().contains("Google · Софбус\u00a024"));

        assertEquals("Sofbus 24 version " + version + copyright
                + "The application shows how many minutes are left until your transport in Sofia arrives: buses, trams "
                + "and trolleybuses live, and the metro by its timetable. It also has the route of every line, the "
                + "closest stops, favourite stops, route changes and a home screen widget.\n\n"
                + "Important: Sofbus 24 has no ads and no registration. Your favourite stops and history are kept on your "
                + "phone and, if it is turned on, in the backup of your Google account. The author does not receive them. "
                + "The application is not officially affiliated with the Sofia Urban Mobility Centre (CGM), Sofia "
                + "Municipality or any other government institution. The data is from CGM and Sofia Municipality: "
                + "https://www.sofiatraffic.bg. The route changes are licensed under CC BY 4.0.\n\n"
                + "Google Maps terms\nPrivacy: Google · Sofbus 24", read(open("en")));
        assertTrue(open("en").getText().toString().contains("Google · Sofbus\u00a024"));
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
                assertCanBeSeen(language + ", line " + line, text, bounds);
            }
        }
    }

    private static void assertCanBeSeen(String what, View view, Rect bounds) {
        view.requestRectangleOnScreen(new Rect(bounds), true);
        shadowOf(Looper.getMainLooper()).idle();

        Rect visible = new Rect();
        assertTrue(what, view.getLocalVisibleRect(visible));
        assertTrue(what + ": " + bounds + " is in " + visible, visible.contains(bounds));
    }

    private static String read(TextView text) {
        return text.getText().toString().replace('\u00a0', ' ').trim();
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

            addresses.add(getOpenedAddress(text, link.getURL()));
        }
        return addresses;
    }

    private static String getOpenedAddress(TextView text, String link) {
        Intent intent = shadowOf((Activity) text.getContext()).getNextStartedActivity();
        assertNotNull(link, intent);
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        return intent.getDataString();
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
