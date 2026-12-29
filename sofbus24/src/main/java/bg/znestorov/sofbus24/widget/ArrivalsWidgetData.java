package bg.znestorov.sofbus24.widget;

import android.content.Context;
import android.text.Html;

import com.google.gson.Gson;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.virtualboards.RetrieveVirtualBoardsApi;

/**
 * The settings of a widget and its last loaded arrivals. They are saved, so the widget can be
 * drawn again without loading them (when its size or the settings of the application are changed).
 */
class ArrivalsWidgetData {

    private static final long MAX_AGE_MS = TimeUnit.MINUTES.toMillis(5);
    /**
     * With the delay of the alarms it is at most 30 seconds
     */
    private static final long MIN_AGE_MS = TimeUnit.SECONDS.toMillis(17);
    private static final long MIN_AGE_ALL_LINES_MS = TimeUnit.MINUTES.toMillis(2);
    private static final long MIN_AGE_AFTER_ERROR_MS = TimeUnit.MINUTES.toMillis(1);

    StationEntity station;
    /**
     * The chosen line or null for all lines
     */
    final String line;
    final VehicleTypeEnum lineType;

    /**
     * The time of the last update or 0 if there isn't one
     */
    long updatedAt;
    /**
     * The time of the last try to update them. It is later than the other one after an error.
     */
    long checkedAt;
    /**
     * The reason why there are no arrivals or null if there are some
     */
    String message;
    List<Arrival> arrivals = new ArrayList<>();

    ArrivalsWidgetData(StationEntity station, VehicleEntity line) {
        this.station = station;
        this.line = line == null ? null : line.getNumber();
        this.lineType = line == null ? null : line.getType();
    }

    static ArrivalsWidgetData fromJson(String json) {
        return new Gson().fromJson(json, ArrivalsWidgetData.class);
    }

    String toJson() {
        return new Gson().toJson(this);
    }

    /**
     * Get the time after which the arrivals should be loaded again. It becomes shorter when the
     * next vehicle comes closer, because the site often corrects the last minutes. If all lines
     * are shown, there is almost always a close one, so the site would be overloaded.
     */
    long getMaxAge(long now) {
        long minAge = line == null ? MIN_AGE_ALL_LINES_MS
                : checkedAt > updatedAt ? MIN_AGE_AFTER_ERROR_MS : MIN_AGE_MS;
        for (Arrival arrival : arrivals) {
            if (arrival.time >= now - ArrivalsWidgetRenderer.LATE_MS) {
                return Math.max(minAge, Math.min(MAX_AGE_MS, (arrival.time - now) / 30));
            }
        }

        // If all vehicles have left, there may be new ones
        return arrivals.isEmpty() ? MAX_AGE_MS : minAge;
    }

    /**
     * Check if the arrivals should be loaded again. The clock of the device may be moved back.
     */
    boolean isOld(long now) {
        return now < checkedAt || now - checkedAt >= getMaxAge(now);
    }

    /**
     * Check if these arrivals can replace others, which were saved while these were loading. The
     * arrivals are more useful than any message.
     */
    boolean canReplace(ArrivalsWidgetData other, long startedAt) {
        return station.getNumber().equals(other.station.getNumber())
                && Objects.equals(line, other.line) && lineType == other.lineType
                && (other.updatedAt < startedAt || message == null && other.message != null);
    }

    /**
     * Load the arrivals from the site
     *
     * @param isUserRefresh if the user waits for the result, so an error should be shown
     */
    void load(Context context, boolean isUserRefresh) {
        try {
            StationsDataSource stationsDataSource = new StationsDataSource(context);
            stationsDataSource.open();
            StationEntity dbStation = stationsDataSource.getStation(station);
            stationsDataSource.close();

            // The number of the saved station is enough for the site
            station = dbStation == null ? station : dbStation;
            List<VehicleEntity> vehicles = readVehicles(context);

            // The site may be slow, so the time is after its answer
            updatedAt = System.currentTimeMillis();
            checkedAt = updatedAt;
            setArrivals(vehicles);
            if (!arrivals.isEmpty()) {
                message = null;
            } else if (dbStation != null) {
                message = (line == null ? "" : line + ": ")
                        + context.getString(R.string.arrivals_widget_no_arrivals);
            } else {
                message = Html.fromHtml(context.getString(R.string.app_station_number_changed,
                        Utils.getHtmlStationName(station.getName()) + " (" + station.getNumber() + ")")).toString();
            }
        } catch (Exception e) {
            checkedAt = System.currentTimeMillis();

            // The old arrivals are still more useful than an error, for example in the metro
            if (!isUserRefresh && !arrivals.isEmpty()
                    && arrivals.get(arrivals.size() - 1).time > checkedAt) {
                return;
            }

            updatedAt = checkedAt;
            arrivals.clear();
            message = context.getString(e instanceof UnknownHostException || !Utils.haveNetworkConnection(context)
                    ? R.string.app_internet_error : R.string.app_site_error);
        }
    }

    private List<VehicleEntity> readVehicles(Context context) throws Exception {
        try {
            return RetrieveVirtualBoardsApi.readArrivals(context, station, null).getVehiclesList();
        } catch (SocketTimeoutException | UnknownHostException e) {
            throw e;
        } catch (Exception e) {
            // The site refuses old cookies, so take new ones and try once more
            SkgtCookiesCacheUtils.clearCookiesCache();
            return RetrieveVirtualBoardsApi.readArrivals(context, station, null).getVehiclesList();
        }
    }

    /**
     * Set the arrivals of the chosen line, starting from the soonest one
     */
    void setArrivals(List<VehicleEntity> vehicles) {
        arrivals.clear();
        for (VehicleEntity vehicle : vehicles) {
            if (line == null || line.equals(vehicle.getNumber()) && lineType == vehicle.getType()) {
                for (String time : vehicle.getArrivalTimes()) {
                    arrivals.add(new Arrival(vehicle, getMillis(time)));
                }
            }
        }
        Collections.sort(arrivals, (first, second) -> Long.compare(first.time, second.time));
    }

    /**
     * Get the milliseconds of an arrival
     *
     * @param time the time in format "kk:mm" (the hour after midnight is 24)
     */
    private long getMillis(String time) {
        String[] parts = time.split(":");
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(updatedAt);
        calendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(parts[0]) % 24);
        calendar.set(Calendar.MINUTE, Integer.parseInt(parts[1]));
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        // A time that is more than an hour back is on the next day, for example the first night bus.
        // A smaller difference is a vehicle that is late, also when the midnight is between both
        // times. The rule is the same in Utils.getTimeDifference().
        if (calendar.getTimeInMillis() < updatedAt - TimeUnit.HOURS.toMillis(1)) {
            calendar.add(Calendar.DATE, 1);
        } else if (calendar.getTimeInMillis() > updatedAt + TimeUnit.HOURS.toMillis(23)) {
            calendar.add(Calendar.DATE, -1);
        }

        return calendar.getTimeInMillis();
    }

    /**
     * A single vehicle that is expected at the station
     */
    static class Arrival {

        final String line;
        final VehicleTypeEnum type;
        final String direction;
        final long time;

        private Arrival(VehicleEntity vehicle, long time) {
            this.line = vehicle.getNumber();
            this.type = vehicle.getType();
            this.direction = ArrivalsWidgetStation.getLastStation(vehicle);
            this.time = time;
        }

    }

}
