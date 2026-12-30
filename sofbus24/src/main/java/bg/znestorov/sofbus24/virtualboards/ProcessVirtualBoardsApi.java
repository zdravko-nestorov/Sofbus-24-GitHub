package bg.znestorov.sofbus24.virtualboards;

import static bg.znestorov.sofbus24.utils.Constants.VB_STATION_DETAILS_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_AIR_CONDITIONING_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_BICYCLE_MOUNT_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_DOUBLEDECKER_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_EXT_ID_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_NAME_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_ROUTE_LAST_STOP_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_ROUTE_NAME_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_TIME_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_TYPE_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_WHEELCHAIR_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_VEHICLE_WIFI_API;
import static bg.znestorov.sofbus24.utils.Utils.getAsJsonBoolean;
import static bg.znestorov.sofbus24.utils.Utils.getAsJsonString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.format.DateFormat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Process the html result, retrieved from the SKGT site in an appropriate
 * object according to the activity called it
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressLint("DefaultLocale")
class ProcessVirtualBoardsApi {

    private Context context;
    private StationEntity station;
    private VehicleEntity vehicle;
    private StationsDataSource stationsDataSource;
    private VehiclesDataSource vehicleDatasource;
    private String jsonResult;
    private final Date currentDate;
    private final String language;

    ProcessVirtualBoardsApi(Context context, StationEntity station, VehicleEntity vehicle, String jsonResult) {
        this.context = context;
        this.station = station;
        this.vehicle = vehicle;
        this.stationsDataSource = new StationsDataSource(context);
        this.vehicleDatasource = new VehiclesDataSource(context);
        this.jsonResult = jsonResult;
        this.currentDate = new Date();
        this.language = LanguageChange.getUserLocale(context);
    }

    StationEntity getStationVehiclesFromJson() {

        JsonObject stationVehiclesJsonObject;
        try {
            stationVehiclesJsonObject = new JsonParser().parse(jsonResult).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }

        // Init the list of vehicles for this station
        ArrayList<VehicleEntity> stationVehicles = getStationVehicles(stationVehiclesJsonObject);
        if (stationVehicles.isEmpty() && stationVehiclesJsonObject.size() > 0) {
            // It is not a list of vehicles, for example an error of the site
            return null;
        }
        Collections.sort(stationVehicles);

        // Form the VirtualBoardsStationEntity using all data from the SKGT site
        return new VirtualBoardsStationEntity(station, currentDate, currentDate, stationVehicles);
    }

    /**
     * Create a list with all Vehicles that passes through this Station
     *
     * @param stationVehiclesJsonObject {@link JsonObject} with the station and vehicles information
     * @return a list of the passing vehicles through this station
     */
    private ArrayList<VehicleEntity> getStationVehicles(JsonObject stationVehiclesJsonObject) {

        ArrayList<VehicleEntity> stationVehicles = new ArrayList<>();

        for (String vehicleExtId : stationVehiclesJsonObject.keySet()) {
            try {
                // Get the vehicle from the DB/SKGT
                JsonObject vehicleJsonObject = stationVehiclesJsonObject.getAsJsonObject(vehicleExtId);
                VehicleEntity vehicle = getVehicle(vehicleJsonObject);

                // Check if we want to retrieve the information in real time for all vehicles or just
                // for a selected one (the previous section "Schedule" now will be used to retrieve
                // information about the times of arrival for a selected vehicle)
                // NOT NEEDED as it gives misleading information
                // if (this.vehicle == null || this.vehicle.getNumber().equals(vehicle.getNumber())) {
                // Add the vehicle details
                setVehicleInfo(vehicle, vehicleJsonObject);
                stationVehicles.add(vehicle);
                // }
            } catch (Exception e) {
                // The data of this vehicle can't be read, so show only the others
            }
        }

        return stationVehicles;
    }

    /**
     * Get a {@link VehicleEntity} object from the database (if exists) using the JSON result
     * from SKGT site. If the object is not available, create a temporary one with the data
     * retrieved from the SKGT request
     *
     * @param vehicleJsonObject JSON object containing the station vehicles passing
     *                          through this station
     * @return a {@link VehicleEntity} object from the DB/SKGT for the current request
     */
    private VehicleEntity getVehicle(JsonObject vehicleJsonObject) {

        // Get the Vehicle name from the current request in the appropriate language
        String name = getAsJsonString(vehicleJsonObject, VB_VEHICLE_NAME_API);

        // Get the Vehicle direction from the current request in the appropriate language
        String direction = getAsJsonString(vehicleJsonObject, VB_VEHICLE_ROUTE_NAME_API);
        String lastStopExtId = getAsJsonString(vehicleJsonObject, VB_VEHICLE_ROUTE_LAST_STOP_API);

        // Retrieve the correct direction name
        stationsDataSource.open();
        StationEntity dbStation = stationsDataSource.getStationViaExtId(lastStopExtId);
        String originalDirection = dbStation != null ? "⮕ " + dbStation.getOriginalName() : direction;
        direction = dbStation != null ? "⮕ " + dbStation.getName() : direction;
        stationsDataSource.close();

        if (!"bg".equals(language)) {
            direction = TranslatorCyrillicToLatin.translate(context, direction);
        }

        // Form the vehicle type
        VehicleTypeEnum type;
        try {
            type = VehicleTypeEnum.getVehicleType(
                    getAsJsonString(vehicleJsonObject, VB_VEHICLE_TYPE_API),
                    getAsJsonString(vehicleJsonObject, VB_VEHICLE_EXT_ID_API));
        } catch (Exception e) {
            type = null;
        }

        // Show a vehicle of an unknown type as a bus
        if (type == null) {
            type = VehicleTypeEnum.BUS;
        }

        // Retrieve the vehicle object from the DB. The search finds also the vehicles that only
        // contain this number, so take the one with exactly the same number
        VehicleEntity vehicle = null;
        for (VehicleEntity dbVehicle : getDbVehicles(name, type)) {
            if (name.equalsIgnoreCase(dbVehicle.getNumber())) {
                vehicle = dbVehicle;
                break;
            }
        }

        // In case the vehicle is not in the database, create a temporary one
        if (vehicle == null) {
            vehicle = new VehicleEntity(name, type, direction);
        }

        vehicle.setDirection(direction);
        vehicle.setOriginalDirection(originalDirection);
        vehicle.setLastStation(dbStation != null ? dbStation.getNumber() : null);
        return vehicle;
    }

