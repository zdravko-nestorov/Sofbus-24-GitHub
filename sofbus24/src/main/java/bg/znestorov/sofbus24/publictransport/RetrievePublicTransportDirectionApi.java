package bg.znestorov.sofbus24.publictransport;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.os.AsyncTask;
import android.text.Html;
import android.widget.Toast;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import java.util.ArrayList;

import bg.znestorov.sofbus24.databases.DroidTransDataSource;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.main.History;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.schedule.ScheduleVehicleFragment;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.virtualboards.VirtualBoardsTimeFragment;

/**
 * Async class used to retrieve the public transport directions from the Sofbus 24
 * database (directions' names and stations)
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressWarnings("deprecation")
@SuppressLint("StaticFieldLeak")
public class RetrievePublicTransportDirectionApi extends AsyncTask<Void, Void, DirectionsEntity> {

    private final Activity context;
    private final Object callerInstance;

    private final ProgressDialog progressDialog;
    private final VehicleEntity vehicle;
    // The number of the stop with the arrivals, null if the line is not opened from there
    private final String station;

    private final DroidTransDataSource droidTransDataSource;

    public RetrievePublicTransportDirectionApi(Activity context,
                                               Object callerInstance, ProgressDialog progressDialog,
                                               VehicleEntity vehicle) {
        this(context, callerInstance, progressDialog, vehicle, null);
    }

    public RetrievePublicTransportDirectionApi(Activity context,
                                               Object callerInstance, ProgressDialog progressDialog,
                                               VehicleEntity vehicle, String station) {
        this.context = context;
        this.callerInstance = callerInstance;

        this.progressDialog = progressDialog;
        this.vehicle = vehicle;
        this.station = station;

        this.droidTransDataSource = new DroidTransDataSource(context);
    }

    @Override
    protected void onPreExecute() {
        super.onPreExecute();
        createLoadingView();
    }

    @Override
    protected DirectionsEntity doInBackground(Void... params) {

        droidTransDataSource.open();

        // Retrieve the direction names and stations for this vehicles from the DB
        ArrayList<String> directionsNames = droidTransDataSource.
                getVehicleDirections(vehicle.getType(), vehicle.getNumber());
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<>();

        // In case we have any directions returned from the database, get the associated stations
        if (directionsNames != null && !directionsNames.isEmpty()) {
            for (Integer route : droidTransDataSource.getVehicleRoutes(vehicle.getType(), vehicle.getNumber())) {
                directionsList.add(droidTransDataSource.getVehicleStations(
                        vehicle.getType(), vehicle.getNumber(), route));
            }
        }
        droidTransDataSource.close();

        DirectionsEntity ptDirectionsEntity;
        if (directionsList.isEmpty()) {
            ptDirectionsEntity = new DirectionsEntity();
        } else {
            ptDirectionsEntity = new DirectionsEntity(station == null ? vehicle : getSavedVehicle(),
                    0, directionsNames, directionsList);
            ptDirectionsEntity.setCurrentStation(station);
        }

        return ptDirectionsEntity;
    }

    /**
     * Get the line as it is in the database. The one with the arrivals has only the last stop as a
     * direction, and the direction goes into the history
     */
    private VehicleEntity getSavedVehicle() {
        VehiclesDataSource vehiclesDataSource = new VehiclesDataSource(context);
        vehiclesDataSource.open();
        try {
            for (VehicleEntity savedVehicle : vehiclesDataSource.getVehiclesViaSearch(
                    vehicle.getType(), vehicle.getNumber())) {
                if (savedVehicle.getNumber().equals(vehicle.getNumber())) {
                    return savedVehicle;
                }
            }
        } finally {
            vehiclesDataSource.close();
        }
        return vehicle;
    }

    @Override
    protected void onPostExecute(final DirectionsEntity ptDirectionsEntity) {
        super.onPostExecute(ptDirectionsEntity);

        // The user can close the screen before the end of the task, so there is no place for the
        // result
        if (callerInstance instanceof ScheduleVehicleFragment
                && !((ScheduleVehicleFragment) callerInstance).isAdded()) {
            dismissLoadingView();
            return;
        }
        // The same for the screen with the arrivals, it can also be behind another application
        if (callerInstance instanceof VirtualBoardsTimeFragment
                && !((VirtualBoardsTimeFragment) callerInstance).isResumed()) {
            dismissLoadingView();
            return;
        }

        // Check if the line is in the database
        int direction = station == null || !ptDirectionsEntity.isDirectionSet() ? -1
                : ptDirectionsEntity.findDirection(station, vehicle.getLastStation());
        if (direction != -1) {
            ChooseDirectionDialog.openDirection(context, ptDirectionsEntity, direction);
        } else if (ptDirectionsEntity.isDirectionSet()) {

            // Get the fragment manager to start the dialog fragment
            FragmentManager fragmentManager;
            if (callerInstance instanceof Fragment) {
                fragmentManager = ((Fragment) callerInstance)
                        .getChildFragmentManager();
            } else {
                fragmentManager = ((History) callerInstance)
                        .getSupportFragmentManager();
            }

            // Show the dialog fragment with the directions
            try {
                DialogFragment dialogFragment = ChooseDirectionDialog
                        .newInstance(ptDirectionsEntity);
                dialogFragment.show(fragmentManager, "dialog");
            } catch (Exception e) {
                /*
                 * Strange bug reported in GooglePlay - may be the orientation
                 * is released before the dialog fragment is shown. In this case
                 * the app crashes because the dialog tries to show after
                 * savedInstanceState() method is called.
                 *
                 * GooglePlayError: java.lang.IllegalStateException: Can not
                 * perform this action after onSaveInstanceState
                 */
            }

        } else {
            // For example, a line from the history that is removed with an update of the stations
            ActivityUtils.showToast(context, Html.fromHtml(context.getString(R.string.pt_line_missing,
                    ActivityUtils.getVehicleTitle(context, vehicle))), Toast.LENGTH_LONG);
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