package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.AppThemeEnum;
import bg.znestorov.sofbus24.main.About;
import bg.znestorov.sofbus24.main.R;

/**
 * The theme of the application, also when it is the same as the one of the phone
 */
@RunWith(RobolectricTestRunner.class)
public class ThemeChangeTest {

    private static final String PHONE = "sofbusThemePhone";

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivity();
    }

    @Test
    @Config(qualifiers = "bg-notnight")
    public void lightPhone_theThemeIsLight() {
        assertEquals(AppThemeEnum.LIGHT, getTheme(PHONE));
    }

    @Test
    @Config(qualifiers = "bg-night")
    public void darkPhone_theThemeIsTheGreyOne() {
        assertEquals(AppThemeEnum.DARK, getTheme(PHONE));
    }

    /**
     * Android 7 to 9 have no switch for the dark mode, but the choice can come from a backup
     */
    @Test
    @Config(qualifiers = "bg-night", sdk = {24, 28})
    public void phoneWithoutADarkMode_theThemeIsLight() {
        assertEquals(AppThemeEnum.LIGHT, getTheme(PHONE));
    }

    /**
     * Nobody's theme changes by itself
     */
    @Test
    @Config(qualifiers = "bg-night")
    public void darkPhone_theOtherChoicesAreTheSame() {
        assertEquals(AppThemeEnum.LIGHT, ThemeChange.getAppTheme(activity));
        assertEquals(AppThemeEnum.LIGHT, getTheme("sofbusThemeLight"));
        assertEquals(AppThemeEnum.DARK, getTheme("sofbusThemeDark"));
        assertEquals(AppThemeEnum.AMOLED, getTheme("sofbusThemeAmoled"));
    }

    @Test
    @Config(qualifiers = "bg-notnight")
    public void modeOfThePhoneIsChanged_theOpenScreenGetsTheNewTheme() {
        getTheme(PHONE);
        ActivityController<About> controller = Robolectric.buildActivity(About.class).setup();
        int light = getBackground(controller.get());

        // Very fast there and back, and once more
        for (String mode : new String[]{"+night", "+notnight", "+night"}) {
            RuntimeEnvironment.setQualifiers(mode);
            controller.configurationChange();
            assertEquals(mode, "+notnight".equals(mode), light == getBackground(controller.get()));
        }
    }

    private AppThemeEnum getTheme(String value) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_THEME, value).commit();
        return ThemeChange.getAppTheme(activity);
    }

    private static int getBackground(Activity screen) {
        return ThemeChange.getColor(screen, android.R.attr.textColorPrimary) + 31
                * ThemeChange.getResourceId(screen, android.R.attr.windowBackground);
    }
}
