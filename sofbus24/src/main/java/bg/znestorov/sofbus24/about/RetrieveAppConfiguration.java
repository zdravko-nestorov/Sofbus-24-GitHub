package bg.znestorov.sofbus24.about;

import android.annotation.SuppressLint;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.os.AsyncTask;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import org.w3c.dom.Document;

import java.io.InputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.updates.check.CheckForUpdatesPreferences;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Asynchronous class used for retrieving the application configuration from a
 * URL address and parse it to a configuration object
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressLint("StaticFieldLeak")
public class RetrieveAppConfiguration extends AsyncTask<Void, Void, ConfigEntity> {

    private final FragmentActivity context;
    private final Fragment fragment;
    private final ProgressDialog progressDialog;
    private final boolean updateApp;

    public RetrieveAppConfiguration(FragmentActivity context, Fragment fragment,
                                    ProgressDialog progressDialog, boolean updateApp) {
        this.context = context;
        this.fragment = fragment;
        this.progressDialog = progressDialog;
        this.updateApp = updateApp;
    }

    @Override
    protected void onPreExecute() {
        super.onPreExecute();
        createLoadingView();
    }

    @Override
    protected ConfigEntity doInBackground(Void... params) {
        ConfigEntity appConfig = null;

        try {
            // Get the configuration as an InputStream from the station URL
            DocumentBuilderFactory factory = DocumentBuilderFactory
                    .newInstance();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc;
            try (InputStream in = Utils.openConnection(Constants.CONFIGURATION_URL).getInputStream()) {
                doc = builder.parse(in);
            }

            // Create a configuration object from the Document
            appConfig = new ConfigEntity(doc);
        } catch (Exception e) {
            // Not a valid configuration, so the user sees that the check has failed
            appConfig = new ConfigEntity();
        }

        return appConfig;
    }

    @Override
    protected void onPostExecute(ConfigEntity newConfig) {
        super.onPostExecute(newConfig);

        // Check if the information is successfully retrieved or an Internet
        // error occurred
        if (newConfig.isValidConfig()) {
            ConfigEntity currentConfig = new ConfigEntity(context);

            if (updateApp) {
                updateApp(currentConfig, newConfig);
            } else {
                updateDb(newConfig);
            }
        } else {
            ActivityUtils.showNoInternetToast(context);
        }

        dismissLoadingView();
    }

    @Override
    protected void onCancelled() {
        super.onCancelled();
        dismissLoadingView();
    }

    /**
     * Update the current DB if needed
     *
     * @param newConfig the new application configuration
     */
    private void updateDb(final ConfigEntity newConfig) {

        // Check if new DB is available
        DialogFragment dialogFragment;
        if (CheckForUpdatesPreferences.getDbVersion(context) < newConfig
                .getSofbus24DbVersion()) {
            dialogFragment = UpdateDatabaseDialog.newInstance(newConfig);
        } else {
            dialogFragment = UpdateInformationDialog.newInstance(context
                    .getString(R.string.about_update_db_last));
        }

        showDialog(context.getSupportFragmentManager(), dialogFragment);
    }

    /**
     * Update the application
     *
     * @param currentConfig the current application configuration
     * @param newConfig     the new application configuration
     */
    private void updateApp(ConfigEntity currentConfig, ConfigEntity newConfig) {

        // The user can close the tab before the end of the check, so there is no place for the
        // result
        if (fragment != null && !fragment.isAdded()) {
            return;
        }

        // Check if new application version is available
        DialogFragment dialogFragment;
        FragmentManager fragmentManager;
        if (fragment == null) {
            fragmentManager = context.getSupportFragmentManager();
        } else {
            fragmentManager = fragment.getChildFragmentManager();
        }

        if (currentConfig.getVersionCode() < newConfig.getVersionCode()) {
            dialogFragment = UpdateApplicationDialog.newInstance(String.format(
                    context.getString(R.string.about_update_app_new),
                    newConfig.getVersionName()));
        } else {
            dialogFragment = UpdateInformationDialog.newInstance(String.format(
                    context.getString(R.string.about_update_app_last),
                    currentConfig.getVersionName()));
        }

        showDialog(fragmentManager, dialogFragment);
    }

    /**
     * Show the result of the check. It is skipped if the screen is not active anymore, because the
     * user can leave it before the end of the check
     *
     * @param fragmentManager the fragment manager of the screen
     * @param dialogFragment  the dialog with the result
     */
    private void showDialog(FragmentManager fragmentManager, DialogFragment dialogFragment) {
        if (!context.isFinishing() && !fragmentManager.isStateSaved()) {
            dialogFragment.show(fragmentManager, "dialogFragment");
        }
    }

    /**
     * Create the loading view and lock the screen
     */
    private void createLoadingView() {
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

    /**
     * Dismiss the loading view and unlock the screen
     */
    private void dismissLoadingView() {
        try {
            if (progressDialog != null) {
                progressDialog.dismiss();
            }
        } catch (Exception e) {
            /**
             * Fixing a strange error that is happening sometimes when the
             * dialog is dismissed. I guess sometimes activity gets finished
             * before the dialog successfully dismisses.
             *
             * java.lang.IllegalArgumentException: View not attached to window
             * manager
             */
        }

        ActivityUtils.unlockScreenOrientation(context);
    }
}