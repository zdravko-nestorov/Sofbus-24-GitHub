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
        Spanned text = Html.fromHtml(context.getString(R.string.about_update_db_restart));
        StyleSpan[] spans = text.getSpans(0, text.length(), StyleSpan.class);

        assertEquals(1, spans.length);
        assertEquals(Typeface.BOLD, spans[0].getStyle());
        assertEquals("Sofbus 24", text.subSequence(text.getSpanStart(spans[0]), text.getSpanEnd(spans[0])).toString());
    }
}
