package bg.znestorov.sofbus24.backup;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/**
 * Tests with the file picker for the backup
 */
@RunWith(RobolectricTestRunner.class)
public class ChooseBackupDialogTest {

    @Test
    public void restore_theBackupCanBeChosenWithEveryType() {
        assertArrayEquals(new String[]{"*/*"}, openPicker().getStringArrayExtra(Intent.EXTRA_MIME_TYPES));
    }

    @Test
    @Config(sdk = {24, 28, 29, 35})
    public void restore_theStorageOfThePhoneIsShownBeforeAndroid10() {
        assertEquals(Build.VERSION.SDK_INT < Build.VERSION_CODES.Q,
                openPicker().getBooleanExtra("android.content.extra.SHOW_ADVANCED", false));
    }

    private static Intent openPicker() {
        ActivityController<FragmentActivity> controller = Robolectric.buildActivity(FragmentActivity.class);
        ChooseBackupDialog.registerFilePickers(controller.get());
        controller.setup();

        Bundle choice = new Bundle();
        choice.putInt(ChooseBackupDialog.BACKUP_CHOICE, 0);
        controller.get().getSupportFragmentManager().setFragmentResult(ChooseBackupDialog.BACKUP_CHOICE, choice);

        return shadowOf(controller.get()).getNextStartedActivity();
    }
}
