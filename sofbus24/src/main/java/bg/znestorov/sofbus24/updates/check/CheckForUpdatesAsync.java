package bg.znestorov.sofbus24.updates.check;

import android.annotation.SuppressLint;
import android.os.AsyncTask;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import org.w3c.dom.Document;

import java.io.InputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import bg.znestorov.sofbus24.about.UpdateApplicationDialog;
import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.entity.UpdateTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Asynchronous class used for checking for updates from a URL address and parse
 * it to a configuration object
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class CheckForUpdatesAsync extends AsyncTask<Void, Void, ConfigEntity> {

    @SuppressLint("StaticFieldLeak")
    private final FragmentActivity context;
    private final UpdateTypeEnum updateType;

    public CheckForUpdatesAsync(FragmentActivity context,
                                UpdateTypeEnum updateType) {

        this.context = context;
        this.updateType = updateType;
    }

    @Override
    protected void onPreExecute() {
        super.onPreExecute();
        ActivityUtils.lockScreenOrientation(context);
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

            if (updateType == UpdateTypeEnum.DB) {
                updateDb(appConfig);
            }
        } catch (Exception e) {
            return null;
        }

        return appConfig;
    }

    @Override
    protected void onPostExecute(ConfigEntity newConfig) {
        super.onPostExecute(newConfig);
        ActivityUtils.unlockScreenOrientation(context);

        // If the check failed, try again on the next start of the application
        if (newConfig == null || !newConfig.isValidConfig()) {
            return;
        }

        if (updateType == UpdateTypeEnum.APP) {
            try {
                updateApp(newConfig);
            } catch (Exception e) {
                // Do nothing
                // https://stackoverflow.com/a/35431196/7794942
            }
        }

        CheckForUpdatesPreferences.setLastCheckDate(context,
                Utils.getCurrentDate(), updateType);
    }

    @Override
    protected void onCancelled() {
        super.onCancelled();

        CheckForUpdatesPreferences.clearLastCheckDate(context, updateType);

        ActivityUtils.unlockScreenOrientation(context);
    }

    /**
     * Check if the application should be updated and show an DialogFragment if
     * needed
     *
     * @param newConfig the new application configuration
     */
    private void updateApp(ConfigEntity newConfig) {

        ConfigEntity currentConfig = new ConfigEntity(context);

        if (newConfig.isValidConfig()
                && currentConfig.getVersionCode() < newConfig.getVersionCode()) {
            DialogFragment dialogFragment = UpdateApplicationDialog
                    .newInstance(String.format(
                            context.getString(R.string.about_update_app_new),
                            newConfig.getVersionName()));
            dialogFragment.show(context.getSupportFragmentManager(),
                    "dialogFragment");
        }
    }

    /**
     * Check if the database should be updated
     *
     * @param newConfig the new application configuration
     */
    private void updateDb(ConfigEntity newConfig) throws Exception {

        if (newConfig.isValidConfig()
                && CheckForUpdatesPreferences.getDbVersion(context) < newConfig
                .getSofbus24DbVersion()) {
            Sofbus24DatabaseUtils.downloadSofbus24Database(context, newConfig);
        }
    }
}