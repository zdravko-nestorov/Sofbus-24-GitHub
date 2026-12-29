package bg.znestorov.sofbus24.home.screen;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.ActionBar;
import android.app.Activity;
import android.location.LocationManager;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.about.Configuration;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.Sofbus24;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the tabs of the home screen
 */
@RunWith(RobolectricTestRunner.class)
public class Sofbus24FragmentTest {

    // The background tasks wait here and are not run
    private final List<Runnable> tasks = new ArrayList<>();

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();

        // No location, so nothing waits for it
        LocationManager locationManager = RuntimeEnvironment.getApplication().getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    @Test
    public void tabsWithIcons_haveNames() {
        assertEquals(Arrays.asList("Любими", "Търсене", "Разписание"), getTabNames(openHomeScreen().get()));
    }

    @Test
    public void tabsWithIcons_haveEnglishNames() {
        savePreference(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en");

        assertEquals(Arrays.asList("Favourites", "Search", "Schedule"), getTabNames(openHomeScreen().get()));
    }

    @Test
    @Config(qualifiers = "bg-land")
    public void tabsWithIconsInTheActionBar_haveNames() {
        ActionBar actionBar = openHomeScreen().get().getActionBar();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < actionBar.getTabCount(); i++) {
            names.add(String.valueOf(actionBar.getTabAt(i).getContentDescription()));
        }

        assertEquals(Arrays.asList("Любими", "Търсене", "Разписание"), names);
    }

    @Test
    public void changedTabs_theTitleIsForTheShownTab() {
        ActivityController<Sofbus24> controller = openHomeScreen();
        Sofbus24 activity = controller.get();
        assertEquals(activity.getString(R.string.edit_tabs_favourites), activity.getActionBar().getSubtitle().toString());

        ConfigEntity config = new ConfigEntity(activity);
        config.setFavouritesPosition(2);
        config.setSchedulePosition(0);
        Configuration.editTabConfigurationFields(activity, config);
        controller.pause();
        ((GlobalEntity) activity.getApplication()).setHomeScreenChanged(true);
        controller.resume();

        assertEquals(activity.getString(R.string.edit_tabs_schedule), activity.getActionBar().getSubtitle().toString());
        assertEquals(Arrays.asList("Разписание", "Търсене", "Любими"), getTabNames(activity));
    }

    @Test
    public void blindView_theTabsHaveTitles() {
        savePreference(Constants.PREFERENCE_KEY_TABS_TYPE, "tabsTypeIcon");
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication())
                .edit().putBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW, true).commit();

        ViewGroup tabs = (ViewGroup) ((ViewGroup) openHomeScreen().get().findViewById(R.id.sofbus24_tabs)).getChildAt(0);

        assertEquals("Любими", ((TextView) tabs.getChildAt(0)).getText().toString());
    }

    private static void savePreference(String key, String value) {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication())
                .edit().putString(key, value).commit();
    }

    private static ActivityController<Sofbus24> openHomeScreen() {
        return Robolectric.buildActivity(Sofbus24.class).setup();
    }

    private static List<String> getTabNames(Activity activity) {
        ViewGroup tabs = (ViewGroup) ((ViewGroup) activity.findViewById(R.id.sofbus24_tabs)).getChildAt(0);
        List<String> names = new ArrayList<>();
        for (int i = 0; i < tabs.getChildCount(); i++) {
            View tab = tabs.getChildAt(i);
            names.add(String.valueOf(tab.getContentDescription()));
        }
        return names;
    }
}
