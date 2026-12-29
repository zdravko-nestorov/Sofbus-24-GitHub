package bg.znestorov.sofbus24.publictransport;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.ProgressDialog;

import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayList;
import java.util.Collections;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;

/**
 * Tests with the stops of a line
 */
@RunWith(RobolectricTestRunner.class)
public class PublicTransportFragmentTest {

    @Test
    public void percentInTheName() {
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
        StationEntity station = new StationEntity("2220", "2696", "100% ПАРК", "42.62", "23.297",
                VehicleTypeEnum.BUS, "");
        ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
        stations.add(new ArrayList<>(Collections.singletonList(station)));
        PublicTransportFragment fragment = PublicTransportFragment.newInstance(new DirectionsEntity(
                new VehicleEntity("94", VehicleTypeEnum.BUS, ""), 0,
                new ArrayList<>(Collections.singletonList("А - Б")), stations));
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();

        fragment.onListItemClick(fragment.getListView(), null, 0, 0);

        assertEquals("Извличане на времената на пристигане за 100% ПАРК (2696)…",
                shadowOf((ProgressDialog) ShadowDialog.getLatestDialog()).getMessage().toString());
    }
}
