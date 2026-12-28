package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;

import android.app.ActionBar;
import android.content.Intent;

import androidx.viewpager.widget.ViewPager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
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
        assertTabs(0, "A - B");
        assertTabs(1, "A - B", "B - A");
        assertTabs(3, "A - B", "B - A", "A - C", "C - A");
    }

    private static void assertTabs(int chosen, String... names) {
        ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
        for (String ignored : names) {
            stations.add(new ArrayList<>());
        }
        DirectionsEntity directions = new DirectionsEntity(new VehicleEntity("22", VehicleTypeEnum.TRAM, ""), chosen,
                new ArrayList<>(Arrays.asList(names)), stations);

        PublicTransport activity = Robolectric.buildActivity(PublicTransport.class,
                new Intent().putExtra(Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE, directions)).setup().get();

        ActionBar actionBar = activity.getActionBar();
        List<String> tabs = new ArrayList<>();
        for (int i = 0; i < actionBar.getTabCount(); i++) {
            tabs.add(actionBar.getTabAt(i).getText().toString());
        }
        assertEquals(Arrays.asList(names), tabs);
        assertEquals(chosen, ((ViewPager) activity.findViewById(R.id.pt_pager)).getCurrentItem());
    }
}
