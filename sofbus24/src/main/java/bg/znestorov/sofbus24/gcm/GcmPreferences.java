package bg.znestorov.sofbus24.gcm;

import android.content.Context;
import android.content.SharedPreferences;

import bg.znestorov.sofbus24.entity.NotificationEntity;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Responsible for the interactions with the SharedPreference file, containing an
 * information about the Google Cloud Messaging services
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class GcmPreferences {

    /**
     * Get the last received push notification in the SharedPreference file
     * (saved by an older version of the application)
     *
     * @param context the current context
     * @return the notification saved in the SharedPreferences file
     */
    public static NotificationEntity getNotification(Context context) {

        SharedPreferences sharedPreferences = context.getSharedPreferences(
                Constants.GCM_PREFERENCES_NAME, Context.MODE_PRIVATE);
        NotificationEntity notification = new NotificationEntity(
                sharedPreferences);

        return notification;
    }

    /**
     * Once the notification is processed, than remove the notification data
     * from the SharedPreferences file
     *
     * @param context the current context
     */
    public static void clearNotification(Context context) {

        SharedPreferences sharedPreferences = context.getSharedPreferences(
                Constants.GCM_PREFERENCES_NAME, Context.MODE_PRIVATE);

        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.remove(Constants.GCM_PREFERENCES_NOTIFICATION_TYPE);
        editor.remove(Constants.GCM_PREFERENCES_NOTIFICATION_DATA);
        editor.apply();
    }

}