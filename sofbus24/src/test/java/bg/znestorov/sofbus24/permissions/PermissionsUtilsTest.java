package bg.znestorov.sofbus24.permissions;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentName;
import android.os.Looper;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;

import java.util.Collections;
import java.util.List;


/**
 * Tests with the question for the permissions
 */
@RunWith(RobolectricTestRunner.class)
public class PermissionsUtilsTest {

    private Application application;
    private int answers;

    @Before
    public void setUp() {
        application = RuntimeEnvironment.getApplication();
        shadowOf(application).grantPermissions(AppPermissions.MAP.getPermissions());
    }

    @Test
    public void launch_continuesWithoutAKnownTopScreen() {
        launch(Collections.singletonList(task(null)));
        assertEquals(1, answers);
    }

    @Test
    public void launch_continuesWithoutAKnownTask() {
        launch(Collections.emptyList());
        assertEquals(1, answers);
    }

    @Test
    public void launch_continuesOverAnotherScreen() {
        launch(Collections.singletonList(task("bg.znestorov.sofbus24.main.Sofbus24")));
        assertEquals(1, answers);
    }

    @Test
    public void launch_doesNotAskTwice() {
        for (String application : new String[]{"packageinstaller", "permissioncontroller"}) {
            launch(Collections.singletonList(task(
                    "com.android." + application + ".permission.ui.GrantPermissionsActivity")));
            assertEquals(application, 0, answers);
        }
    }

    private void launch(List<ActivityManager.RunningTaskInfo> tasks) {
        shadowOf(application.getSystemService(ActivityManager.class)).setTasks(tasks);

        ActivityController<ComponentActivity> controller = Robolectric.buildActivity(ComponentActivity.class);
        ActivityResultLauncher<String[]> launcher = PermissionsUtils.createPermissionLauncher(
                controller.get(), AppPermissions.MAP, () -> answers++);
        controller.setup();

        PermissionsUtils.launchPermissionLauncher(controller.get(), AppPermissions.MAP, launcher);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static ActivityManager.RunningTaskInfo task(String topScreen) {
        ActivityManager.RunningTaskInfo task = new ActivityManager.RunningTaskInfo();
        task.topActivity = topScreen == null ? null : new ComponentName("test", topScreen);
        return task;
    }
}
