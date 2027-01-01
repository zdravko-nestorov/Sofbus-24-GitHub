package bg.znestorov.sofbus24.databases;

import static bg.znestorov.sofbus24.entity.VehicleTypeEnum.getStationTypeByVehicleType;

import android.app.Activity;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;

import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;

/**
 * Vehicles data source class, responsible for all interactions with the
 * vehicles database
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class DroidTransDataSource {

    private final Activity context;
    private final String language;
    private final Sofbus24SQLite dbHelper;
    // Columns of the VEHI Table
    private final String[] vehiColumns = {
            Sofbus24SQLite.COLUMN_PK_VEHI_ID,
            Sofbus24SQLite.COLUMN_VEHI_NUMBER,
            Sofbus24SQLite.COLUMN_VEHI_TYPE,
            Sofbus24SQLite.COLUMN_VEHI_DIRECTION,
            Sofbus24SQLite.COLUMN_VEHI_SKGT_LINE_ID,
            Sofbus24SQLite.COLUMN_VEHI_SKGT_NAME,
            Sofbus24SQLite.COLUMN_VEHI_SKGT_EXT_ID,
            Sofbus24SQLite.COLUMN_VEHI_SKGT_TYPE};
    // Database fields
    private SQLiteDatabase database;

    public DroidTransDataSource(Activity context) {
        this.context = context;
        dbHelper = new Sofbus24SQLite(context);
        language = LanguageChange.getUserLocale(context);
    }

    public void open() throws SQLException {
        database = Sofbus24DatabaseUtils.openDb(dbHelper, database);
    }

    public void close() {
        Sofbus24DatabaseUtils.closeDb(dbHelper, database);
    }

    /**
     * Get a list with all vehicle types from the DB
     *
     * @return a list of vehicles type
     */
    public ArrayList<VehicleTypeEnum> getVehicleTypes() {

        ArrayList<VehicleTypeEnum> vehicleTypes = new ArrayList<VehicleTypeEnum>();

        boolean isDistinct = true;
        String[] vehicleColumns = new String[]{vehiColumns[2]};

        // Selecting the row that contains the vehicle data
        try (Cursor cursor = database.query(isDistinct,
                Sofbus24SQLite.TABLE_SOF_VEHI, vehicleColumns, null, null,
                null, null, null, null)) {

            cursor.moveToFirst();
            while (!cursor.isAfterLast()) {
                try {
                    VehicleTypeEnum vehicleType = cursorToVehicleType(cursor);
                    vehicleTypes.add(vehicleType);

                    cursor.moveToNext();
                } catch (Exception e) {
                    break;
                }
            }

            // Reorder the vehicle types in the list
            if (vehicleTypes.size() >= 4) {
                vehicleTypes.clear();
                vehicleTypes.add(VehicleTypeEnum.BUS);
                vehicleTypes.add(VehicleTypeEnum.TROLLEY);
                vehicleTypes.add(VehicleTypeEnum.TRAM);
                vehicleTypes.add(VehicleTypeEnum.METRO);
            }
            return vehicleTypes;

        } catch (Exception e) {
            return vehicleTypes;
        }
    }

    /**
     * Getting the vehicle type from the cursor object
     *
     * @param cursor the input cursor for interacting with the DB
     * @return the vehicle type on the current row
     */
    private VehicleTypeEnum cursorToVehicleType(Cursor cursor) {

        VehicleTypeEnum vehicleType = VehicleTypeEnum.valueOf(cursor
                .getString(0));
        if (vehicleType == VehicleTypeEnum.METRO
                || vehicleType == VehicleTypeEnum.METRO1
                || vehicleType == VehicleTypeEnum.METRO2
                || vehicleType == VehicleTypeEnum.METRO3
                || vehicleType == VehicleTypeEnum.METRO4) {
            vehicleType = VehicleTypeEnum.METRO;
        }

        return vehicleType;
    }

    /**
     * Get the vehicle numbers for the selected type
     *
     * @param vehicleType the chosen vehicle type
     * @return the vehicle numbers by type
     */
    public ArrayList<String> getVehicleNumbers(VehicleTypeEnum vehicleType) {

        ArrayList<String> vehiclesNumbers = new ArrayList<String>();

        String[] vehicleColumns = new String[]{vehiColumns[1]};

        String selection;
        String[] selectionArgs;
        switch (vehicleType) {
            case METRO:
            case METRO1:
            case METRO2:
            case METRO3:
            case METRO4:
                selection = Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ?";
                selectionArgs = new String[]{
                        String.valueOf(VehicleTypeEnum.METRO),
                        String.valueOf(VehicleTypeEnum.METRO1),
                        String.valueOf(VehicleTypeEnum.METRO2),
                        String.valueOf(VehicleTypeEnum.METRO3),
                        String.valueOf(VehicleTypeEnum.METRO4)};
                break;
            default:
                selection = Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ?";
                selectionArgs = new String[]{String.valueOf(vehicleType)};
                break;
        }

        // Selecting the row that contains the vehicle data
        try (Cursor cursor = database.query(Sofbus24SQLite.TABLE_SOF_VEHI,
                vehicleColumns, selection, selectionArgs, null, null, null)) {

            cursor.moveToFirst();
            while (!cursor.isAfterLast()) {
                String vehicleNumber = cursor.getString(0);
                vehiclesNumbers.add(vehicleNumber);

                cursor.moveToNext();
            }
            return vehiclesNumbers;

        } catch (Exception e) {
            return vehiclesNumbers;
        }
    }

    /**
     * Get the vehicle number position for the selected type (retrieve the
     * position in the WheelView)
     *
     * @param vehicleType           the chosen vehicle type
     * @param searchedVehicleNumber the searched vehicle number
     * @return the vehicle number position by type
     */
    public int getVehicleNumbersPosition(VehicleTypeEnum vehicleType,
                                         String searchedVehicleNumber) {

        int vehiclePosition = 0;

        String[] vehicleColumns = new String[]{vehiColumns[1]};

        String selection;
        String[] selectionArgs;
        switch (vehicleType) {
            case METRO:
            case METRO1:
            case METRO2:
            case METRO3:
            case METRO4:
                selection = Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ?";
                selectionArgs = new String[]{
                        String.valueOf(VehicleTypeEnum.METRO),
                        String.valueOf(VehicleTypeEnum.METRO1),
                        String.valueOf(VehicleTypeEnum.METRO2),
                        String.valueOf(VehicleTypeEnum.METRO3),
                        String.valueOf(VehicleTypeEnum.METRO4)};
                break;
            default:
                selection = Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ?";
                selectionArgs = new String[]{String.valueOf(vehicleType)};
                break;
        }

        // Selecting the row that contains the vehicle data
        try (Cursor cursor = database.query(Sofbus24SQLite.TABLE_SOF_VEHI,
                vehicleColumns, selection, selectionArgs, null, null, null)) {

            cursor.moveToFirst();
            while (!cursor.isAfterLast()) {

                String dbVehicleNumber = cursor.getString(0);
                if (dbVehicleNumber.equals(searchedVehicleNumber)) {
                    break;
                }

                vehiclePosition++;
                cursor.moveToNext();
            }
            return vehiclePosition;

        } catch (Exception e) {
            return vehiclePosition;
        }
    }

    /**
     * Get the numbers of the different routes of a vehicle. A route is skipped when another one has all
     * of its stations in the same order, or the same stations with only some of them in another order.
     *
     * @param vehicleType   the type of the vehicle
     * @param vehicleNumber the number of the vehicle
     * @return the numbers of the routes (each one is shown in its own tab)
     */
    public ArrayList<Integer> getVehicleRoutes(VehicleTypeEnum vehicleType,
                                               String vehicleNumber) {

        // Get the stations of each route
        LinkedHashMap<Integer, ArrayList<String>> allRoutes = new LinkedHashMap<Integer, ArrayList<String>>();
        String query = " SELECT SOF_VEST.VEST_DIRECTION, SOF_VEST.FK_VEST_STAT_ID "
                + " FROM SOF_VEST "
                + " JOIN SOF_VEHI ON SOF_VEHI.PK_VEHI_ID = SOF_VEST.FK_VEST_VEHI_ID "
                + " WHERE SOF_VEHI.VEHI_NUMBER = ? AND SOF_VEHI.VEHI_TYPE LIKE ? "
                + " ORDER BY SOF_VEST.VEST_DIRECTION, SOF_VEST.PK_VEST_ID ";
        try (Cursor cursor = database.rawQuery(query, new String[]{vehicleNumber, "%" + vehicleType + "%"})) {
            while (cursor.moveToNext()) {
                ArrayList<String> stations = allRoutes.get(cursor.getInt(0));
                if (stations == null) {
                    stations = new ArrayList<String>();
                    allRoutes.put(cursor.getInt(0), stations);
                }
                stations.add(cursor.getString(1));
            }
        } catch (Exception e) {
            return new ArrayList<Integer>();
        }

        ArrayList<Integer> routes = new ArrayList<Integer>();
        for (Integer route : allRoutes.keySet()) {
            boolean isShown = false;
            for (Integer shownRoute : routes) {
                isShown |= isPartOfRoute(allRoutes.get(route), allRoutes.get(shownRoute));
            }

            if (!isShown) {
                // The longer route takes the place of the shorter ones
                int position = routes.size();
                for (int i = routes.size() - 1; i >= 0; i--) {
                    if (isPartOfRoute(allRoutes.get(routes.get(i)), allRoutes.get(route))) {
                        routes.remove(i);
                        position = i;
                    }
                }
                routes.add(position, route);
            }
        }

        return routes;
    }

    /**
     * Check if all stations of a route are in another one, in the same order. The city sometimes gives a
     * route twice and only changes the places of two stations between its ends, so this is the same route
     * too. The two directions of the metro have the same stations, but other ends
     *
     * @param stations      the stations of the route
     * @param otherStations the stations of the other route
     * @return if the route is a part of the other one
     */
    private boolean isPartOfRoute(ArrayList<String> stations, ArrayList<String> otherStations) {
        int position = 0;
        for (String otherStation : otherStations) {
            if (position < stations.size() && stations.get(position).equals(otherStation)) {
                position++;
            }
        }

        return position == stations.size()
                || stations.size() == otherStations.size()
                && stations.get(0).equals(otherStations.get(0))
                && stations.get(stations.size() - 1).equals(otherStations.get(stations.size() - 1))
                && new HashSet<String>(stations).equals(new HashSet<String>(otherStations));
    }

    /**
     * Get the directions according a vehicle type and vehicle number (one for each route from
     * {@link #getVehicleRoutes(VehicleTypeEnum, String)})
     *
     * @param vehicleType   the type of the vehicle
     * @param vehicleNumber the number of the vehicle
     * @return the directions of the vehicle
     */
    public ArrayList<String> getVehicleDirections(VehicleTypeEnum vehicleType,
                                                  String vehicleNumber) {

        ArrayList<String> vehiclesDirections = new ArrayList<String>();

        String[] vehicleColumns = new String[]{vehiColumns[3]};

        String selection;
        String[] selectionArgs;
        switch (vehicleType) {
            case METRO:
            case METRO1:
            case METRO2:
            case METRO3:
            case METRO4:
                selection = "(" + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? OR "
                        + Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ?) AND "
                        + Sofbus24SQLite.COLUMN_VEHI_NUMBER + " = ?";
                selectionArgs = new String[]{
                        String.valueOf(VehicleTypeEnum.METRO),
                        String.valueOf(VehicleTypeEnum.METRO1),
                        String.valueOf(VehicleTypeEnum.METRO2),
                        String.valueOf(VehicleTypeEnum.METRO3),
                        String.valueOf(VehicleTypeEnum.METRO4),
                        vehicleNumber};
                break;
            default:
                selection = Sofbus24SQLite.COLUMN_VEHI_TYPE + " = ? AND "
                        + Sofbus24SQLite.COLUMN_VEHI_NUMBER + " = ?";
                selectionArgs = new String[]{String.valueOf(vehicleType),
                        vehicleNumber};
                break;
        }

        // Selecting the row that contains the vehicle data
        try (Cursor cursor = database.query(Sofbus24SQLite.TABLE_SOF_VEHI,
                vehicleColumns, selection, selectionArgs, null, null, null)) {

            if (cursor.getCount() > 0) {
                cursor.moveToFirst();

                String vehicleDirection = formatDirection(cursor.getString(0));

                ArrayList<Integer> routes = getVehicleRoutes(vehicleType, vehicleNumber);
                for (Integer route : routes) {
                    vehiclesDirections.add((route == 1 ? vehicleDirection
                            : getRouteName(vehicleType, vehicleNumber, route)).replaceAll(" +", " "));
                }

                if (new HashSet<String>(vehiclesDirections).size() < vehiclesDirections.size()) {
                    addFirstStations(vehicleType, vehicleNumber, routes, vehiclesDirections);
                }
            }
            return vehiclesDirections;

        } catch (Exception e) {
            return vehiclesDirections;
        }
    }

    /**
     * Put the number of the first station before the directions with the same name. When it is also
     * the same, put the count of the stations after them
     *
     * @param vehicleType   the type of the vehicle
     * @param vehicleNumber the number of the vehicle
     * @param routes        the numbers of the routes
     * @param directions    the names of the same routes
     */
    private void addFirstStations(VehicleTypeEnum vehicleType, String vehicleNumber,
                                  ArrayList<Integer> routes, ArrayList<String> directions) {
        ArrayList<String> names = new ArrayList<String>(directions);
        ArrayList<String> namesWithNumber = new ArrayList<String>();
        ArrayList<String> namesWithCount = new ArrayList<String>();
        for (int i = 0; i < routes.size(); i++) {
            ArrayList<StationEntity> stations = getVehicleStations(vehicleType, vehicleNumber, routes.get(i));
            namesWithNumber.add(stations.get(0).getNumber() + " " + names.get(i));
            namesWithCount.add(names.get(i) + " (" + context.getResources().getQuantityString(
                    R.plurals.pt_direction_stations, stations.size(), stations.size()) + ")");
        }

        for (int i = 0; i < routes.size(); i++) {
            if (Collections.frequency(names, names.get(i)) == 1) {
                continue;
            }

            if (Collections.frequency(namesWithNumber, namesWithNumber.get(i)) == 1) {
                directions.set(i, namesWithNumber.get(i));
            } else if (Collections.frequency(namesWithCount, namesWithCount.get(i)) == 1) {
                directions.set(i, namesWithCount.get(i));
            }
        }
    }

    /**
     * Get the name of a route, which is not the main one. The names of the stations can contain the
     * separator (" - "), so the name of the main route can't be just turned around
     *
     * @param vehicleType   the type of the vehicle
     * @param vehicleNumber the number of the vehicle
     * @param route         the number of the route
     * @return the name of the route
     */
    private String getRouteName(VehicleTypeEnum vehicleType, String vehicleNumber, Integer route) {
        String query = " SELECT SOF_VEST.VEST_SKGT_NAME FROM SOF_VEST "
                + " JOIN SOF_VEHI ON SOF_VEHI.PK_VEHI_ID = SOF_VEST.FK_VEST_VEHI_ID "
                + " WHERE SOF_VEHI.VEHI_NUMBER = ? AND SOF_VEHI.VEHI_TYPE LIKE ? AND SOF_VEST.VEST_DIRECTION = " + route;
        try (Cursor cursor = database.rawQuery(query, new String[]{vehicleNumber, "%" + vehicleType + "%"})) {
            cursor.moveToFirst();
            return formatDirection(cursor.getString(0));
        }
    }

    /**
     * Write a direction in capital letters, and in Latin when the language is different from BG
     *
     * @param direction the direction from the database
     * @return the direction for the user
     */
    private String formatDirection(String direction) {
        direction = direction.toUpperCase(new Locale(LanguageChange.getUserLocale(context)));
        if (!"bg".equals(language)) {
            direction = TranslatorCyrillicToLatin.translate(context, direction);
        }

        return direction;
    }

    /**
     * Get the direction for the desired vehicle based on the current route identifier
     *
     * @param vehicleRoute  the desired route
     * @return the correct direction for this vehicle
     */
    public String getVehicleDirectionViaVehicleRoute(String vehicleRoute) {

        String vehicleDirection = null;

        StringBuilder query = new StringBuilder();
        query.append(" SELECT SOF_VEST.VEST_SKGT_NAME	                           	\n");
        query.append(" FROM SOF_VEST								    			\n");
        query.append(" WHERE SOF_VEST.VEST_SKGT_ROUTE_ID = ?   					\n");

        // Selecting the row that contains the vehicles direction
        try (Cursor cursor = database.rawQuery(query.toString(), new String[]{vehicleRoute})) {

            if (cursor.getCount() > 0) {
                cursor.moveToFirst();
                vehicleDirection = cursor.getString(0);
            }
            return vehicleDirection;

        } catch (Exception e) {
            return vehicleDirection;
        }
    }

    /**
     * Get the stations for the current vehicle in the desired location
     * <br/><br/>
     * <b>[Exception - GooglePlay]</b> Caused by: android.database.sqlite.SQLiteDatabaseCorruptException:
     * database disk image is malformed (code 11);
     * <br/>
     * <b>[Answer - StackOverflow]</b> This seems to be all 'low-level' issues. Its not something I can do from the code. This means that
     * something or someone (app killer) my be killing my app at some point so then the db is corrupted;
     *
     * @param vehicleType      the vehicle type
     * @param vehicleNumber    the vehicle number
     * @param vehicleDirection the desired location
     * @return a list with all stations for the vehicle
     */
    public ArrayList<StationEntity> getVehicleStations(
            VehicleTypeEnum vehicleType, String vehicleNumber,
            Integer vehicleDirection) {

        ArrayList<StationEntity> vehicleStations = new ArrayList<StationEntity>();

        StringBuilder query = new StringBuilder();
        query.append(" SELECT SOF_STAT.STAT_NUMBER, SOF_STAT.STAT_NAME, SOF_STAT.STAT_LATITUDE, SOF_STAT.STAT_LONGITUDE		\n");
        query.append(" FROM SOF_STAT																						\n");
        query.append(" 		JOIN SOF_VEST																					\n");
        query.append(" 			ON SOF_VEST.FK_VEST_STAT_ID = SOF_STAT.PK_STAT_ID											\n");
        query.append(" 			AND SOF_VEST.VEST_DIRECTION = " + vehicleDirection
                + "																											\n");
        query.append(" 		JOIN SOF_VEHI																					\n");
        query.append(" 			ON SOF_VEHI.PK_VEHI_ID = SOF_VEST.FK_VEST_VEHI_ID											\n");
        query.append(" 			AND SOF_VEHI.VEHI_NUMBER LIKE ?																\n");
        query.append(" 			AND SOF_VEHI.VEHI_TYPE LIKE ?																	\n");
        query.append(" AND SOF_STAT.STAT_TYPE LIKE ?																		\n");
        query.append(" ORDER BY SOF_VEST.PK_VEST_ID																			\n");

        // Selecting the row that contains the stations data
        try (Cursor cursor = database.rawQuery(query.toString(), new String[]{vehicleNumber,
                "%" + vehicleType + "%", "%" + getStationTypeByVehicleType(vehicleType) + "%"})) {

            // Iterating the cursor and fill the empty List<Station>
            cursor.moveToFirst();
            while (!cursor.isAfterLast()) {
                StationEntity station = cursorToStation(cursor);
                station.setType(vehicleType);
                vehicleStations.add(station);
                cursor.moveToNext();
            }
            return vehicleStations;

        } catch (Exception e) {
            return vehicleStations;
        }
    }

    /**
     * Get the station position for the current vehicle in the desired location
     * (retrieve the position in the WheelView)
     *
     * @param vehicleType           the vehicle type
     * @param vehicleNumber         the vehicle number
     * @param vehicleDirection      the desired location
     * @param searchedStationNumber the searched station number
     * @return a list with all stations for the vehicle
     */
    public int getVehicleStationPosition(VehicleTypeEnum vehicleType,
                                         String vehicleNumber, Integer vehicleDirection,
                                         String searchedStationNumber) {

        int stationPosition = 0;

        StringBuilder query = new StringBuilder();
        query.append(" SELECT SOF_STAT.STAT_NUMBER, SOF_STAT.STAT_NAME, SOF_STAT.STAT_LATITUDE, SOF_STAT.STAT_LONGITUDE		\n");
        query.append(" FROM SOF_STAT																						\n");
        query.append(" 		JOIN SOF_VEST																					\n");
        query.append(" 			ON SOF_VEST.FK_VEST_STAT_ID = SOF_STAT.PK_STAT_ID											\n");
        query.append(" 			AND SOF_VEST.VEST_DIRECTION = " + vehicleDirection
                + "																											\n");
        query.append(" 		JOIN SOF_VEHI																					\n");
        query.append(" 			ON SOF_VEHI.PK_VEHI_ID = SOF_VEST.FK_VEST_VEHI_ID											\n");
        query.append(" 			AND SOF_VEHI.VEHI_NUMBER LIKE ?																\n");
        query.append(" 			AND SOF_VEHI.VEHI_TYPE LIKE ?																	\n");
        query.append(" ORDER BY SOF_VEST.PK_VEST_ID																			\n");

        // Selecting the row that contains the stations data
        try (Cursor cursor = database.rawQuery(query.toString(), new String[]{vehicleNumber,
                "%" + vehicleType + "%"})) {

            // Iterating the cursor and fill the empty List<Station>
            cursor.moveToFirst();
            while (!cursor.isAfterLast()) {

                StationEntity station = cursorToStation(cursor);
                if (station.getNumber().equals(searchedStationNumber)) {
                    break;
                }

                stationPosition++;
                cursor.moveToNext();
            }
            return stationPosition;

        } catch (Exception e) {
            return stationPosition;
        }
    }

    /**
     * Creating new Station object with the data of the current row of the
     * database
     *
     * @param cursor the input cursor for interacting with the DB
     * @return the station object on the current row
     */
    private StationEntity cursorToStation(Cursor cursor) {
        StationEntity station = new StationEntity();

        // Check if have to translate the station name
        String originalName = cursor.getString(1).toUpperCase(
                new Locale(LanguageChange.getUserLocale(context)));
        String stationName = originalName;
        if (!"bg".equals(language)) {
            stationName = TranslatorCyrillicToLatin.translate(context,
                    stationName);
        }

        // Getting all columns of the row and setting them to a Station object
        station.setNumber(cursor.getString(0));
        station.setName(stationName);
        if (!"bg".equals(language)) {
            station.setOriginalName(originalName);
        }
        station.setLat(cursor.getString(2));
        station.setLon(cursor.getString(3));

        return station;
    }

}