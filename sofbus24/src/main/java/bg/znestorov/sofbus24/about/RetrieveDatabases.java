package bg.znestorov.sofbus24.about;

import android.annotation.SuppressLint;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.os.AsyncTask;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Asynchronous class used for retrieving the Databases from URL addresses and
 * replace the existing ones in the memory
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressLint("StaticFieldLeak")
class RetrieveDatabases extends AsyncTask<Void, Void, Boolean> {

    private final FragmentActivity context;
    private final ProgressDialog progressDialog;
    private final ConfigEntity newConfig;

    public RetrieveDatabases(FragmentActivity context,
                             ProgressDialog progressDialog, ConfigEntity newConfig) {

        this.context = context;
        this.progressDialog = progressDialog;
        this.newConfig = newConfig;
    }

    @Override
    protected void onPreExecute() {
        super.onPreExecute();
        createLoadingView();
    }

    @Override
    protected Boolean doInBackground(Void... params) {
        try {
            Sofbus24DatabaseUtils.downloadSofbus24Database(context, newConfig);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onPostExecute(Boolean isDownloaded) {
        super.onPostExecute(isDownloaded);

        // Check if this is an user update (progressDialog is not null)
        if (progressDialog != null) {

            // Check if the information is successfully retrieved or an Internet
            // error occurred
            if (isDownloaded) {
                // The user can leave the screen before the end of the download. The new stations
                // are installed on the next start
                if (!context.getSupportFragmentManager().isStateSaved()) {
                    DialogFragment dialogFragment = RestartApplicationDialog
                            .newInstance();
                    dialogFragment.show(context.getSupportFragmentManager(),
                            "dialog");
                }
            } else {
                ActivityUtils.showNoInternetToast(context);
            }
        }

        dismissLoadingView();
    }

    @Override
    protected void onCancelled() {
        super.onCancelled();
        dismissLoadingView();
    }

    /**
     * Create the loading view and lock the screen
     */
    private void createLoadingView() {

        if (progressDialog != null) {
            ActivityUtils.lockScreenOrientation(context);

            progressDialog.setIndeterminate(true);
            progressDialog.setCancelable(true);
            progressDialog
                    .setOnCancelListener(new DialogInterface.OnCancelListener() {
                        public void onCancel(DialogInterface dialog) {
                            cancel(true);
                        }
                    });
            progressDialog.show();
        }
    }

    /**
     * Dismiss the loading view and unlock the screen
     */
    private void dismissLoadingView() {
        if (progressDialog != null) {
            try {
                progressDialog.dismiss();
            } catch (Exception e) {
                // The screen is closed before the end of the download, so there is no window
            }

            ActivityUtils.unlockScreenOrientation(context);
        }
    }
}