    /**
     * Get the vehicles from the database, which contain the given text.
     *
     * @param name vehicle number
     * @param type vehicle {@link VehicleTypeEnum}
     * @return the found vehicles from the database
     */
    private List<VehicleEntity> getDbVehicles(String name, VehicleTypeEnum type) {
        // Open the vehicles database
        vehicleDatasource.open();

        // Try to retrieve the current vehicle, based on the API data
        List<VehicleEntity> vehicles = vehicleDatasource.getVehiclesViaSearch(type, name);

        // Close the vehicles database
        vehicleDatasource.close();
        return vehicles;
    }

    /**
     * Set the passed {@link VehicleEntity} all the information from the current station -
     * when it will arrive, along with some additional one as hasWifi, hasWheelChair etc.
     *
     * @param vehicle           current {@link VehicleEntity} that pass through the station with
     *                          all information
     * @param vehicleJsonObject JSON object containing the station vehicles passing
     *                          through this station
     */
    private void setVehicleInfo(VehicleEntity vehicle, JsonObject vehicleJsonObject) {

        // Form the vehicle arrival parameters
        ArrayList<String> arrivalTimes = new ArrayList<>();
        ArrayList<Boolean> isWheelchairAccessible = new ArrayList<>();
        ArrayList<Boolean> hasAirConditioning = new ArrayList<>();
        ArrayList<Boolean> hasBicycleMount = new ArrayList<>();
        ArrayList<Boolean> isDoubledecker = new ArrayList<>();
        ArrayList<Boolean> hasWifi = new ArrayList<>();

        // Get the times of arrival
        JsonArray vehicleDetailsJsonArray = vehicleJsonObject.getAsJsonArray(VB_STATION_DETAILS_API);
        for (JsonElement vehicleDetailsJsonElement : vehicleDetailsJsonArray) {

            JsonObject vehicleDetailsJsonObject = vehicleDetailsJsonElement.getAsJsonObject();

            // Fill the vehicle information only if the arrival time is after the current hour
            String arrivalTime = formatArrivalTime(getAsJsonString(vehicleDetailsJsonObject, VB_VEHICLE_TIME_API));
            if (!Utils.isEmpty(arrivalTime)) {
                arrivalTimes.add(arrivalTime);
                hasAirConditioning.add(getAsJsonBoolean(vehicleDetailsJsonObject, VB_VEHICLE_AIR_CONDITIONING_API));
                isWheelchairAccessible.add(getAsJsonBoolean(vehicleDetailsJsonObject, VB_VEHICLE_WHEELCHAIR_API));
                hasBicycleMount.add(getAsJsonBoolean(vehicleDetailsJsonObject, VB_VEHICLE_BICYCLE_MOUNT_API));
                isDoubledecker.add(getAsJsonBoolean(vehicleDetailsJsonObject, VB_VEHICLE_DOUBLEDECKER_API));
                hasWifi.add(getAsJsonBoolean(vehicleDetailsJsonObject, VB_VEHICLE_WIFI_API));
            }
        }

        // Add al fields to the Vehicle object
        vehicle.setArrivalTimes(arrivalTimes);
        vehicle.setIsWheelchairAccessible(isWheelchairAccessible);
        vehicle.setHasAirConditioning(hasAirConditioning);
        vehicle.setHasBicycleMount(hasBicycleMount);
        vehicle.setIsDoubledecker(isDoubledecker);
        vehicle.setHasWifi(hasWifi);
    }

    /**
     * Form the arrival time by checking each time of arrival if it is after the current
     * hour and removing the last part (seconds in the arrival time)
     *
     * @param arrivalTimeInterval the interval in minutes when the vehicle will arrive
     * @return the arrival time if it is after the current hour
     */
    private String formatArrivalTime(String arrivalTimeInterval) {
        if (!Utils.isInteger(arrivalTimeInterval)) {
            return null;
        }

        // A vehicle that is late or that comes after a day is not shown
        int minutes = Integer.parseInt(arrivalTimeInterval);
        if (minutes < 0 || minutes >= 23 * 60) {
            return null;
        }

        Calendar calendar = Calendar.getInstance();
        calendar.setTime(currentDate);
        calendar.add(Calendar.MINUTE, minutes);
        return DateFormat.format("kk:mm", calendar.getTime()).toString();
    }

}