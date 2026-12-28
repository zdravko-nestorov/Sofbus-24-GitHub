package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.preference.PreferenceManager;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the screen "Information"
 */
@RunWith(RobolectricTestRunner.class)
public class AboutTest {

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

    private static TextView open(String language) {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        return Robolectric.buildActivity(About.class).setup().get().findViewById(R.id.about_information);
    }
}
