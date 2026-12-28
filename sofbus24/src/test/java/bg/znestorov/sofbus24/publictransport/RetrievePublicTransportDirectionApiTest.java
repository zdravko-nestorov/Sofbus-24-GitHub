package bg.znestorov.sofbus24.publictransport;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.ProgressDialog;
import android.os.Looper;

import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.schedule.ScheduleVehicleFragment;

/**
 * Tests with the choice of a direction, after a tap on a line
 */
@RunWith(RobolectricTestRunner.class)
public class RetrievePublicTransportDirectionApiTest {

    // The background tasks wait here, until the test runs them
    private final List<Runnable> tasks = new ArrayList<>();
    private FragmentActivity activity;
    private ScheduleVehicleFragment fragment;

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(tasks::add);

        activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        fragment = ScheduleVehicleFragment.newInstance(0);
        activity.getSupportFragmentManager().beginTransaction()
                .add(fragment, "lines").commitNowAllowingStateLoss();
    }

    @Test
    public void openScreen_theDirectionsAreShown() {
        ProgressDialog progressDialog = retrieve("94");
        runTasks();

        assertFalse(progressDialog.isShowing());
        assertNotNull(fragment.getChildFragmentManager().findFragmentByTag("dialog"));
    }

    @Test
    public void closedScreen_theResultIsIgnored() {
        for (String line : new String[]{"94", "no such line"}) {
            ProgressDialog progressDialog = retrieve(line);
            if (fragment.isAdded()) {
                activity.getSupportFragmentManager().beginTransaction()
                        .remove(fragment).commitNowAllowingStateLoss();
            }
            runTasks();

            assertFalse(progressDialog.isShowing());
            assertNull(ShadowToast.getLatestToast());
        }
    }

    private ProgressDialog retrieve(String line) {
        ProgressDialog progressDialog = new ProgressDialog(activity);
        new RetrievePublicTransportDirectionApi(activity, fragment, progressDialog,
                new VehicleEntity(line, VehicleTypeEnum.BUS, "")).execute();
        return progressDialog;
    }

    private void runTasks() {
        for (Runnable task : new ArrayList<>(tasks)) {
            task.run();
        }
        tasks.clear();
        shadowOf(Looper.getMainLooper()).idle();
    }
}
