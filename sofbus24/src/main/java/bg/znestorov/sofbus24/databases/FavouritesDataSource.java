package bg.znestorov.sofbus24.databases;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import bg.znestorov.sofbus24.entity.OrderTypeEnum;
import bg.znestorov.sofbus24.entity.PositionTypeEnum;
import bg.znestorov.sofbus24.entity.SortTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.NameSearch;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;
import bg.znestorov.sofbus24.utils.TranslatorLatinToCyrillic;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Favorites data source used for DB interactions
 *
 * @author Zdravko Nestorov
 * @version 2.0
 */
public class FavouritesDataSource {

    private final Activity context;
    private final String language;
    // Columns of the FAVOURITES Table
    private final String[] allColumns = {
            FavouritesSQLite.COLUMN_NUMBER,
            FavouritesSQLite.COLUMN_NAME,
            FavouritesSQLite.COLUMN_LAT,
            FavouritesSQLite.COLUMN_LON,
            FavouritesSQLite.COLUMN_CUSTOM_FIELD,
            FavouritesSQLite.COLUMN_DATE_ADDED,
            FavouritesSQLite.COLUMN_DATE_LAST_ACCESS,
            FavouritesSQLite.COLUMN_USAGE_COUNT,
            FavouritesSQLite.COLUMN_POSITION};
    // The year, the month, the day and the time of a date, saved as "dd.MM.yyyy, HH:mm"
    private static final String ORDER_BY_DATE = "substr(%1$s, 7, 4) || substr(%1$s, 4, 2)"
            + " || substr(%1$s, 1, 2) || substr(%1$s, 13)";
    // Database fields
    private SQLiteDatabase database;
    private FavouritesSQLite dbHelper;
    private final StationsDataSource stationsDatasource;

    public FavouritesDataSource(Activity context) {
        this.context = context;
        this.dbHelper = new FavouritesSQLite(context);
        this.language = LanguageChange.getUserLocale(context);
        this.stationsDatasource = new StationsDataSource(context);
    }

    /**
     * Used only to upgrade the db version. The rows are read and saved again, so the names must not
     * be converted for the English application
     */
    FavouritesDataSource(Activity context, SQLiteDatabase database) {
        this.context = context;
        this.database = database;
        this.language = "bg";
        this.stationsDatasource = new StationsDataSource(context);
    }

    public void open() throws SQLException {
        database = FavouritesDatabaseUtils.openFavouritesDb(dbHelper, database);
    }

    public void close() {
        FavouritesDatabaseUtils.closeFavouritesDb(dbHelper, database);
    }

