package bg.znestorov.sofbus24.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.widget.ListView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.Sofbus24;

/**
 * Tests with the side menu
 */
@RunWith(RobolectricTestRunner.class)
public class NavDrawerHelperTest {

    private static final int CLOSEST_STATIONS_LIST = 4;

    // The background tasks wait here and are not run
    private final List<Runnable> tasks = new ArrayList<>();

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    @Test
    public void closestStationsList_isOpenedAfterTheAnswerForTheLocation() {
        Activity activity = Robolectric.buildActivity(Sofbus24.class).setup().get();
        assertNull(shadowOf(activity).getLastRequestedPermission());
        tasks.clear();

        ListView menu = activity.findViewById(R.id.navigation_drawer_listview);
        menu.performItemClick(null, CLOSEST_STATIONS_LIST, CLOSEST_STATIONS_LIST);

        ShadowActivity.PermissionsRequest question = shadowOf(activity).getLastRequestedPermission();
        assertNotNull("The location is not asked for", question);
        assertEquals("The location is searched before the answer", 0, tasks.size());

        int[] answers = new int[question.requestedPermissions.length];
        Arrays.fill(answers, PackageManager.PERMISSION_DENIED);
        activity.onRequestPermissionsResult(question.requestCode, question.requestedPermissions, answers);

        assertEquals("The location is searched after the answer", 1, tasks.size());
    }
}
