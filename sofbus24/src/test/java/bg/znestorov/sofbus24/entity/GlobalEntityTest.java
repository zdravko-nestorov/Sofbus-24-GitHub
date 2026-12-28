package bg.znestorov.sofbus24.entity;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.content.res.Configuration;
import android.content.res.Resources;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.util.Locale;

import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the class of the application
 */
@RunWith(RobolectricTestRunner.class)
public class GlobalEntityTest {

    /**
     * Android gives the language of the system to the screens that are open, when the phone is
     * turned on the web page over them
     */
    @Test
    public void backToAScreen_itIsInTheLanguageOfTheApp() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = controller.get();
        controller.pause().stop();

        Resources resources = activity.getBaseContext().getResources();
        Configuration english = new Configuration(resources.getConfiguration());
        english.setLocale(Locale.ENGLISH);
        resources.updateConfiguration(english, resources.getDisplayMetrics());
        assertEquals("Search", activity.getString(R.string.edit_tabs_search));

        controller.restart().resume();

        assertEquals("Търсене", activity.getString(R.string.edit_tabs_search));
    }
}
