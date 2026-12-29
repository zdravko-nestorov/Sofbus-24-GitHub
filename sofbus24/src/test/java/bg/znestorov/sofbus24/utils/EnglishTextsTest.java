package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Html;
import android.text.Spanned;
import android.text.style.StyleSpan;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the English texts
 */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "en")
public class EnglishTextsTest {

    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    public void homeScreenChoice_hasOnlyLatinLetters() {
        String text = context.getString(R.string.home_screen_choice);

        assertTrue(text, text.matches("\\p{ASCII}+"));
    }

    @Test
    public void restartQuestion_theNameOfTheApplicationIsBold() {
        assertEquals(Arrays.asList("Sofbus 24"), getBoldTexts(context.getString(R.string.about_update_db_restart)));
    }

    @Test
    public void arrivalsErrors_theImportantWordsAreBold() {
        assertEquals(Arrays.asList("ORLOV MOST (1287)"),
                getBoldTexts(context.getString(R.string.app_info_error, "ORLOV MOST (1287)")));
        assertEquals(Arrays.asList("captcha code", "CGM"),
                getBoldTexts(context.getString(R.string.app_captcha_error)));
    }

    @Test
    public void locationTimeout_hasNoMistake() {
        String text = context.getString(R.string.app_location_timeout_map_error);

        assertTrue(text, text.contains("The map will show the centre of Sofia"));
    }

    private static List<String> getBoldTexts(String html) {
        Spanned text = Html.fromHtml(html);
        List<String> boldTexts = new ArrayList<>();
        for (StyleSpan span : text.getSpans(0, text.length(), StyleSpan.class)) {
            assertEquals(Typeface.BOLD, span.getStyle());
            boldTexts.add(text.subSequence(text.getSpanStart(span), text.getSpanEnd(span)).toString());
        }
        return boldTexts;
    }
}
