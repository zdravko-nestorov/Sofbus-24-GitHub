package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import bg.znestorov.sofbus24.TestSupport;

/**
 * Tests with the names that the typed text finds
 */
@RunWith(RobolectricTestRunner.class)
public class NameSearchTest {

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
    }

    @Test
    public void bothSpellingsFindTheName() {
        setLanguage("en");

        assertFinds("Slaveykov", "ПЛ. СЛАВЕЙКОВ");
        assertFinds("slavejkov", "ПЛ. СЛАВЕЙКОВ");
        assertFinds("Gotse Delchev", "БУЛ. ГОЦЕ ДЕЛЧЕВ");
        assertFinds("goce delchev", "БУЛ. ГОЦЕ ДЕЛЧЕВ");
        assertFinds("iliyantsi", "КВ. ИЛИЯНЦИ");
        assertFinds("iliyanci", "КВ. ИЛИЯНЦИ");
        assertFinds("sofia", "ЦЕНТРАЛНА ГАРА СОФИЯ");
        assertFinds("sofiya", "ЦЕНТРАЛНА ГАРА СОФИЯ");
        assertFinds("Bulgaria", "БУЛ. БЪЛГАРИЯ");
        assertFinds("bylgariya", "БУЛ. БЪЛГАРИЯ");
        assertFinds("balgarska", "БЪЛГАРСКА АРМИЯ");
        assertFinds("СЛАВЕЙ", "ПЛ. СЛАВЕЙКОВ");
    }

    /**
     * The English application turned also the Cyrillic text into Latin letters
     */
    @Test
    public void cyrillicText_findsTheSameAsBefore() {
        setLanguage("en");
        assertFinds("щ", "МАШТАБ");

        setLanguage("bg");
        assertEquals(false, new NameSearch(activity, "щ").finds("МАШТАБ"));
    }

    @Test
    public void otherName_isNotFound() {
        setLanguage("en");

        assertEquals(false, new NameSearch(activity, "slaveikov").finds("ПЛ. СЛАВЕЙКОВ"));
        assertEquals(false, new NameSearch(activity, "balgaria").finds("БУЛ. БЪЛГАРИЯ"));
        assertEquals(false, new NameSearch(activity, "bulgarska").finds("БЪЛГАРСКА АРМИЯ"));
    }

    private void assertFinds(String text, String name) {
        assertTrue(text + " - " + name, new NameSearch(activity, text).finds(name));
    }

    private void setLanguage(String language) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
    }
}
