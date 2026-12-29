package bg.znestorov.sofbus24.backup;

import static org.junit.Assert.assertArrayEquals;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Bundle;

import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

/**
 * Tests with the file picker for the backup
 */
@RunWith(RobolectricTestRunner.class)
public class ChooseBackupDialogTest {

    @Test
    public void restore_theBackupCanBeChosenWithEveryType() {
        ActivityController<FragmentActivity> controller = Robolectric.buildActivity(FragmentActivity.class);
        ChooseBackupDialog.registerFilePickers(controller.get());
        controller.setup();

        Bundle choice = new Bundle();
        choice.putInt(ChooseBackupDialog.BACKUP_CHOICE, 0);
        controller.get().getSupportFragmentManager().setFragmentResult(ChooseBackupDialog.BACKUP_CHOICE, choice);

        Intent picker = shadowOf(controller.get()).getNextStartedActivity();
        assertArrayEquals(new String[]{"*/*"}, picker.getStringArrayExtra(Intent.EXTRA_MIME_TYPES));
    }
}