    /**
     * Adding a station to the database
     *
     * @param station the input station
     * @return the station if it is added successfully and null if already
     * exists
     */
    public StationEntity createStation(StationEntity station) {

        if (getStation(station) == null) {

            // Creating ContentValues object and insert the station data in it
            ContentValues values = new ContentValues();
            values.put(FavouritesSQLite.COLUMN_NUMBER, station.getNumber());
            values.put(FavouritesSQLite.COLUMN_NAME, getNameToSave(station, true));
            values.put(FavouritesSQLite.COLUMN_LAT,
                    getCoordinates(station.getNumber(), station.getLat(), true));
            values.put(FavouritesSQLite.COLUMN_LON,
                    getCoordinates(station.getNumber(), station.getLon(), false));
            values.put(FavouritesSQLite.COLUMN_CUSTOM_FIELD,
                    getCustomField(station));

            // Creating the information fields for each favorite (new Favorites
            // version)
            String currentDate = Utils.getCurrentDateTime();

            String dateAdded = station.getDateAdded();
            if (dateAdded == null || "".equals(dateAdded)) {
                dateAdded = currentDate;
            }
            values.put(FavouritesSQLite.COLUMN_DATE_ADDED, dateAdded);

            String dateLastAccess = station.getDateLastAccess();
            if (dateLastAccess == null || "".equals(dateLastAccess)) {
                dateLastAccess = currentDate;
            }
            values.put(FavouritesSQLite.COLUMN_DATE_LAST_ACCESS, dateLastAccess);

            values.put(FavouritesSQLite.COLUMN_USAGE_COUNT,
                    station.getUsageCount());
            values.put(FavouritesSQLite.COLUMN_POSITION, getNextPosition());

            // Insert the ContentValues data into the database
            database.insert(FavouritesSQLite.TABLE_FAVOURITES, null, values);

            // Selecting the row that contains the station data
            try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                    allColumns, FavouritesSQLite.COLUMN_NUMBER + " = "
                            + station.getNumber(), null, null, null, null)) {

                // Moving the cursor to the first column of the selected row
                cursor.moveToFirst();

                // Creating new station
                return cursorToStation(cursor);

            } catch (Exception e) {
                return null;
            }

        } else {
            return null;
        }
    }

    /**
     * Adding a list of stations to the database
     *
     * @param stationsList the lists of stations
     */
    public void createStations(List<StationEntity> stationsList) {
        if (stationsList != null && !stationsList.isEmpty()) {
            for (int i = 0; i < stationsList.size(); i++) {
                createStation(stationsList.get(i));
            }
        }
    }

    /**
     * Get the name to save. The English application shows the names with Latin letters, and they
     * can't be converted back, so take the saved name, or the original one of the station, if this
     * is the shown one. A name that is written by the user is saved as it is
     *
     * @param station the station with the name from the screen
     * @param isNew   indicates if the station is not in the favourites yet
     * @return the name to save
     */
    private String getNameToSave(StationEntity station, boolean isNew) {
        String stationName = station.getName();
        if ("bg".equals(language) || stationName == null) {
            return stationName;
        }

        String dbName = isNew ? getOriginalName(station.getNumber())
                : getSavedName(station.getNumber());
        StationEntity dbStation = getDbStation(station.getNumber());
        if (isShownAs(dbName, stationName, dbStation, isNew)) {
            return dbName;
        }

        // For example a station with a name that is not exactly the same as in the database
        String originalName = station.getOriginalName();
        return isShownAs(originalName, stationName, dbStation, isNew) ? originalName : stationName;
    }

    /**
     * Check if a name is shown like this. Outside the favourites every name has the official spelling.
     * In the favourites a name of the user can have the old one, so there the official spelling is a
     * change that the user made
     */
    private boolean isShownAs(String name, String shownName, StationEntity dbStation, boolean isNew) {
        if (name == null) {
            return false;
        }

        String shown = shownName.trim();
        return isNew && TranslatorCyrillicToLatin.translate(context, name).trim().equals(shown)
                || getShownName(name, dbStation).trim().equals(shown);
    }

    /**
     * Get the Latin name of a favourite. The name of the station gets the official spelling. A name
     * that the user wrote is shown as in the previous versions
     */
    private String getShownName(String savedName, StationEntity dbStation) {
        String dbName = getDbName(savedName, dbStation);
        return dbName != null
                ? TranslatorCyrillicToLatin.translate(context, dbName)
                : TranslatorCyrillicToLatin.translateAsBefore(savedName);
    }

    /**
     * Get the name of the stop that a saved name stands for
     *
     * @return the saved name, the name in the stations database for a name that a previous version turned
     * back from Latin, or null for a name that the user wrote
     */
    private String getDbName(String savedName, StationEntity dbStation) {
        if (dbStation != null) {
            String dbName = dbStation.getOriginalName().trim();
            if (savedName.trim().equalsIgnoreCase(dbName)) {
                return savedName;
            }

            // The previous versions turned the Latin name back to Cyrillic before saving it
            String turnedBack = TranslatorLatinToCyrillic.translate(context,
                    TranslatorCyrillicToLatin.translateAsBefore(dbName));
            if (savedName.trim().equalsIgnoreCase(turnedBack)) {
                return dbName;
            }
        }

        return null;
    }

    /**
     * Get the name of the stop of a favourite, only to show it in the list
     *
     * @return the Cyrillic name that is shown in the language of the application, or null for a name
     * that the user wrote
     */
    public String getNameOfStop(StationEntity station) {
        String savedName = station.getOriginalName();
        String dbName = getDbName(savedName, getDbStation(station.getNumber()));
        // In Bulgarian the saved name is on the screen, also when it was turned back
        return dbName != null && "bg".equals(language) ? savedName : dbName;
    }

    /**
     * Get the name of a favourite as it is in the database
     *
     * @param stationNumber the number of the station
     * @return the name or null if there is no such favourite
     */
    private String getSavedName(String stationNumber) {
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                new String[]{FavouritesSQLite.COLUMN_NAME}, FavouritesSQLite.COLUMN_NUMBER
                        + " = ?", new String[]{stationNumber}, null, null, null)) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    /**
     * Get the name of a station as it is in the database with all stations
     *
     * @param stationNumber the number of the station
     * @return the name or null if there is no such station
     */
    private String getOriginalName(String stationNumber) {
        StationsDataSource stationsDS = new StationsDataSource(context);
        try {
            stationsDS.open();
            return stationsDS.getOriginalName(stationNumber);
        } catch (SQLException e) {
            // The database can not be opened, for example, when there is no free space
            return null;
        } finally {
            stationsDS.close();
        }
    }

    /**
     * Figure out which coordinate to be taken, so add the station in the
     * database (latitude and longitude)
     *
     * @param stationNumber     the number of the station (used to search the DB for the
     *                          station)
     * @param stationCoordinate the coordinate of the station (latitude or longitude)
     * @param isLatitude        if the coordinate is the latitude
     * @return the coordinate (latitude or longitude), which will be inserted in
     * the database
     */
    private String getCoordinates(String stationNumber, String stationCoordinate, boolean isLatitude) {
        if (stationCoordinate != null && !stationCoordinate.isEmpty()) {
            return stationCoordinate;
        }

        StationEntity station = getDbStation(stationNumber);
        return station == null ? Constants.GLOBAL_PARAM_EMPTY
                : isLatitude ? station.getLat() : station.getLon();
    }

    /**
     * Define what to put in the custom field in the DB via the station type
     *
     * @param station the inputStation
     * @return what to be inserted in the custom field in the DB
     */
    private String getCustomField(StationEntity station) {
        String stationCustomField;

        switch (station.getType()) {
            case METRO:
            case METRO1:
            case METRO2:
            case METRO3:
            case METRO4:
                stationCustomField = String.format(Constants.METRO_STATION_URL,
                        station.getNumber());
                break;
            default:
                stationCustomField = String.valueOf(station.getCustomField());
                break;
        }

        return stationCustomField;
    }

    /**
     * Get the position of the last added favorite in the table
     *
     * @return the last added favorite position
     */
    private int getLastPosition() {
        return getPosition("MAX");
    }

    /**
     * Get the smallest (MIN) or the biggest (MAX) position in the favourites
     */
    private int getPosition(String function) {
        int nextPosition = 1;

        try (@SuppressLint("Recycle") Cursor cursor = database
                .query(FavouritesSQLite.TABLE_FAVOURITES, new String[]{function + "("
                                + FavouritesSQLite.COLUMN_POSITION + ")"}, null, null,
                        null, null, null)) {

            if (cursor.getCount() > 0) {
                // Moving the cursor to the first result
                cursor.moveToFirst();

                nextPosition = cursor.getInt(0);
            }
            return nextPosition;

        } catch (Exception e) {
            return nextPosition;
        }
    }

    /**
     * Get the next free position to add a favorite in the table
     *
     * @return the next free position
     */
    private int getNextPosition() {
        return getLastPosition() + 1;
    }

    /**
     * Delete station from the database
     *
     * @param station the input station
     */
    public void deleteStation(StationEntity station) {
        String where = FavouritesSQLite.COLUMN_NUMBER + " = ?";
        String[] whereArgs = new String[]{String.valueOf(station.getNumber())};

        // Remove the station
        database.delete(FavouritesSQLite.TABLE_FAVOURITES, where, whereArgs);

        // Reorder the DB with stations
        updateStations(getAllStationsSorted(SortTypeEnum.CUSTOM));
    }

    /**
     * Update a station from the database. The search is done by the station
     * code and the custom field is updated.
     *
     * @param station the new station parameters
     */
    public void updateStation(StationEntity station) {

        ContentValues dataToInsert = new ContentValues();
        dataToInsert.put(FavouritesSQLite.COLUMN_NAME, getNameToSave(station, false));
        dataToInsert.put(FavouritesSQLite.COLUMN_LAT, station.getLat());
        dataToInsert.put(FavouritesSQLite.COLUMN_LON, station.getLon());
        dataToInsert.put(FavouritesSQLite.COLUMN_CUSTOM_FIELD,
                station.getCustomField());
        dataToInsert.put(FavouritesSQLite.COLUMN_DATE_ADDED,
                station.getDateAdded());
        dataToInsert.put(FavouritesSQLite.COLUMN_DATE_LAST_ACCESS,
                station.getDateLastAccess());
        dataToInsert.put(FavouritesSQLite.COLUMN_USAGE_COUNT,
                station.getUsageCount());
        dataToInsert.put(FavouritesSQLite.COLUMN_POSITION,
                station.getPosition());

        String where = FavouritesSQLite.COLUMN_NUMBER + " = ?";
        String[] whereArgs = new String[]{String.valueOf(station.getNumber())};

        database.update(FavouritesSQLite.TABLE_FAVOURITES, dataToInsert, where,
                whereArgs);
    }

    /**
     * Update a list with stations from the database. The search is done by the
     * station code and the custom field is updated.
     *
     * @param stations the new list with stations
     */
    private void updateStations(List<StationEntity> stations) {
        for (int i = 0; i < stations.size(); i++) {
            StationEntity station = stations.get(i);
            station.setPosition(i + 1);
            updateStation(station);
        }
    }

    /**
     * Update the station information (set the last access date and the usage
     * count)
     *
     * @param station the new station parameters
     */
    public void updateStationInfo(StationEntity station) {
        station = getStation(station);

        /*
         * Very rare case, reported in GooglePlay (it seems that sometimes there is
         * some delay when the user deletes a station, but click it very fast
         * before it disappears from the Favourites ListView)
         */
        if (station == null) {
            return;
        }

        station.setDateLastAccess(Utils.getCurrentDateTime());
        station.setUsageCount(station.getUsageCount() + 1);

        updateStation(station);
    }

    /**
     * Check if a station exists in the DB
     *
     * @param station the input station
     * @return the station if it is found in the DB and null otherwise
     */
    public StationEntity getStation(StationEntity station) {
        // Selecting the row that contains the station data
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                allColumns,
                FavouritesSQLite.COLUMN_NUMBER + " = " + station.getNumber(),
                null, null, null, null)) {

            if (cursor.getCount() > 0) {
                // Moving the cursor to the first column of the selected row
                cursor.moveToFirst();

                // Creating station object
                return cursorToStation(cursor);

            } else {
                return null;
            }

        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Check if a station exists in the DB
     *
     * @param stationNumber the number of the input station
     * @return the station if it is found in the DB and null otherwise
     */
    public StationEntity getStation(String stationNumber) {
        // Selecting the row that contains the station data
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                allColumns, FavouritesSQLite.COLUMN_NUMBER + " = "
                        + stationNumber, null, null, null, null)) {

            if (cursor.getCount() > 0) {
                // Moving the cursor to the first column of the selected row
                cursor.moveToFirst();

                // Creating station object
                return cursorToStation(cursor);
            } else {
                return null;
            }

        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Get the next station in the desired direction. There can be a gap between the positions
     *
     * @param position  the position of the current station
     * @param orderType the desired direction (UP or DOWN)
     * @return the station if it is found in the DB and null otherwise
     */
    private StationEntity getNextStation(int position, OrderTypeEnum orderType) {
        boolean isDown = orderType == OrderTypeEnum.DOWN;

        // Selecting the row that contains the station data
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                allColumns,
                FavouritesSQLite.COLUMN_POSITION + (isDown ? " > " : " < ") + position,
                null, null, null,
                FavouritesSQLite.COLUMN_POSITION + (isDown ? " ASC" : " DESC"), "1")) {

            if (cursor.getCount() > 0) {
                // Moving the cursor to the first column of the selected row
                cursor.moveToFirst();

                // Creating station object
                return cursorToStation(cursor);
            } else {
                return null;
            }

        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Get the stations which NUMBER or NAME contains the searched text
     *
     * @param searchText the user search text
     * @return a list with all stations matching the input conditions
     */
    public List<StationEntity> getStationsViaSearch(String searchText) {
        List<StationEntity> stations = new ArrayList<StationEntity>();
        Locale currentLocale = new Locale(language);
        searchText = searchText.toLowerCase(currentLocale);
        String foundByLatin = getFoundByLatinCondition(searchText);
        searchText = TranslatorLatinToCyrillic.translate(context, searchText);

        StringBuilder query = new StringBuilder();
        query.append(" SELECT * 											\n");
        query.append(" FROM " + FavouritesSQLite.TABLE_FAVOURITES + "		\n");
        query.append(" WHERE 												\n");
        query.append(" 	lower(CAST(" + FavouritesSQLite.COLUMN_NUMBER
                + " AS TEXT)) LIKE ?									\n");
        query.append(" OR 													\n");
        query.append(" 	lower(" + FavouritesSQLite.COLUMN_NAME + ") LIKE ?	\n");
        query.append(foundByLatin);

        // Get the stations which NUMBER or NAME contains the searched text
        try (Cursor cursor = database.rawQuery(query.toString(),
                new String[]{"%" + searchText + "%", "%" + searchText + "%"})) {

            // Iterating the cursor and fill the empty List<Station>
            addStations(cursor, stations);
            return stations;

        } catch (Exception e) {
            return stations;
        }
    }

    /**
     * The database does not know the Latin spellings, so find these favourites here
     *
     * @param searchText the typed text
     * @return a condition for the query of the search, or an empty string if it is not needed
     */
    private String getFoundByLatinCondition(String searchText) {
        NameSearch search = new NameSearch(context, searchText);
        if (!search.hasLatinLetters()) {
            return "";
        }

        List<String> numbers = new ArrayList<>();
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                new String[]{FavouritesSQLite.COLUMN_NUMBER, FavouritesSQLite.COLUMN_NAME},
                null, null, null, null, null)) {
            while (cursor.moveToNext()) {
                if (search.finds(cursor.getString(1))) {
                    numbers.add(String.valueOf(cursor.getLong(0)));
                }
            }
        } catch (Exception e) {
            return "";
        }

        return numbers.isEmpty() ? "" : " OR " + FavouritesSQLite.COLUMN_NUMBER
                + " IN (" + TextUtils.join(",", numbers) + ")";
    }

    /**
     * Check if the table of the favourites has the column "codeo"
     */
    private boolean hasCustomField() {
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                null, null, null, null, null, null, "0")) {
            return cursor.getColumnIndex(FavouritesSQLite.COLUMN_CUSTOM_FIELD) != -1;
        }
    }

    /**
     * Get all stations from the database (used only to upgrade the db version). A very old database can
     * have no column "codeo", and its favourites must not be lost
     *
     * @return a list with all stations from the DB
     */
    public List<StationEntity> getAllStations() {
        List<StationEntity> stations = new ArrayList<StationEntity>();

        // Selecting all fields of the TABLE_FAVOURITES
        String[] allColumns = {FavouritesSQLite.COLUMN_NUMBER,
                FavouritesSQLite.COLUMN_NAME, FavouritesSQLite.COLUMN_LAT,
                FavouritesSQLite.COLUMN_LON,
                hasCustomField() ? FavouritesSQLite.COLUMN_CUSTOM_FIELD : "''"};

        // Get all stations from the database
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                allColumns, null, null, null, null, null)) {

            // Iterating the cursor and fill the empty List<Station>
            addStations(cursor, stations);
            return stations;

        } catch (Exception e) {
            return stations;
        }
    }

    /**
     * Get all stations from the database in some order
     *
     * @param sortType the sort type of the extracted stations from the DB
     * @return a list with all stations from the DB
     */
    public ArrayList<StationEntity> getAllStationsSorted(SortTypeEnum sortType) {
        ArrayList<StationEntity> stations = new ArrayList<StationEntity>();

        // Selecting all fields of the TABLE_FAVOURITES
        String orderBy = getOrderBy(sortType);

        // Get all stations from the database in some order
        try (Cursor cursor = database.query(FavouritesSQLite.TABLE_FAVOURITES,
                allColumns, null, null, null, null, orderBy)) {

            // Iterating the cursor and fill the empty List<Station>
            addStations(cursor, stations);

            // The database ignores the case only of the Latin letters
            if (sortType == SortTypeEnum.ALPHABETICAL_ASC
                    || sortType == SortTypeEnum.ALPHABETICAL_DESC) {
                sortByName(stations, sortType);
            }
            return stations;

        } catch (Exception e) {
            return stations;
        }
    }

    /**
     * Sort the stations by their names with the rules of the application language
     *
     * @param stations the stations
     * @param sortType the direction of the alphabetical order
     */
    private void sortByName(List<StationEntity> stations, SortTypeEnum sortType) {
        Collator collator = Collator.getInstance(new Locale(language));
        Comparator<StationEntity> byName = (first, second) -> collator.compare(
                first.getName(), second.getName());
        Collections.sort(stations, sortType == SortTypeEnum.ALPHABETICAL_ASC
                ? byName : Collections.reverseOrder(byName));
    }

    /**
     * Get all stations from the database in some order
     *
     * @param sortType         the sort type of the extracted stations from the DB
     * @param stationToExclude the station that has to be excluded
     * @return a list with all stations from the DB
     */
    private ArrayList<StationEntity> getAllStationsSortedWithExcludes(
            SortTypeEnum sortType, StationEntity stationToExclude) {
        ArrayList<StationEntity> stations = getAllStationsSorted(sortType);
        stations.removeIf(station -> station.getNumber().equals(stationToExclude.getNumber()));

        return stations;
    }

    /**
     * Create a string representation to use it in the query of the sort type
     *
     * @param sortType the current sort type
     * @return the order by query part
     */
    private String getOrderBy(SortTypeEnum sortType) {
        String orderBy = "%s Collate NOCASE %s";

        switch (sortType) {
            case ALPHABETICAL_ASC:
                orderBy = String.format(orderBy, FavouritesSQLite.COLUMN_NAME,
                        "ASC");
                break;
            case ALPHABETICAL_DESC:
                orderBy = String.format(orderBy, FavouritesSQLite.COLUMN_NAME,
                        "DESC");
                break;
            case DATE_ADDED_ASC:
                orderBy = String.format(orderBy, String.format(ORDER_BY_DATE,
                        FavouritesSQLite.COLUMN_DATE_ADDED), "ASC");
                break;
            case DATE_ADDED_DESC:
                orderBy = String.format(orderBy, String.format(ORDER_BY_DATE,
                        FavouritesSQLite.COLUMN_DATE_ADDED), "DESC");
                break;
            case DATE_LAST_ACCESS_ASC:
                orderBy = String.format(orderBy, String.format(ORDER_BY_DATE,
                        FavouritesSQLite.COLUMN_DATE_LAST_ACCESS), "ASC");
                break;
            case DATE_LAST_ACCESS_DESC:
                orderBy = String.format(orderBy, String.format(ORDER_BY_DATE,
                        FavouritesSQLite.COLUMN_DATE_LAST_ACCESS), "DESC");
                break;
            case USAGE_COUNT_ASC:
                orderBy = String.format(orderBy,
                        FavouritesSQLite.COLUMN_USAGE_COUNT, "ASC");
                break;
            case USAGE_COUNT_DESC:
                orderBy = String.format(orderBy,
                        FavouritesSQLite.COLUMN_USAGE_COUNT, "DESC");
                break;
            default:
                orderBy = String.format(orderBy, FavouritesSQLite.COLUMN_POSITION,
                        "ASC");
                break;
        }

        return orderBy;
    }

    /**
     * Delete all stations from the database;
     */
    public void deleteAllStations() {
        database.delete(FavouritesSQLite.TABLE_FAVOURITES, null, null);
    }

    /**
     * Change the position of the station if possible
     *
     * @param station   the current station
     * @param orderType the desired new order (UP or DOWN)
     */
    public void reorderStations(StationEntity station, OrderTypeEnum orderType) {
        StationEntity oldStation = getStation(station);
        if (station == null || orderType == null || oldStation == null) {
            return;
        }

        int oldPosition = oldStation.getPosition();

        ArrayList<StationEntity> stations = getAllStationsSortedWithExcludes(
                SortTypeEnum.CUSTOM, station);

        switch (orderType) {
            case FIRST:
                stations.add(0, station);
                updateStations(stations);
                break;
            case LAST:
                stations.add(station);
                updateStations(stations);
                break;
            default:
                // Get the station on the desired position
                StationEntity newStation = getNextStation(oldPosition, orderType);
                if (newStation != null) {
                    // Change the order of both stations
                    oldStation.setPosition(newStation.getPosition());
                    newStation.setPosition(oldPosition);

                    // Update the DB with the new stations
                    updateStation(oldStation);
                    updateStation(newStation);
                }

                break;
        }
    }

    /**
     * Indicates if the station is first, medium or last
     *
     * @param station the chosen station
     * @return if the station is first, medium or last
     */
    public PositionTypeEnum getStationPosition(StationEntity station) {
        station = getStation(station);
        if (station == null) {
            return PositionTypeEnum.MEDIUM;
        }

        int position = station.getPosition();
        // An old database may have no station on the first position
        int minPosition = getPosition("MIN");
        int maxPosition = getLastPosition();

        if (position == minPosition && position == maxPosition) {
            return PositionTypeEnum.FIRST_AND_LAST;
        } else if (position == minPosition) {
            return PositionTypeEnum.FIRST;
        } else if (position == maxPosition) {
            return PositionTypeEnum.LAST;
        } else {
            return PositionTypeEnum.MEDIUM;
        }
    }

    /**
     * Add the stations from all rows to the list. The database with all stations is opened once for
     * the whole list, because this is the slowest part
     *
     * @param cursor   the input cursor for interacting with the DB
     * @param stations the list with the stations
     */
    private void addStations(Cursor cursor, List<StationEntity> stations) {
        try {
            try {
                stationsDatasource.open();
            } catch (SQLException e) {
                // It can not be opened, for example, when there is no free space. The saved names are shown.
            }

            cursor.moveToFirst();
            while (!cursor.isAfterLast()) {
                stations.add(cursorToStation(cursor));
                cursor.moveToNext();
            }
        } finally {
            stationsDatasource.close();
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

        // Get station number
        String stationNumber = cursor.getString(0);

        // Get the station type
        StationEntity dbStation = getDbStation(stationNumber);

        // Check if have to translate the station name
        String stationName = cursor.getString(1);
        if (!"bg".equals(language)) {
            stationName = getShownName(stationName, dbStation);
        }

        VehicleTypeEnum stationType = dbStation != null ? dbStation.getType() : VehicleTypeEnum.BTT;

        // Getting all columns of the row and setting them to a Station object
        station.setNumber(stationNumber);
        station.setName(stationName);
        if (!"bg".equals(language)) {
            station.setOriginalName(cursor.getString(1));
        }
        station.setLat(cursor.getString(2));
        station.setLon(cursor.getString(3));
        station.setType(stationType);
        station.setCustomField(cursor.getString(4));

        // Get the station information fields
        try {
            station.setDateAdded(cursor.getString(5));
            station.setDateLastAccess(cursor.getString(6));
            station.setUsageCount(cursor.getInt(7));
            station.setPosition(cursor.getInt(8));
        } catch (Exception e) {
            // Using try/catch because they are newly implemented and the code
            // will crash the first time without this)
        }

        return station;
    }

    /**
     * Get a station from the database, based on the provided parameters.
     *
     * @param stationNumber station number
     * @return the database station
     */
    private StationEntity getDbStation(String stationNumber) {
        StationEntity dbStation;
        try {
            // The database can not be opened, for example, when there is no free space
            stationsDatasource.open();
            dbStation = stationsDatasource.getStation(stationNumber);
        } catch (Exception e) {
            dbStation = null;
            // Database disk image is malformed (code 11 SQLITE_CORRUPT)
            // https://stackoverflow.com/a/51471801/7794942
        }

        // Close the stations datasource
        stationsDatasource.close();
        return dbStation;
    }
}