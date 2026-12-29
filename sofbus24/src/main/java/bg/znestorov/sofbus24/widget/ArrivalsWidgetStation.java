package bg.znestorov.sofbus24.widget;

import android.app.Activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.SortTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * A station that can be chosen for the arrivals widget. Everything is loaded from the databases
 * of the application, so it works without internet.
 */
class ArrivalsWidgetStation {

    private static final int STATIONS_LIMIT = 100;

    final StationEntity station;
    /**
     * The last stations of most of the lines. Many stations have the same name and this is what
     * distinguishes them. It is empty for the metro, because it goes in both directions.
     */
    final String direction;
    final List<VehicleEntity> lines = new ArrayList<>();

    private ArrivalsWidgetStation(StationEntity station, List<VehicleEntity> vehicles) {
        this.station = station;
        this.direction = station.isMetroStationByType() ? "" : getDirection(vehicles);

        // The same line may have several routes
        for (VehicleEntity vehicle : vehicles) {
            if (findLine(vehicle.getNumber(), vehicle.getType()) == null) {
                lines.add(vehicle);
            }
        }
    }

    /**
     * Get a line by its number and type or null if it doesn't pass through the station
     */
    VehicleEntity findLine(String number, VehicleTypeEnum type) {
        for (VehicleEntity line : lines) {
            if (line.getType() == type && Utils.getNumberWithLatinX(line.getNumber())
                    .equals(Utils.getNumberWithLatinX(number))) {
                return line;
            }
        }

        return null;
    }

    /**
     * Check if vehicles of different types have the same number, for example a bus and a tram
     */
    boolean hasSameNumbers() {
        Set<String> numbers = new HashSet<>();
        for (VehicleEntity line : lines) {
            numbers.add(line.getNumber());
        }

        return numbers.size() < lines.size();
    }

    /**
     * Find stations by name or number. The ones with the same name are one after another.
     *
     * @param query the searched text or an empty one for the favourite stations
     */
    static List<ArrivalsWidgetStation> find(Activity context, String query) {
        try {
            return create(context, query.isEmpty() ? getFavourites(context) : search(context, query));
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    static List<ArrivalsWidgetStation> create(Activity context, List<StationEntity> stations) {
        VehiclesDataSource vehiclesDataSource = new VehiclesDataSource(context);
        vehiclesDataSource.open();
        Map<String, List<VehicleEntity>> vehicles = vehiclesDataSource.getVehiclesViaStations(stations);
        vehiclesDataSource.close();

        List<ArrivalsWidgetStation> result = new ArrayList<>();
        for (StationEntity station : stations) {
            result.add(new ArrivalsWidgetStation(station, vehicles.get(station.getFormattedNumber())));
        }

        return result;
    }

    private static List<StationEntity> getFavourites(Activity context) {
        FavouritesDataSource favouritesDataSource = new FavouritesDataSource(context);
        favouritesDataSource.open();
        List<StationEntity> stations = favouritesDataSource.getAllStationsSorted(SortTypeEnum.CUSTOM);
        favouritesDataSource.close();

        return stations;
    }

    private static List<StationEntity> search(Activity context, String query) {
        StationsDataSource stationsDataSource = new StationsDataSource(context);
        stationsDataSource.open();
        List<StationEntity> stations = stationsDataSource.getStationsViaSearch(query);
        stationsDataSource.close();

        // The station with exactly the same number should be the first one
        String number = Utils.formatNumberOfDigits(query, 4);
        Collections.sort(stations, (first, second) -> Boolean.compare(
                second.getFormattedNumber().equals(number), first.getFormattedNumber().equals(number)));

        Map<String, List<StationEntity>> groups = new LinkedHashMap<>();
        for (StationEntity station : stations.subList(0, Math.min(STATIONS_LIMIT, stations.size()))) {
            addToGroup(groups, station.getName().toUpperCase(Locale.ROOT), station);
        }

        List<StationEntity> result = new ArrayList<>();
        for (List<StationEntity> group : groups.values()) {
            result.addAll(group);
        }

        return result;
    }

    /**
     * Add an item to its group. Map.computeIfAbsent() does the same, but Android 7.0 crashes
     * while it compiles this method.
     */
    static <T> void addToGroup(Map<String, List<T>> groups, String key, T item) {
        List<T> group = groups.get(key);
        if (group == null) {
            group = new ArrayList<>();
            groups.put(key, group);
        }
        group.add(item);
    }

    /**
     * Get the last station of a vehicle. Its direction is "first station - last station" in the
     * database and "⮕ last station" in the arrivals. Some names have a second part, for example
     * "Ж.К. ЛЮЛИН-3 - УХО".
     */
    static String getLastStation(VehicleEntity vehicle) {
        return vehicle.getDirection().replaceFirst(
                "^(⮕ |.* - (?!(УХО|ВРЕМЕННА|ЗАПАД|UHO|VREMENNA|ZAPAD)$))", "").trim();
    }

    /**
     * Get the two most common last stations, separated by a comma
     */
    private String getDirection(List<VehicleEntity> vehicles) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (VehicleEntity vehicle : vehicles) {
            String lastStation = getLastStation(vehicle);
            for (String name : counts.keySet()) {
                if (name.equalsIgnoreCase(lastStation)) {
                    lastStation = name;
                }
            }

            // The night lines are used only if there are no others
            int count = vehicle.getNumber().startsWith("N") ? 0 : 1;
            if (!lastStation.equalsIgnoreCase(station.getName())) {
                counts.put(lastStation, count
                        + (counts.containsKey(lastStation) ? counts.get(lastStation) : 0));
            }
        }

        String first = removeMostCommon(counts);
        String second = removeMostCommon(counts);
        return second.isEmpty() ? first : first + ", " + second;
    }

    private static String removeMostCommon(Map<String, Integer> counts) {
        String result = "";
        for (String name : counts.keySet()) {
            if (result.isEmpty() || counts.get(name) > counts.get(result)) {
                result = name;
            }
        }
        counts.remove(result);

        return result;
    }

}
