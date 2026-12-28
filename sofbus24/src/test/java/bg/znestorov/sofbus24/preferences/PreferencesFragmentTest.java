package bg.znestorov.sofbus24.preferences;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import android.preference.CheckBoxPreference;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.Preferences;
import bg.znestorov.sofbus24.main.PreferencesDialog;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the settings
 */
@RunWith(RobolectricTestRunner.class)
public class PreferencesFragmentTest {

    private SharedPreferences saved;

    @Before
    public void setUp() {
        saved = PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication());
        NavDrawerHomeScreenPreferences.setUserChoice(TestSupport.createActivity(), 0);
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w600dp-h960dp")
    public void smallTablet_blindViewIsSwitchedOnAndOff() {
        CheckBoxPreference blindView = (CheckBoxPreference) openSettings(PreferencesDialog.class)
                .findPreference(Constants.PREFERENCE_KEY_BLIND_VIEW);

        blindView.setChecked(true);
        assertTrue(saved.getBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW, false));

        blindView.setChecked(false);
        assertFalse(saved.getBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW, true));
    }

    private static PreferencesFragment openSettings(Class<? extends Preferences> screen) {
        return (PreferencesFragment) Robolectric.buildActivity(screen).setup().get()
                .getFragmentManager().findFragmentById(android.R.id.content);
    }
}
