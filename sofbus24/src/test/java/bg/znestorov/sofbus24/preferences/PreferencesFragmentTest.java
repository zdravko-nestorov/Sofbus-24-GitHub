package bg.znestorov.sofbus24.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Looper;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceManager;
import android.text.format.DateFormat;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Date;

import java.util.Arrays;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.Preferences;
import bg.znestorov.sofbus24.main.PreferencesDialog;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;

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

    @Test
    public void theme_canBeTheSameAsThePhone() {
        ListPreference theme = (ListPreference) openSettings(Preferences.class)
                .findPreference(Constants.PREFERENCE_KEY_APP_THEME);

        assertEquals(Arrays.asList("Светла", "Тъмна (сива)", "AMOLED (черна)", "Според телефона"),
                Arrays.asList(theme.getEntries()));
        assertEquals(theme.getEntries().length, theme.getEntryValues().length);
        assertEquals("sofbusThemeLight", theme.getValue());
        theme.setValueIndex(3);
        assertEquals("sofbusThemePhone", saved.getString(Constants.PREFERENCE_KEY_APP_THEME, null));
    }

    /**
     * There is no dark mode there. The value can come from a backup, and it means the light theme
     */
    @Test
    @Config(sdk = 28)
    public void themeOnAPhoneWithoutADarkMode_hasNoSuchChoice() {
        saved.edit().putString(Constants.PREFERENCE_KEY_APP_THEME, "sofbusThemePhone").commit();
        PreferencesFragment settings = openSettings(Preferences.class);
        ListPreference theme = (ListPreference) settings.findPreference(Constants.PREFERENCE_KEY_APP_THEME);
        shadowOf(Looper.getMainLooper()).idle();

        // The opening of the settings alone asks for no restart
        assertFalse(ActivityUtils.getGlobalContext(settings.getActivity()).isHasToRestart());
        assertEquals(Arrays.asList("Светла", "Тъмна (сива)", "AMOLED (черна)"), Arrays.asList(theme.getEntries()));
        assertEquals(3, theme.getEntryValues().length);
        assertEquals("Светла", theme.getEntry());
    }

    @Test
    public void blindView_givesTheOldChoicesBack() {
        saved.edit().putString(Constants.PREFERENCE_KEY_TABS_TYPE, "tabsTypeIconTitle")
                .putBoolean(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED, true)
                .putBoolean(Constants.PREFERENCE_KEY_VEHICLE_EXTRAS, true).commit();
        PreferencesFragment settings = openSettings(Preferences.class);
        CheckBoxPreference blindView = (CheckBoxPreference)
                settings.findPreference(Constants.PREFERENCE_KEY_BLIND_VIEW);
        CheckBoxPreference extras = (CheckBoxPreference)
                settings.findPreference(Constants.PREFERENCE_KEY_VEHICLE_EXTRAS);
        Preference tabsType = settings.findPreference(Constants.PREFERENCE_KEY_TABS_TYPE);
        CheckBoxPreference expanded = (CheckBoxPreference)
                settings.findPreference(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED);

        blindView.setChecked(true);
        assertFalse(extras.isChecked());
        assertFalse(extras.isEnabled());
        assertFalse(tabsType.isEnabled());
        assertFalse(expanded.isEnabled());
        assertTrue(ActivityUtils.getGlobalContext(settings.getActivity()).isFavouritesChanged());
        assertFalse(Utils.areAdditionalExtrasAvailable(settings.getActivity()));

        blindView.setChecked(false);
        assertTrue(extras.isChecked());
        assertTrue(extras.isEnabled());
        assertTrue(tabsType.isEnabled());
        assertTrue(Utils.areAdditionalExtrasAvailable(settings.getActivity()));
        assertTrue(expanded.isEnabled());
        assertTrue(expanded.isChecked());
        assertTrue(saved.getBoolean(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED, false));
        assertEquals("tabsTypeIconTitle", saved.getString(Constants.PREFERENCE_KEY_TABS_TYPE, null));
    }

    /**
     * 4.4.2 saved the tabs with titles itself when the blind view was switched on
     */
    @Test
    public void blindViewOfThePreviousVersion_theTabsHaveIconsAfterIt() {
        saved.edit().putBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW, true)
                .putString(Constants.PREFERENCE_KEY_TABS_TYPE, "tabsTypeTitle").commit();

        switchBlindView(false);
        assertEquals("tabsTypeIcon", saved.getString(Constants.PREFERENCE_KEY_TABS_TYPE, "tabsTypeIcon"));

        // The next choice is one of the user
        saved.edit().putString(Constants.PREFERENCE_KEY_TABS_TYPE, "tabsTypeTitle").commit();
        switchBlindView(true);
        switchBlindView(false);
        assertEquals("tabsTypeTitle", saved.getString(Constants.PREFERENCE_KEY_TABS_TYPE, null));
    }

    @Test
    public void tabsWithTitles_stayWithoutTheBlindView() {
        saved.edit().putString(Constants.PREFERENCE_KEY_TABS_TYPE, "tabsTypeTitle").commit();

        switchBlindView(true);
        switchBlindView(false);

        assertEquals("tabsTypeTitle", saved.getString(Constants.PREFERENCE_KEY_TABS_TYPE, null));
    }

    /**
     * After "Reset" and "No" for the restart the screen stays open, and the next choices are new ones
     */
    @Test
    public void tabsWithTitlesAfterAReset_stayWithoutTheBlindView() {
        PreferencesFragment settings = openSettings(Preferences.class);
        AlertDialog reset = ResetSettingsDialog.resetPreferences(settings.getActivity(),
                (ResetSettingsDialog.OnResetSettingsListener) () -> {
                });
        reset.show();
        reset.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        ((ListPreference) settings.findPreference(Constants.PREFERENCE_KEY_TABS_TYPE)).setValue("tabsTypeTitle");
        ((CheckBoxPreference) settings.findPreference(Constants.PREFERENCE_KEY_BLIND_VIEW)).setChecked(true);
        // Later the settings are opened again
        switchBlindView(false);
        assertEquals("tabsTypeTitle", saved.getString(Constants.PREFERENCE_KEY_TABS_TYPE, null));
    }

    @Test
    public void blindView_doesNotSwitchTheExtrasOn() {
        saved.edit().putBoolean(Constants.PREFERENCE_KEY_VEHICLE_EXTRAS, false)
                .putBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW, true).commit();
        PreferencesFragment settings = openSettings(Preferences.class);

        ((CheckBoxPreference) settings.findPreference(Constants.PREFERENCE_KEY_BLIND_VIEW)).setChecked(false);

        assertFalse(((CheckBoxPreference)
                settings.findPreference(Constants.PREFERENCE_KEY_VEHICLE_EXTRAS)).isChecked());
    }

    @Test
    public void oldChoiceOfTheTimeSource_isIgnored() {
        saved.edit().putString("timeSource", "timeSystem").commit();
        Date systemTime = new Date(0);
        Date siteTime = new Date(1000000000000L);
        VirtualBoardsStationEntity station = new VirtualBoardsStationEntity(new StationEntity(),
                systemTime, siteTime, new ArrayList<>());

        PreferencesFragment settings = openSettings(Preferences.class);

        assertNull(settings.findPreference("timeSource"));
        assertEquals(DateFormat.format("dd.MM.yyy, kk:mm", siteTime).toString(),
                station.getTime(settings.getActivity()));
    }

    private static void switchBlindView(boolean isOn) {
        ((CheckBoxPreference) openSettings(Preferences.class)
                .findPreference(Constants.PREFERENCE_KEY_BLIND_VIEW)).setChecked(isOn);
    }

    private static PreferencesFragment openSettings(Class<? extends Preferences> screen) {
        return (PreferencesFragment) Robolectric.buildActivity(screen).setup().get()
                .getFragmentManager().findFragmentById(android.R.id.content);
    }
}
