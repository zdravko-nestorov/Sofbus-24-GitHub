package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Looper;
import android.view.View;

import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

/**
 * Tests with the message that Street View can't be opened
 */
@RunWith(RobolectricTestRunner.class)
public class GoogleStreetViewErrorDialogTest {

    @Test
    public void message_isTrueAndHasOnlyOneButton() {
        assertMessage("Google Street View не е достъпен за това място или на това устройство. "
                + "За него е нужно приложението Google Maps.");
    }

    @Test
    @Config(qualifiers = "en")
    public void messageInEnglish_isTrueAndHasOnlyOneButton() {
        assertMessage("Google Street View is not available for this place or on this device. "
                + "It needs the Google Maps application.");
    }

    private static void assertMessage(String message) {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        ActivityUtils.showGoogleStreetViewErrorDialog(activity);
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog window = (AlertDialog) ShadowDialog.getLatestDialog();

        assertEquals(message, shadowOf(window).getMessage().toString());
        assertEquals(View.GONE, window.getButton(DialogInterface.BUTTON_NEGATIVE).getVisibility());
        assertEquals(View.GONE, window.getButton(DialogInterface.BUTTON_NEUTRAL).getVisibility());

        window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(window.isShowing());
        assertNull(shadowOf((Activity) activity).getNextStartedActivity());
    }
}
