package bg.znestorov.sofbus24.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Tests with the rows of the side menu
 */
@RunWith(RobolectricTestRunner.class)
public class NavDrawerArrayAdapterTest {

    // The nearby lines can't be a home screen on a tablet, so this row is empty there
    private static final int EMPTY_ROW = 3;

    /**
     * The list gives a row that is not on the screen any more for the next one
     */
    @Test
    @Config(qualifiers = "bg-sw600dp-w600dp-h960dp")
    public void tablet_noBlankRowAfterTheEmptyOne() {
        Activity activity = TestSupport.createActivity();
        ArrayList<String> items = Utils.initNavigationDrawerItems(activity);
        NavDrawerArrayAdapter adapter = new NavDrawerArrayAdapter(activity, items);
        assertNull(getText(adapter.getView(EMPTY_ROW, null, null)));

        for (int i = 0; i < items.size(); i++) {
            if (i != EMPTY_ROW) {
                TextView text = getText(adapter.getView(i, adapter.getView(EMPTY_ROW, null, null), null));
                assertNotNull("Blank row " + i, text);
                assertEquals(items.get(i), text.getText().toString());
            }
        }
    }

    /**
     * The chosen home screen is marked only with a picture, so TalkBack needs a word for it
     */
    @Test
    @Config(qualifiers = "bg-w360dp-h640dp")
    public void chosenHomeScreen_hasAWord() {
        Activity activity = TestSupport.createActivity();
        NavDrawerHomeScreenPreferences.setUserChoice(activity, 1);
        ArrayList<String> items = Utils.initNavigationDrawerItems(activity);
        NavDrawerArrayAdapter adapter = new NavDrawerArrayAdapter(activity, items);

        View row = null;
        for (int i = 0; i < items.size(); i++) {
            row = adapter.getView(i, row, null);
            CharSequence word = row.findViewById(R.id.navigation_drawer_list_home_img).getContentDescription();
            assertEquals("Row " + i, i == 2 ? "Избран" : null, word);
        }
    }

    private static TextView getText(View row) {
        return row.findViewById(R.id.navigation_drawer_list_text);
    }
}
