package bg.znestorov.sofbus24.entity;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The saved places of the tabs. The old versions had four tabs, and a file from a backup can have any numbers
 */
@RunWith(RobolectricTestRunner.class)
public class ConfigEntityTest {

    @Test
    public void goodPlaces_areNotChanged() {
        for (int[] places : new int[][]{{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}}) {
            assertPlaces(places, places);
        }
    }

    @Test
    public void placeOfTheRemovedMetroTab_isFilled() {
        assertPlaces(new int[]{3, 1, 2}, new int[]{0, 1, 2});
        assertPlaces(new int[]{0, 3, 1}, new int[]{0, 2, 1});
        assertPlaces(new int[]{2, 0, 3}, new int[]{2, 0, 1});
    }

    @Test
    public void wrongPlaces_eachTabHasItsOwn() {
        assertPlaces(new int[]{0, 0, 2}, new int[]{0, 1, 2});
        assertPlaces(new int[]{3, 3, 0}, new int[]{1, 2, 0});
        assertPlaces(new int[]{4, 1, 2}, new int[]{0, 1, 2});
        assertPlaces(new int[]{0, -1, 1}, new int[]{0, 2, 1});
        assertPlaces(new int[]{1, 1, 1}, new int[]{1, 0, 2});
    }

    private static void assertPlaces(int[] saved, int[] expected) {
        Activity activity = TestSupport.createActivity();
        activity.getSharedPreferences(Constants.CONFIGURATION_PREF_NAME, Context.MODE_PRIVATE).edit()
                .putInt(Constants.CONFIGURATION_PREF_FAVOURITES_POSITION_KEY, saved[0])
                .putInt(Constants.CONFIGURATION_PREF_SEARCH_POSITION_KEY, saved[1])
                .putInt(Constants.CONFIGURATION_PREF_SCHEDULE_POSITION_KEY, saved[2]).commit();

        ConfigEntity config = new ConfigEntity(activity);

        assertEquals(Arrays.toString(saved), Arrays.toString(expected), Arrays.toString(new int[]{
                config.getFavouritesPosition(), config.getSearchPosition(), config.getSchedulePosition()}));
    }
}
