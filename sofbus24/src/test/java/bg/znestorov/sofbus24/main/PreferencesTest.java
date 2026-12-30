package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Looper;
import android.preference.ListPreference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;

/**
 * Tests with the question for a restart after a change of the language
 */
@RunWith(RobolectricTestRunner.class)
public class PreferencesTest {

    private GlobalEntity application;
    private ActivityController<Preferences> controller;

    @Before
    public void setUp() {
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
        NavDrawerHomeScreenPreferences.setUserChoice(TestSupport.createActivity(), 0);
        controller = Robolectric.buildActivity(Preferences.class).setup();
    }

    @Test
    public void noRestart_theOldLanguageIsBack() {
        changeLanguage("en");

        answer(DialogInterface.BUTTON_NEGATIVE);

        assertOldLanguage();
    }

    @Test
    public void noRestartAfterARotation_theOldLanguageIsBack() {
        changeLanguage("en");
        controller.recreate();

        answer(DialogInterface.BUTTON_NEGATIVE);

        assertOldLanguage();
    }

    @Test
    public void noRestart_theOldThemeIsBack() {
        change(Constants.PREFERENCE_KEY_APP_THEME, "sofbusThemeDark");
        assertFalse(ThemeChange.isLightTheme(controller.get()));
        controller.recreate();

        answer(DialogInterface.BUTTON_NEGATIVE);

        assertTrue(ThemeChange.isLightTheme(controller.get()));
        assertFalse(application.isHasToRestart());
    }

    @Test
    public void restart_theNewLanguageIsKept() {
        changeLanguage("en");

        answer(DialogInterface.BUTTON_POSITIVE);

        assertEquals("en", LanguageChange.getUserLocale(controller.get()));
        assertTrue(application.isHasToRestart());
    }

    private void changeLanguage(String language) {
        change(Constants.PREFERENCE_KEY_APP_LANGUAGE, language);
    }

    private void change(String key, String value) {
        PreferenceFragment settings = (PreferenceFragment)
                controller.get().getFragmentManager().findFragmentById(android.R.id.content);
        ((ListPreference) settings.findPreference(key)).setValue(value);
        assertTrue(application.isHasToRestart());
    }

    private void answer(int button) {
        controller.get().getOnBackPressedDispatcher().onBackPressed();
        shadowOf(Looper.getMainLooper()).idle();
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(button).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(controller.get().isFinishing());
    }

    private void assertOldLanguage() {
        assertEquals("bg", LanguageChange.getUserLocale(controller.get()));
        assertEquals("bg", controller.get().getResources().getConfiguration().locale.getLanguage());
        assertFalse(application.isHasToRestart());
    }

    /**
     * The user stays on the screen after a reset, so it must show the first values
     */
    @Test
    public void resetWithoutARestart_theFirstValuesAreShown() {
        change(Constants.PREFERENCE_KEY_APP_THEME, "sofbusThemeDark");
        change(Constants.PREFERENCE_KEY_TIME_TYPE, "timeBoth");

        PreferenceManager.getDefaultSharedPreferences(controller.get()).edit().clear().commit();
        controller.get().onResetSettingsClicked();
        shadowOf(Looper.getMainLooper()).idle();
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertFalse(controller.get().isFinishing());
        assertEquals(Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME, getShownValue(Constants.PREFERENCE_KEY_APP_THEME));
        assertEquals("timeRemaining", getShownValue(Constants.PREFERENCE_KEY_TIME_TYPE));

        // The new settings also tell the application about a change
        application.setHasToRestart(false);
        change(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en");
    }

    private String getShownValue(String key) {
        return ((ListPreference) ((PreferenceFragment) controller.get().getFragmentManager()
                .findFragmentById(android.R.id.content)).findPreference(key)).getValue();
    }
}
