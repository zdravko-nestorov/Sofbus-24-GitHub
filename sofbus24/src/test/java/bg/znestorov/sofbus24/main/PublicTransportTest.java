package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.ActionBar;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.viewpager.widget.ViewPager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the tabs of a line
 */
@RunWith(RobolectricTestRunner.class)
public class PublicTransportTest {

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
    }

    @Test
    public void tabs_oneForEachRoute() {
        assertTabs(0, Arrays.asList("⮕ B"), "A - B");
        assertTabs(1, Arrays.asList("⮕ B", "⮕ A"), "A - B", "B - A");
        assertTabs(3, Arrays.asList("⮕ B", "B ⮕ A", "⮕ C", "C ⮕ A"), "A - B", "B - A", "A - C", "C - A");
    }

    /**
     * The heights of the action bar and of its tabs are fixed
     */
    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void largestFont_theTopOfTheScreenIsWhole() {
        String direction = "МЕТРОСТАНЦИЯ БИЗНЕС ПАРК (4) (В) - МЕТРОСТАНЦИЯ БИЗНЕС ПАРК";
        PublicTransport activity = open(0, direction, "ХИЖА АЛЕКО - ЗООПАРКА");
        View window = activity.getWindow().getDecorView();
        window.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, 720, 1280);

        for (String id : new String[]{"action_bar_title", "action_bar_subtitle"}) {
            assertIsWhole(window.findViewById(activity.getResources().getIdentifier(id, "id", "android")));
        }

        TextView longTab = (TextView) activity.getActionBar().getTabAt(0).getCustomView();
        TextView shortTab = (TextView) activity.getActionBar().getTabAt(1).getCustomView();
        assertIsWhole(longTab);
        assertIsWhole(shortTab);
        assertTrue(longTab.getText().toString(), longTab.getText().toString().startsWith("⮕ МЕТРОСТАНЦИЯ БИЗ")
                && longTab.getText().toString().endsWith("БИЗНЕС ПАРК"));
        assertEquals("⮕ ЗООПАРКА", shortTab.getText().toString());

        // They are as large as there is a place for the longest one
        assertEquals(longTab.getTextSize(), shortTab.getTextSize(), 0);
        assertTrue("" + shortTab.getTextSize(), shortTab.getTextSize() >= 24 && shortTab.getTextSize() < 26 * 1.3f);
        TextView onlyShort = (TextView) open(0, "ХИЖА АЛЕКО - ЗООПАРКА", "ЗООПАРКА - ХИЖА АЛЕКО")
                .getActionBar().getTabAt(0).getCustomView();
        assertEquals(26 * 1.3f, onlyShort.getTextSize(), 0.5f);

        // A short name is in the middle of its tab
        int below = ((View) shortTab.getParent()).getHeight() - shortTab.getBottom();
        assertTrue(shortTab.getTop() + " and " + below, Math.abs(shortTab.getTop() - below) <= 1);
    }

    private static void assertIsWhole(TextView view) {
        assertTrue(view.getText() + " is visible", view.getHeight() > 0 && view.getLineCount() > 0);
        int top = 0;
        for (View child = view; child.getParent() instanceof View; child = (View) child.getParent()) {
            top += child.getTop();
            View parent = (View) child.getParent();
            assertTrue(view.getText() + " is higher than its place: " + top + " + " + view.getHeight() + " > " + parent.getHeight(),
                    top >= 0 && top + view.getLayout().getHeight() <= parent.getHeight());
        }
    }

    private static void assertTabs(int chosen, List<String> shown, String... names) {
        ActionBar actionBar = open(chosen, names).getActionBar();
        List<String> tabs = new ArrayList<>();
        for (int i = 0; i < actionBar.getTabCount(); i++) {
            tabs.add(((TextView) actionBar.getTabAt(i).getCustomView()).getText().toString());
        }
        assertEquals(shown, tabs);
        assertEquals(chosen, actionBar.getSelectedNavigationIndex());
    }

    private static PublicTransport open(int chosen, String... names) {
        ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
        for (String ignored : names) {
            stations.add(new ArrayList<>());
        }
        DirectionsEntity directions = new DirectionsEntity(new VehicleEntity("22", VehicleTypeEnum.TRAM, ""), chosen,
                new ArrayList<>(Arrays.asList(names)), stations);

        PublicTransport activity = Robolectric.buildActivity(PublicTransport.class,
                new Intent().putExtra(Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE, directions)).setup().get();
        assertEquals(chosen, ((ViewPager) activity.findViewById(R.id.pt_pager)).getCurrentItem());
        return activity;
    }
}
