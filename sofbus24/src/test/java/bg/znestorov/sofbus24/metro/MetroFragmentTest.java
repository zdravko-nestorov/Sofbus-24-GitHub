package bg.znestorov.sofbus24.metro;

import static org.junit.Assert.assertEquals;

import android.view.View;

import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the inner tabs of the subway
 */
@RunWith(RobolectricTestRunner.class)
public class MetroFragmentTest {

    private static final int[] TABS = {
            R.id.metro_direction1_tab, R.id.metro_direction2_tab};

    private FragmentActivity activity;

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });

        activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, new MetroFragment()).commitNow();
    }

    /**
     * TalkBack can't read the colour of the chosen tab, it reads this state
     */
    @Test
    public void tabs_onlyTheChosenOneIsSelected() {
        assertSelected(TABS[0]);

        for (int tab : TABS) {
            activity.findViewById(tab).performClick();
            assertSelected(tab);
        }
    }

    private void assertSelected(int chosenTab) {
        for (int tab : TABS) {
            View view = activity.findViewById(tab);
            assertEquals(view.getResources().getResourceEntryName(tab), tab == chosenTab, view.isSelected());
        }
    }
}
