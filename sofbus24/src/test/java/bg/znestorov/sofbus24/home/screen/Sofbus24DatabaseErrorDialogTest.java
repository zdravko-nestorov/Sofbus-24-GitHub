package bg.znestorov.sofbus24.home.screen;

import static org.junit.Assert.assertArrayEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Looper;

import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

/**
 * Tests with the window about an error in the database
 */
@RunWith(RobolectricTestRunner.class)
public class Sofbus24DatabaseErrorDialogTest {

    @Test
    public void email_isSentToTheAddressOfTheApplication() {
        FragmentActivity activity = Robolectric.buildActivity(StartScreen.class).setup().get();
        Sofbus24DatabaseErrorDialog dialog = Sofbus24DatabaseErrorDialog.newInstance();
        dialog.showNow(activity.getSupportFragmentManager(), "dialog");

        ((AlertDialog) dialog.getDialog()).getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        Intent chooser = shadowOf(activity).getNextStartedActivity();
        Intent email = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertArrayEquals(new String[]{"sofbus24@gmail.com"}, email.getStringArrayExtra(Intent.EXTRA_EMAIL));
    }

    /**
     * The window needs an activity that can create the database again
     */
    public static class StartScreen extends FragmentActivity
            implements Sofbus24DatabaseErrorDialog.OnRecreateDatabaseListener {

        @Override
        public void onRecreateDatabaseClicked() {
        }
    }
}
