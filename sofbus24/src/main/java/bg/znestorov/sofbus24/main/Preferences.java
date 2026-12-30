package bg.znestorov.sofbus24.main;

import android.app.ActionBar;
import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.Menu;
import android.view.MenuItem;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.RequiresApi;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.preferences.PreferencesFragment;
import bg.znestorov.sofbus24.preferences.ResetSettingsDialog;
import bg.znestorov.sofbus24.preferences.ResetSettingsDialog.OnResetSettingsListener;
import bg.znestorov.sofbus24.preferences.RestartApplicationDialog;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

public class Preferences extends FragmentActivity implements
        OnResetSettingsListener {

    private static final String BUNDLE_OPENED_LANGUAGE = "OPENED LANGUAGE";
    private static final String BUNDLE_OPENED_THEME = "OPENED THEME";

    private final PreferencesFragment preferencesFragment = new PreferencesFragment();
    private Activity context;
    private GlobalEntity globalContext;
    // The language and the theme of the screens that are already open
    private String openedLanguage;
    private String openedTheme;

    @Override
    @SuppressWarnings("deprecation")
    @RequiresApi(Build.VERSION_CODES.HONEYCOMB)
    protected void onCreate(Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        LanguageChange.selectLocale(this);

        // Get the application and current activity context
        context = Preferences.this;
        globalContext = ActivityUtils.getGlobalContext(this);
        openedLanguage = savedInstanceState == null
                ? LanguageChange.getUserLocale(context)
                : savedInstanceState.getString(BUNDLE_OPENED_LANGUAGE);
        openedTheme = savedInstanceState == null
                ? PreferenceManager.getDefaultSharedPreferences(context).getString(
                Constants.PREFERENCE_KEY_APP_THEME, Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME)
                : savedInstanceState.getString(BUNDLE_OPENED_THEME);

        // Set up the action bar
        ActionBar actionBar = getActionBar();
        actionBar.setNavigationMode(ActionBar.NAVIGATION_MODE_STANDARD);
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setTitle(getString(R.string.pref_title));

        if (savedInstanceState == null) {
            getFragmentManager().beginTransaction()
                    .replace(android.R.id.content, preferencesFragment)
                    .commit();
        }

        // Resolve the issue of the action bar overlapping on Android 16+
        EdgeToEdgeUtils.fixActionBar(context);

        // Note that you shouldn't override the onBackPressed() as that will make the
        // "onBackPressedDispatcher" callback not to fire
        // https://stackoverflow.com/a/72634975/7794942
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (globalContext.isHasToRestart()) {
                    restartApplication(false);
                } else {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(BUNDLE_OPENED_LANGUAGE, openedLanguage);
        outState.putString(BUNDLE_OPENED_THEME, openedTheme);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present
        getMenuInflater().inflate(R.menu.activity_preferences_actions, menu);

        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                if (globalContext.isHasToRestart()) {
                    restartApplication(false);
                } else {
                    finish();
                }

                return true;
            case R.id.action_pref_reset:
                resetPreferences();
                return true;
            case R.id.action_pref_info_details:
                Intent aboutIntent;
                if (globalContext.isPhoneDevice()) {
                    aboutIntent = new Intent(context, About.class);
                } else {
                    aboutIntent = new Intent(context, AboutDialog.class);
                }
                startActivity(aboutIntent);
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    /**
     * Restart the application after showing an AlertDialog
     *
     * @param isResetted indicates if the method is invoked in case of settings reset.
     *                   If so, and no restart is wanted at this point, leave at the
     *                   current screen and keep the information about application
     *                   restart
     */
    private void restartApplication(boolean isResetted) {
        DialogFragment dialogFragment = RestartApplicationDialog
                .newInstance(isResetted);
        dialogFragment.show(getSupportFragmentManager(), "dialog");
    }

    /**
     * Put back the language and the theme of the open screens. Used when the
     * user does not want to restart the application
     */
    public void restoreLanguageAndTheme() {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, openedLanguage)
                .putString(Constants.PREFERENCE_KEY_APP_THEME, openedTheme)
                .apply();
        LanguageChange.selectLocale(context);
    }

    /**
     * Reset the preferences to default
     */
    private void resetPreferences() {
        DialogFragment dialogFragment = ResetSettingsDialog.newInstance();
        dialogFragment.show(getSupportFragmentManager(), "dialog");
    }

    @Override
    public void onResetSettingsClicked() {
        // Show the first values, because the user can stay here
        getFragmentManager().beginTransaction()
                .replace(android.R.id.content, new PreferencesFragment())
                .commit();
        restartApplication(true);
    }
}
