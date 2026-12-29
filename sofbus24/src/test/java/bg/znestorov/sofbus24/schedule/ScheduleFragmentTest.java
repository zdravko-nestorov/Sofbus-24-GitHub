package bg.znestorov.sofbus24.schedule;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.time.Duration;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the inner tabs of the schedule
 */
@RunWith(RobolectricTestRunner.class)
public class ScheduleFragmentTest {

    private static final int[] TABS = {
            R.id.schedule_bus_tab, R.id.schedule_trolley_tab, R.id.schedule_tram_tab, R.id.schedule_metro_tab};

    private FragmentActivity activity;

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });

        activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, new ScheduleFragment()).commitNow();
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

    /**
     * With the largest font not all tabs fit on the screen
     */
    @Test
    @Config(qualifiers = "bg-w320dp-h568dp-port-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void largestFont_theChosenTabIsOnTheScreen() {
        View scroll = activity.findViewById(R.id.schedule_layout);
        for (int tab : new int[]{TABS[3], TABS[0], TABS[2]}) {
            View view = activity.findViewById(tab);
            view.performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));

            Rect visible = new Rect();
            assertTrue(view.getLocalVisibleRect(visible));
            assertEquals(view.getResources().getResourceEntryName(tab), view.getWidth(), visible.width());
        }
        assertTrue(((ViewGroup) scroll).getChildAt(0).getWidth() > scroll.getWidth());
    }

    private void assertSelected(int chosenTab) {
        for (int tab : TABS) {
            View view = activity.findViewById(tab);
            assertEquals(view.getResources().getResourceEntryName(tab), tab == chosenTab, view.isSelected());
        }
    }
}
