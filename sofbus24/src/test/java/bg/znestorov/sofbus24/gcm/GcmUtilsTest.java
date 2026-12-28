package bg.znestorov.sofbus24.gcm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;

import androidx.fragment.app.FragmentActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowDialog;

import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the settings that an older version of the application saved for its push notifications
 */
@RunWith(RobolectricTestRunner.class)
public class GcmUtilsTest {

    private SharedPreferences settings;

    @Before
    public void setUp() {
        settings = RuntimeEnvironment.getApplication()
                .getSharedPreferences("application_gcm", Context.MODE_PRIVATE);
        settings.edit()
                .putString("regId", "old id")
                .putInt("appVersion", 20)
                .putBoolean("isRated", true)
                .putString("notificationDate", "01.01.2016")
                .commit();
    }

    @Test
    public void oldRegistration_showsNothing() {
        openScreen();

        assertNull(ShadowDialog.getLatestDialog());
    }

    @Test
    public void waitingNotification_isShownOnce() {
        settings.edit()
                .putString("notificationType", "RATE_APP")
                .putString("notificationData", "rate")
                .commit();

        FragmentActivity activity = openScreen();
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertEquals(activity.getString(R.string.gcm_dialog_message_rate),
                shadowOf(dialog).getMessage().toString());

        ShadowDialog.reset();
        openScreen();
        assertNull(ShadowDialog.getLatestDialog());
    }

    @Test
    public void rateLater_isSaved() {
        settings.edit()
                .putString("notificationType", "RATE_APP")
                .putString("notificationData", "rate")
                .commit();
        openScreen();
        assertTrue(settings.getBoolean("isRated", false));

        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertFalse(settings.getBoolean("isRated", true));
    }

    private static FragmentActivity openScreen() {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        GcmUtils.processGcmNotification(activity, activity.getSupportFragmentManager());
        activity.getSupportFragmentManager().executePendingTransactions();
        return activity;
    }
}
