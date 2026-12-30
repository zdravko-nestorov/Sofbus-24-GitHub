package bg.znestorov.sofbus24.virtualboards;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.SQLException;
import android.location.Location;
import android.os.AsyncTask;
import android.text.Html;
import android.text.Spanned;
import android.text.TextUtils;
import android.widget.Toast;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.HtmlRequestCodesEnum;
import bg.znestorov.sofbus24.entity.HtmlResultCodesEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.main.VirtualBoardsTimeDialog;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * It is used to retrieve the information from the SKGT site and transform it in
 * an appropriate form, according to the activity called it
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class RetrieveVirtualBoardsApi {

    // A stop can be moved a little and keep its number
    private static final int MOVED_STATION_METERS = 1000;
    private static final int WRONG_PLACE_METERS = 100000;

    private final Activity context;
    private final GlobalEntity globalContext;
    private final Object callerInstance;
    private final HtmlRequestCodesEnum htmlRequestCode;
    private final StationsDataSource stationsDatasource;
    private final FavouritesDataSource favouriteDatasource;
    private StationEntity station;
    private VehicleEntity vehicle;
    private HtmlResultCodesEnum htmlResultCode;

    /**
     * Shows that there is a network, but the site does not send a good answer
     */
    private boolean isSiteError;

    /**
     * Shows that the station is not in the database (its number is old, or the database is made
     * while no line stops there)
     */
    private boolean isStationMissing;

    public RetrieveVirtualBoardsApi(Activity context, Object callerInstance, StationEntity station,
                                    VehicleEntity vehicle, HtmlRequestCodesEnum htmlRequestCode) {

        // Set the current activity context and the object that created an instance
        // of this class
        this.context = context;
        this.globalContext = ActivityUtils.getGlobalContext(context);
        this.callerInstance = callerInstance;

        // Set the selected station and vehicle (if any)
        this.station = station;
        this.vehicle = vehicle;

        // Set the type of call to the class
        this.htmlRequestCode = htmlRequestCode;

        // Create an instance of the stations and the favourite database
        this.stationsDatasource = new StationsDataSource(context);
        this.favouriteDatasource = new FavouritesDataSource(context);
    }

    /**
     * Retrieve the information for the selected station
     */
    public void getSumcInformation() {

        // Create the appropriate progress dialog message (if searched by HomeScreen -
        // show only the searched string, otherwise - the station caption)
        Spanned progressDialogMsg = getToastMsg(context.getString(R.string.vb_time_retrieve_info));

        // Retrieve the full station information (station taken from Favourites or other place)
        if (htmlRequestCode != HtmlRequestCodesEnum.MULTIPLE_RESULTS && station != null) {
            StationEntity dbStation = null;
            try {
                stationsDatasource.open();
                dbStation = stationsDatasource.getStation(station);
                stationsDatasource.close();
                isStationMissing = dbStation == null;
            } catch (SQLException e) {
                // It is not known if the station is in the database
            }

            if (dbStation != null) {
                if (htmlRequestCode == HtmlRequestCodesEnum.FAVOURITES && isAnotherStation(station, dbStation)) {
                    ActivityUtils.showToast(context, Html.fromHtml(String.format(
                            context.getString(R.string.fav_item_number_moved), dbStation.getNumber(),
                            Utils.getHtmlStationName(dbStation.getName()))), Toast.LENGTH_LONG);
                }
                station = dbStation;
            } else {
                // The number and the type of the saved station are enough for the site
                setMissingStationType();
            }
        }

        // Making HttpRequest and showing a progress dialog if needed (based on station type)
        ProgressDialog progressDialog = createProgressDialog(progressDialogMsg);
        RetrieveSumcInformation retrieveSumcInformation = new RetrieveSumcInformation(
                progressDialog);
        retrieveSumcInformation.execute();
    }

    /**
     * Check if the number of a favourite now belongs to another station. The old versions could save a
     * wrong longitude, and such a place is very far away
     */
    private static boolean isAnotherStation(StationEntity favourite, StationEntity dbStation) {
        try {
            float[] distance = new float[1];
            Location.distanceBetween(Double.parseDouble(favourite.getLat()), Double.parseDouble(favourite.getLon()),
                    Double.parseDouble(dbStation.getLat()), Double.parseDouble(dbStation.getLon()), distance);
            return distance[0] > MOVED_STATION_METERS && distance[0] < WRONG_PLACE_METERS;
        } catch (NullPointerException | IllegalArgumentException e) {
            // One of them has no place
            return false;
        }
    }

    /**
     * Set the type of a station that is not in the database. The history saves no type, and the
     * favourites take it from the database. Only the metro stations have a number with 6 digits
     */
    private void setMissingStationType() {
        if (!station.isMetroStationByType()) {
            station.setType(station.getNumber().matches("\\d{6}")
                    ? VehicleTypeEnum.METRO : VehicleTypeEnum.BTT);
        }
    }

    /**
     * Processing the html result and start new activity if needed (checks for
     * all possible errors that can occur)
     *
     * @param stations the stations returned from the SKGT request or database
     */
    @SuppressLint("StaticFieldLeak")
    private void processJsonResult(List<StationEntity> stations) {

        // Hide the keyboard if it was shown because of the CAPTCHA
        ActivityUtils.hideKeyboard(context);

        switch (htmlResultCode) {
            // In case of an error with the result (no Internet or no information)
            case NO_INTERNET:
            case NO_INFORMATION:
                switch (htmlRequestCode) {
                    case REFRESH:
                        ((VirtualBoardsTime) callerInstance)
                                .refreshVirtualBoardsTimeFragment(null, getErrorMsg());
                        break;
                    case MULTIPLE_RESULTS:
                        ((VirtualBoardsFragment) callerInstance).setAdapterViaSearch(
                                new ArrayList<StationEntity>(), getErrorMsg());
                        break;
                    default:
                        Spanned progressDialogMsg = Html.fromHtml(getErrorMsg());
                        ActivityUtils.showNoInfoAlertToast(context, progressDialogMsg);
                        break;
                }

                break;
            // In case of single result (only one station found)
            case SINGLE_RESULT:
                VirtualBoardsStationEntity vbTimeStation = (VirtualBoardsStationEntity) stations.get(0);

                // Add the search into the history
                Utils.addStationInHistory(context, vbTimeStation);

                switch (htmlRequestCode) {
                    case REFRESH:
                        ((VirtualBoardsTime) callerInstance)
                                .refreshVirtualBoardsTimeFragment(vbTimeStation, null);
                        break;
                    case MULTIPLE_RESULTS:
                        ArrayList<StationEntity> stationsList = new ArrayList<>();
                        stationsList.add(vbTimeStation);
                        ((VirtualBoardsFragment) callerInstance).setAdapterViaSearch(
                                stationsList, null);

                        // If removes the break will directly open the VirtualBoards,
                        // because only one station is found
                        break;
                    default:

                        // Start the VirtualBoards activity
                        Intent vbTimeIntent;
                        if (globalContext.isPhoneDevice()) {
                            vbTimeIntent = new Intent(context, VirtualBoardsTime.class);
                        } else {
                            vbTimeIntent = new Intent(context,
                                    VirtualBoardsTimeDialog.class);
                        }
                        vbTimeIntent.putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION,
                                vbTimeStation);
                        vbTimeIntent.putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_VEHICLE,
                                vehicle);
                        context.startActivity(vbTimeIntent);

                        break;
                }

                break;
            // In case of multiple result (more than one station found)
            default:
                HashMap<String, StationEntity> stationsMap = new LinkedHashMap<>();
                for (StationEntity stationEntity : stations) {
                    stationsMap.put(stationEntity.getFormattedNumber(), stationEntity);
                }

                // Not implemented for now, as it is slow operation
                // Utils.addListOfStationsInHistory(context, stationsMap);

                switch (htmlRequestCode) {
                    case REFRESH:
                    case SINGLE_RESULT:
                        station = stationsMap.get(station.getFormattedNumber());
                        getSumcInformation();

                        break;
                    case FAVOURITES:
                        station = stationsMap.get(station.getFormattedNumber());
                        updateFavouritesStation(station);
                        getSumcInformation();

                        break;
                    default:
                        ArrayList<StationEntity> stationsList = new ArrayList<>(stationsMap.values());
                        ((VirtualBoardsFragment) callerInstance).setAdapterViaSearch(stationsList, null);

                        break;
                }

                break;
        }

    }

    /**
     * Get the toast message according to the htmlRequestCode
     *
     * @param msg the unformatted message from strings
     * @return the formatted message
     */
    private Spanned getToastMsg(String msg) {

        String name = station != null ? station.getName() : Constants.GLOBAL_PARAM_XXX;
        String number = station != null ? station.getNumber() : Constants.GLOBAL_PARAM_XXX;

        Spanned progressDialogMsg;
        switch (htmlRequestCode) {
            case MULTIPLE_RESULTS:
                progressDialogMsg = Html.fromHtml(
                        String.format(msg, TextUtils.htmlEncode(number)));
                break;
            default:
                progressDialogMsg = Html.fromHtml(
                        String.format(msg, String.format("%s (%s)",
                                Utils.getHtmlStationName(name), number)));
                break;
        }

        return progressDialogMsg;
    }

    /**
     * Form the error message. It is not Spanned type as it can't be added as
     * Bundle object.
     *
     * @return the formatted message
     */
    private String getErrorMsg() {
        String errorDialogMsg;

        switch (htmlResultCode) {
            case CAPTCHA_NEEDED:
                errorDialogMsg = context.getString(R.string.app_captcha_error);
                break;
            case NO_INFORMATION:
                switch (htmlRequestCode) {
                    case MULTIPLE_RESULTS:
                        // The search is only in the stops of the application
                        errorDialogMsg = context.getString(R.string.cs_list_item_empty_list);
                        break;
                    default:
                        // The site had information for this number before the refresh, except if
                        // the arrivals widget opened the station without its vehicles
                        boolean isStationNumberChanged = isStationMissing
                                && (htmlRequestCode != HtmlRequestCodesEnum.REFRESH
                                || context.getIntent().hasExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_LOAD));
                        errorDialogMsg = String.format(
                                context.getString(isStationNumberChanged
                                        ? R.string.app_station_number_changed : R.string.app_info_error),
                                String.format("%s (%s)",
                                        Utils.getHtmlStationName(station.getName()),
                                        station.getNumber()));
                        break;
                }

                break;
            default:
                errorDialogMsg = context.getString(
                        htmlRequestCode == HtmlRequestCodesEnum.MULTIPLE_RESULTS ? R.string.app_database_error
                                : isSiteError ? R.string.app_site_error : R.string.app_internet_error);
                break;
        }

        return errorDialogMsg;
    }

    /**
     * Create a progress dialog if needed (if the instance of this class is
     * created by the REFRESH - no progress dialog needed)
     *
     * @param msg the progress dialog message
     * @return the progress dialog
     */
    private ProgressDialog createProgressDialog(Spanned msg) {
        ProgressDialog progressDialog;

        switch (htmlRequestCode) {
            case REFRESH:
                progressDialog = null;
                break;
            default:
                progressDialog = new ProgressDialog(context);
                progressDialog.setMessage(msg);
                break;
        }

        return progressDialog;
    }

    /**
     * Update the station in the favourites database
     *
     * @param stationToUpdate the new station (fulfilled with all information)
     */
    private void updateFavouritesStation(StationEntity stationToUpdate) {
        favouriteDatasource.open();
        favouriteDatasource.updateStation(stationToUpdate);
        favouriteDatasource.close();
    }

    /**
     * Read the arrivals from the site (it is also used by the arrivals widget)
     *
     * @return the station with its vehicles
     * @throws Exception if there is no good answer from the site
     */
    public static VirtualBoardsStationEntity readArrivals(Context context, StationEntity station,
                                                          VehicleEntity vehicle) throws Exception {
        String jsonResult = Utils.readVirtualBoardsUrl(station);

        // The site can send an empty list in place of an empty object
        if ("[]".equals(jsonResult.trim())) {
            jsonResult = "{}";
        }

        StationEntity vbTimeStation = new ProcessVirtualBoardsApi(
                context, station, vehicle, jsonResult).getStationVehiclesFromJson();
        if (vbTimeStation == null) {
            throw new IOException("The answer of the site can't be read");
        }

        return (VirtualBoardsStationEntity) vbTimeStation;
    }

    /**
     * Creating a request to the SUMC server to see if any CAPTCHA is required
     * to be entered as a security measure
     *
     * @author Zdravko Nestorov
     * @version 1.0
     */
    @SuppressLint("StaticFieldLeak")
    private class RetrieveSumcInformation extends AsyncTask<Void, Void, List<StationEntity>> {

        private final ProgressDialog progressDialog;

        RetrieveSumcInformation(ProgressDialog progressDialog) {
            this.progressDialog = progressDialog;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            createLoadingView();
        }

        @Override
        protected List<StationEntity> doInBackground(Void... params) {

            List<StationEntity> stations = new ArrayList<>();

            try {

                // Check if we are looking for a single result or multiple result, because
                // in case of more than one result (multiple results), we will look in the
                // the database for the stations
                if (htmlRequestCode != HtmlRequestCodesEnum.MULTIPLE_RESULTS) {

                    VirtualBoardsStationEntity vbTimeStation = retrieveArrivals();

                    // Check if there are any vehicles for this station
                    if (vbTimeStation.getVehiclesList().isEmpty()) {
                        htmlResultCode = HtmlResultCodesEnum.NO_INFORMATION;
                    } else {
                        stations.add(vbTimeStation);
                        htmlResultCode = HtmlResultCodesEnum.SINGLE_RESULT;
                    }

                } else {
                    stationsDatasource.open();
                    stations.addAll(stationsDatasource.getStationsViaSearch(station.getNumber()));
                    stationsDatasource.close();

                    // Check what should be the return code, depending on the stations list size
                    if (stations.isEmpty()) {
                        htmlResultCode = HtmlResultCodesEnum.NO_INFORMATION;
                    } else if (stations.size() == 1) {
                        htmlResultCode = HtmlResultCodesEnum.SINGLE_RESULT;
                    } else {
                        htmlResultCode = HtmlResultCodesEnum.MULTIPLE_RESULTS;
                    }
                }

            } catch (Exception e) {
                htmlResultCode = HtmlResultCodesEnum.NO_INTERNET;
                isSiteError = !(e instanceof UnknownHostException)
                        && Utils.haveNetworkConnection(context);
            }

            return stations;
        }

        /**
         * Retrieve the arrivals from the site. The site refuses old cookies, so after an error
         * take new ones and try once more
         *
         * @return the station with its vehicles
         * @throws Exception if there is no good answer from the site
         */
        private VirtualBoardsStationEntity retrieveArrivals() throws Exception {
            try {
                return readArrivals(context, station, vehicle);
            } catch (Exception e) {
                SkgtCookiesCacheUtils.clearCookiesCache();

                // Do not make the user wait twice for a site that does not answer
                if (isCancelled() || e instanceof SocketTimeoutException) {
                    throw e;
                }

                return readArrivals(context, station, vehicle);
            }
        }

        @Override
        protected void onPostExecute(List<StationEntity> stations) {
            super.onPostExecute(stations);

            processJsonResult(stations);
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

            try {
                if (progressDialog != null) {
                    progressDialog.setIndeterminate(true);
                    progressDialog.setCancelable(true);
                    progressDialog
                            .setOnCancelListener(new DialogInterface.OnCancelListener() {
                                public void onCancel(DialogInterface dialog) {
                                    cancel(true);
                                    if (htmlRequestCode == HtmlRequestCodesEnum.MULTIPLE_RESULTS) {
                                        ((VirtualBoardsFragment) callerInstance).onSearchCancelled();
                                    }
                                }
                            });
                    progressDialog.show();
                }
            } catch (Exception e) {
                /*
                 * Fixing a strange error that is happening sometimes when the
                 * dialog is created. I guess sometimes activity gets finished
                 * before the dialog successfully shows.
                 *
                 * android.view.WindowManager$BadTokenException: Unable to add window
                 * -- token android.os.BinderProxy@433e17f8 is not valid; is your activity running?
                 */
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
                 * java.lang.IllegalArgumentException: View not attached to
                 * window manager
                 */
            }

            ActivityUtils.unlockScreenOrientation(context);
        }

    }

}