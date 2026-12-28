package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.location.LocationManager;
import android.os.Looper;
import android.widget.TextView;

import com.nostra13.universalimageloader.core.ImageLoader;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Tests with the application class of the system: during a backup or a restore the system starts the
 * process with it, and the user can open a screen in the same process
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class RestrictedApplicationTest {

    // The background tasks wait here, until the test runs them
    private final Deque<Runnable> tasks = new ArrayDeque<>();

    @Before
    public void setUp() {
        Activity activity = TestSupport.createActivityWithStationsDb();

        // Do not download the picture of the stop
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);

        // No location, so nothing waits for it
        LocationManager locationManager = activity.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    @Test
    public void arrivals_areOpened() {
        StationEntity station = new StationEntity("2220", "2696", "ПЛ. ОРЛОВ МОСТ", "42.6199401895",
                "23.2973613422", VehicleTypeEnum.BTT, "");
        Intent intent = new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION,
                new VirtualBoardsStationEntity(station, new Date(0), new Date(0), new ArrayList<>()));

        Activity activity = Robolectric.buildActivity(VirtualBoardsTime.class, intent).setup().get();

        TextView caption = activity.findViewById(R.id.vb_time_station_caption);
        assertEquals("ПЛ. ОРЛОВ МОСТ (2696)", caption.getText().toString());
    }

    @Test
    public void start_opensTheHomeScreen() {
        NavDrawerHomeScreenPreferences.setUserChoice(TestSupport.createActivity(), 0);
        ActivityController<HomeScreenSelect> controller = Robolectric.buildActivity(HomeScreenSelect.class).setup();
        assertFalse(tasks.isEmpty());
        while (!tasks.isEmpty()) {
            tasks.remove().run();
            shadowOf(Looper.getMainLooper()).idle();
        }

        Intent homeScreen = shadowOf(controller.get()).getNextStartedActivityForResult().intent;
        assertEquals(Sofbus24.class.getName(), homeScreen.getComponent().getClassName());
        assertNotNull(Robolectric.buildActivity(Sofbus24.class, homeScreen).setup().get().findViewById(R.id.sofbus24_tabs));
    }
}
