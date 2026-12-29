package bg.znestorov.sofbus24.backup;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Html;
import android.text.TextUtils;
import android.widget.ArrayAdapter;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Dialog informing the user about the backup options
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class ChooseBackupDialog extends DialogFragment {

    static final String BACKUP_CHOICE = "BACKUP CHOICE";

    public static ChooseBackupDialog newInstance() {
        return new ChooseBackupDialog();
    }

    /**
     * Register the system file pickers. It should be called in "onCreate", so the
     * chosen file is received even if the activity is recreated in the meantime
     *
     * @param context the activity that shows the dialog
     */
    public static void registerFilePickers(FragmentActivity context) {

        ActivityResultLauncher<String[]> importLauncher = context.registerForActivityResult(
                new OpenBackup(), uri -> confirmImport(context, uri));
        ActivityResultLauncher<String> exportLauncher = context.registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
                    if (uri != null) {
                        new ExportDataAsync(context, uri).execute();
                    }
                });

        // The dialog is already closed when the file is chosen, so the activity starts the pickers
        context.getSupportFragmentManager().setFragmentResultListener(BACKUP_CHOICE, context, (key, choice) -> {
            boolean isImport = choice.getInt(BACKUP_CHOICE) == 0;
            try {
                if (isImport) {
                    // The pickers can't filter by extension, and the storages give different types to the
                    // backup, so show all files (a wrong one is refused)
                    importLauncher.launch(new String[]{"*/*"});
                } else {
                    exportLauncher.launch("sofbus24_backup.sofbus24");
                }
            } catch (ActivityNotFoundException e) {
                ActivityUtils.showLongToast(context, context.getString(
                        isImport ? R.string.backup_import_failed : R.string.backup_export_failed));
            }
        });
    }

    private static void confirmImport(FragmentActivity context, Uri uri) {

        // Check if the user cancelled the picker
        if (uri == null) {
            return;
        }

        String message = context.getString(R.string.backup_import_confirm_msg, getFileName(context, uri));
        new AlertDialog.Builder(context).setTitle(R.string.backup_import_confirm_title)
                .setMessage(Html.fromHtml(message))
                .setNegativeButton(R.string.app_button_no, null)
                .setPositiveButton(R.string.app_button_yes,
                        (dialog, which) -> new ImportDataAsync(context, uri).execute())
                .show();
    }

    static String getFileName(Context context, Uri uri) {
        String fileName = DocumentFile.fromSingleUri(context, uri).getName();

        return TextUtils.htmlEncode(fileName != null ? fileName : uri.toString());
    }

    /**
     * On Android 7 "Downloads" doesn't show the backup that the old versions wrote there. The user finds
     * it in the storage of the phone, but before Android 10 the picker hides it without this extra.
     */
    private static class OpenBackup extends ActivityResultContracts.OpenDocument {

        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, @NonNull String[] types) {
            Intent intent = super.createIntent(context, types);
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                intent.putExtra("android.content.extra.SHOW_ADVANCED", true);
            }
            return intent;
        }
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {

        final FragmentActivity context = getActivity();

        // Explicitly set the default locale before initializing the the dialog content
        // Otherwise the locale is incorrectly retrieved
        LanguageChange.selectLocale(context);

        String title = getString(R.string.backup_import_export_choice);
        List<String> chooseBackupItems = Arrays.asList(getResources().getStringArray(R.array.backupChooseItems));

        ArrayAdapter<String> chooseBackupAdapter = new ArrayAdapter<String>(
                context, R.layout.activity_choose_backup_item,
                chooseBackupItems);

        DialogInterface.OnClickListener onListItemClickListener = new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialoginterface, int i) {
                Bundle choice = new Bundle();
                choice.putInt(BACKUP_CHOICE, i);
                getParentFragmentManager().setFragmentResult(BACKUP_CHOICE, choice);
            }
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title).setAdapter(chooseBackupAdapter,
                onListItemClickListener);

        return builder.create();
    }

}