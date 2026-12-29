package bg.znestorov.sofbus24.route.changes;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.AsyncTask;
import android.widget.Toast;

import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;

import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.LoadTypeEnum;
import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.RouteChanges;
import bg.znestorov.sofbus24.main.RouteChangesDialog;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Retrieving the information about the route changes of the public transport
 * and starting/refreshing the RouteChanges activity
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressLint("StaticFieldLeak")
@SuppressWarnings("deprecation")
public class RetrieveRouteChangesApi extends
        AsyncTask<Void, Void, ArrayList<RouteChangesEntity>> {

    private final Activity context;
    private final GlobalEntity globalContext;

    private final ProgressDialog progressDialog;
    private final LoadTypeEnum loadType;

    /**
     * Shows that the site does not answer or its answer is damaged
     */
    private boolean isSiteError;

    public RetrieveRouteChangesApi(Activity context,
                                   ProgressDialog progressDialog, LoadTypeEnum loadType) {

        this.context = context;
        this.globalContext = ActivityUtils.getGlobalContext(context);

        this.progressDialog = progressDialog;
        this.loadType = loadType;
    }

    @Override
    protected void onPreExecute() {
        super.onPreExecute();
        createLoadingView();
    }

    @Override
    protected ArrayList<RouteChangesEntity> doInBackground(Void... arg0) {

        ArrayList<RouteChangesEntity> routeChangesList;

        try {
            routeChangesList = new ProcessRouteChanges(context,
                    Utils.readUrlBytes(Constants.ROUTE_CHANGES_API_URL_ADDRESS), getVehicles())
                    .getRouteChangesList(System.currentTimeMillis());
        } catch (Exception e) {
            routeChangesList = null;
            isSiteError = !(e instanceof UnknownHostException)
                    && Utils.haveNetworkConnection(context);
        }

        // In case the progress dialog is dismissed - cancel the async task
        if (loadType == LoadTypeEnum.INIT && !progressDialog.isShowing()) {
            cancel(true);
        }

        return routeChangesList;
    }

    /**
     * Get all vehicles for the titles. The notices are more important, so an error is not shown
     */
    private Collection<VehicleEntity> getVehicles() {
        try {
            VehiclesDataSource vehiclesDatasource = new VehiclesDataSource(context);
            vehiclesDatasource.open();
            try {
                return vehiclesDatasource.getAllVehicles();
            } finally {
                vehiclesDatasource.close();
            }
        } catch (RuntimeException e) {
            return Collections.emptyList();
        }
    }

    @Override
    protected void onPostExecute(ArrayList<RouteChangesEntity> routeChangesList) {
        super.onPostExecute(routeChangesList);

        // The user may leave the screen before the answer
        if (context.isFinishing() || context.isDestroyed()) {
            dismissLoadingView();
            return;
        }

        if (routeChangesList == null) {
            ActivityUtils.showToast(context, context.getString(isSiteError
                    ? R.string.app_site_error : R.string.app_internet_error), Toast.LENGTH_LONG);
        } else if (routeChangesList.isEmpty()) {
            ActivityUtils.showToast(context,
                    context.getString(R.string.route_changes_list_empty_text),
                    Toast.LENGTH_LONG);
        }

        if (loadType == LoadTypeEnum.REFRESH) {
            ((RouteChanges) context).refreshRouteChangesList(routeChangesList);
        } else if (routeChangesList != null && !routeChangesList.isEmpty()) {
            Intent routeChangesIntent = new Intent(context, globalContext.isPhoneDevice()
                    ? RouteChanges.class : RouteChangesDialog.class);
            routeChangesIntent.putExtra(RouteChanges.BUNDLE_ROUTE_CHANGES_NEWS_LIST,
                    routeChangesList);
            context.startActivity(routeChangesIntent);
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
        ActivityUtils.lockScreenOrientation(context);

        if (loadType == LoadTypeEnum.INIT) {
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
        try {
            if (progressDialog != null) {
                progressDialog.dismiss();
            }
        } catch (Exception e) {
            /*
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