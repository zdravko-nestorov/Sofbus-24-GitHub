package bg.znestorov.sofbus24.permissions;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.activity.result.contract.ActivityResultContracts;

import java.util.List;
import java.util.Map;

import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Utils method containing functions concerning Android Permissions.
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class PermissionsUtils {

    /**
     * An {@link ActivityResultContract} to {@link Activity#requestPermissions request permissions}.
     *
     * @param activity       current activity
     * @param appPermissions permissions to grant
     * @param action         action to execute after the permissions are granted
     */
    public static ActivityResultLauncher<String[]> createAndLaunchPermissionLauncher(
            ComponentActivity activity, AppPermissions appPermissions, Runnable action) {

        // Create a launcher for activity result in case of multiple permissions request
        ActivityResultLauncher<String[]> launcher = createPermissionLauncher(
                activity, appPermissions, action);

        // Launch the multiple permissions request
        launchPermissionLauncher(activity, appPermissions, launcher);

        // Return the launcher
        return launcher;
    }

    /**
     * Create an {@link ActivityResultContract} to {@link Activity#requestPermissions
     * request permissions}.
     *
     * @param activity       current activity
     * @param appPermissions permissions to grant
     * @param action         action to execute after the permissions are granted (or after any answer for the location)
     * @return {@link ActivityResultLauncher}
     */
    public static ActivityResultLauncher<String[]> createPermissionLauncher(
            ComponentActivity activity, AppPermissions appPermissions, Runnable action) {

        // Register multiple permissions request for activity result
        return activity.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                permissions -> {
                    // Check if the desired permissions are granted (the location is not mandatory)
                    if (appPermissions == AppPermissions.MAP
                            || checkPermissions(appPermissions.getPermissions(), permissions)) {
                        onPermissionGranted(action);
                    }
                });
    }

    /**
     * Launch an {@link ActivityResultContract} to {@link Activity#requestPermissions
     * request permissions}.
     *
     * @param activity       current activity
     * @param appPermissions permissions to grant
     * @param launcher       {@link ActivityResultLauncher}
     */
    public static void launchPermissionLauncher(
            ComponentActivity activity, AppPermissions appPermissions,
            ActivityResultLauncher<String[]> launcher) {

        // Check if the permission launcher is already running
        ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningTaskInfo> runningTasks = am.getRunningTasks(1);

        // The system doesn't always say which screen is on top
        ComponentName cn = Utils.isEmpty(runningTasks) ? null : runningTasks.get(0).topActivity;
        if (cn != null && Constants.GLOBAL_GRANT_PERMISSION_ACTIVITY.equals(cn.getClassName())) {
            return;
        }

        // Launch the permission launcher
        try {
            launcher.launch(appPermissions.getPermissions());
        } catch (Exception e) {
            // Swallow the exception, nothing can be done
        }
    }

    private static boolean checkPermissions(
            String[] reqPermissions, Map<String, Boolean> resPermissions) {

        // Check if all requested permissions are granted
        for (String reqPermission : reqPermissions) {
            if (resPermissions.get(reqPermission) != Boolean.TRUE) {
                return false;
            }
        }
        return true;
    }

    private static void onPermissionGranted(Runnable action) {
        // Execute the desired user action (if provided)
        if (action != null) {
            action.run();
        }
    }
}