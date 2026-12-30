package bg.znestorov.sofbus24.preferences;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;

import java.util.Arrays;

import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.widget.ArrivalsWidget;

/**
 * Preferences fragment - containing the user settings
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressLint({"NewApi", "VisibleForTests"})
public class PreferencesFragment extends PreferenceFragment implements
        OnSharedPreferenceChangeListener {

    private Activity context;
    private GlobalEntity globalContext;

    private PreferenceScreen preferencesScreen;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LanguageChange.selectLocale(getActivity());
        removeTabsTypeOfOldBlindView();

        // Load the preferences from an XML resource
        addPreferencesFromResource(R.xml.preferences);

        // Get the application and current activity context
        context = getActivity();
        globalContext = ActivityUtils.getGlobalContext(context);
        preferencesScreen = getPreferenceScreen();

        removeThemeOfThePhone();
        initTabletVersionPreferences();
        actionsOnBlindViewPreferences(true);

        // Registers a callback to be invoked when a change happens to a
        // preference
        preferencesScreen.getSharedPreferences()
                .registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        preferencesScreen.getSharedPreferences()
                .registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onStop() {
        super.onStop();
        preferencesScreen.getSharedPreferences()
                .unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
                                          String key) {
        if (key == null) {
            return;
        }

        if (key.equals(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED)) {
            globalContext.setFavouritesChanged(true);
        }

        if (key.equals(Constants.PREFERENCE_KEY_TABS_TYPE)) {
            globalContext.setHomeScreenChanged(true);
        }

        if (key.equals(Constants.PREFERENCE_KEY_BLIND_VIEW)) {
            actionsOnBlindViewPreferences(false);
        }

        if (key.equals(Constants.PREFERENCE_KEY_APP_THEME)) {
            globalContext.setHasToRestart(true);
        }

        if (key.equals(Constants.PREFERENCE_KEY_APP_LANGUAGE)) {
            globalContext.setHasToRestart(true);
        }

        ArrivalsWidget.onSettingChanged(context, key);

        if (NavDrawerHomeScreenPreferences.getUserHomeScreenChoice(context) == 1
                && (key.equals(Constants.PREFERENCE_KEY_MARKER_TYPE)
                || key.equals(Constants.PREFERENCE_KEY_MARKER_OPTIONS)
                || key.equals(Constants.PREFERENCE_KEY_STATIONS_RADIUS) || key
                .equals(Constants.PREFERENCE_KEY_POSITION_FOCUS))) {
            globalContext.setHasToRestart(true);
        }
    }

    /**
     * The versions up to 4.4.2 saved the tabs with titles themselves when the blind view was switched
     * on, and the ones with icons when it was switched off. So this value is not a choice of the user.
     * It is removed only once, because now the choice is not changed by the blind view.
     */
    private void removeTabsTypeOfOldBlindView() {
        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(getActivity());
        if (settings.contains(Constants.PREFERENCE_KEY_BLIND_VIEW_KEEPS_TABS)) {
            return;
        }

        SharedPreferences.Editor editor = settings.edit()
                .putBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW_KEEPS_TABS, true);
        if (Utils.isBlindMode(getActivity()) && Constants.PREFERENCE_DEFAULT_VALUE_TABS_TYPE_TITLE.equals(
                settings.getString(Constants.PREFERENCE_KEY_TABS_TYPE, null))) {
            editor.remove(Constants.PREFERENCE_KEY_TABS_TYPE);
        }
        editor.commit();
    }

    /**
     * Remove the choice "same as the phone" where the phone has no dark mode. When it comes from a backup,
     * the theme is the light one
     */
    private void removeThemeOfThePhone() {
        if (ThemeChange.hasPhoneDarkMode()) {
            return;
        }

        ListPreference themePreference = (ListPreference) findPreference(Constants.PREFERENCE_KEY_APP_THEME);
        int last = themePreference.findIndexOfValue(Constants.PREFERENCE_PHONE_VALUE_APP_THEME);
        if (Constants.PREFERENCE_PHONE_VALUE_APP_THEME.equals(themePreference.getValue())) {
            themePreference.setValue(Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME);
        }
        themePreference.setEntries(Arrays.copyOf(themePreference.getEntries(), last));
        themePreference.setEntryValues(Arrays.copyOf(themePreference.getEntryValues(), last));
    }

    /**
     * Remove some of the preferences category in case of tablets
     */
    private void initTabletVersionPreferences() {

        PreferenceCategory preferencesCategory = (PreferenceCategory) findPreference(Constants.PREFERENCE_KEY_APP_VISUAL_CATEGORY);

        // If the HomeScreen is not standard, do not show this option
        if (NavDrawerHomeScreenPreferences.getUserHomeScreenChoice(context) != 0) {
            switch (globalContext.getDeviceType()) {
                case PHONE:
                    ListPreference listPreference = (ListPreference) findPreference(Constants.PREFERENCE_KEY_TABS_TYPE);
                    preferencesCategory.removePreference(listPreference);
                    break;
                case SMALL_TABLET:
                case LARGE_TABLET:
                    preferencesScreen.removePreference(preferencesCategory);
                    break;
            }
        } else {
            switch (globalContext.getDeviceType()) {
                case PHONE:
                    // Do nothing
                    break;
                case SMALL_TABLET:
                    CheckBoxPreference checkBoxPreference = (CheckBoxPreference) findPreference(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED);
                    preferencesCategory.removePreference(checkBoxPreference);
                    break;
                case LARGE_TABLET:
                    preferencesScreen.removePreference(preferencesCategory);
                    break;
            }
        }
    }

    /**
     * Blind view shared preferences.
     *
     * @param init if the init is called
     */
    private void actionsOnBlindViewPreferences(boolean init) {
        // Check vehicles blind mode and extras eligibility
        boolean isBlindModeActive = Utils.isBlindMode(context);
        boolean areVehicleExtrasEligible = Utils.areVehicleExtrasEligible(context);

        // Reformat vehicle extras preferences, based on the blind view preference choice. The saved
        // choice of the user is not changed, so it is back when the blind view is switched off
        CheckBoxPreference vehicleExtrasPreference = (CheckBoxPreference) preferencesScreen
                .findPreference(Constants.PREFERENCE_KEY_VEHICLE_EXTRAS);
        vehicleExtrasPreference.setEnabled(areVehicleExtrasEligible);
        vehicleExtrasPreference.setSelectable(areVehicleExtrasEligible);
        vehicleExtrasPreference.setPersistent(false);
        vehicleExtrasPreference.setChecked(Utils.areAdditionalExtrasAvailable(context));
        vehicleExtrasPreference.setPersistent(true);

        // The tabs have only titles in the blind view (the saved choice is not changed). This
        // preference is not always shown
        Preference tabsTypePreference = findPreference(Constants.PREFERENCE_KEY_TABS_TYPE);
        if (tabsTypePreference != null) {
            tabsTypePreference.setEnabled(!isBlindModeActive);
        }

        // The favourites have no images in the blind view (the saved choice is not changed). This
        // preference is not shown on the small tablets
        Preference favouritesExpandedPreference = findPreference(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED);
        if (favouritesExpandedPreference != null) {
            favouritesExpandedPreference.setEnabled(!isBlindModeActive);
        }

        // In case of init don't execute the next actions
        if (init) {
            return;
        }

        // The type of the tabs and the images of the favourites are different in the blind view
        globalContext.setHomeScreenChanged(true);
        globalContext.setFavouritesChanged(true);
    }
}
