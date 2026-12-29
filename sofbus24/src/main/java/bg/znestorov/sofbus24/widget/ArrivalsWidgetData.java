package bg.znestorov.sofbus24.widget;

import android.content.Context;
import android.os.SystemClock;
import android.text.Html;

import com.google.gson.Gson;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.FutureTask;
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

    /**
     * How often a widget is loaded by itself while the phone is used. The site often corrects the
     * last minutes. If all lines are shown, there is almost always a close vehicle, so the site
     * would be overloaded.
     */
    private static final long CLOSE_VEHICLE_MS = TimeUnit.MINUTES.toMillis(10);
    private static final long LOAD_CLOSE_ONE_LINE_MS = TimeUnit.SECONDS.toMillis(60);
    private static final long LOAD_CLOSE_ALL_LINES_MS = TimeUnit.SECONDS.toMillis(90);
    private static final long LOAD_LATER_MS = TimeUnit.MINUTES.toMillis(3);
    private static final long LOAD_NO_VEHICLES_MS = TimeUnit.MINUTES.toMillis(5);
    private static final long LOAD_FIRST_ERROR_MS = TimeUnit.MINUTES.toMillis(2);
    private static final long LOAD_NEXT_ERROR_MS = TimeUnit.MINUTES.toMillis(5);
    /**
     * After an error of the site the phones should not come back at the same moment
     */
    private static final long LOAD_ERROR_RANDOM_MS = TimeUnit.SECONDS.toMillis(20);

    /**
     * Android stops a receiver in the background after 60 seconds, so a load ends before that
     */
    static final long LOAD_LIMIT_MS = TimeUnit.SECONDS.toMillis(45);
    /**
     * There is no second try after this time from the start of the load
     */
    static final long RETRY_LIMIT_MS = TimeUnit.SECONDS.toMillis(15);

    StationEntity station;
    /**
     * The chosen line or null for all lines
     */
    final String line;
    final VehicleTypeEnum lineType;
    /**
     * If vehicles of different types have the same number at the station. Not all of them are
     * always expected.
     */
    boolean hasSameNumbers;

    /**
     * The time of the last update or 0 if there isn't one
     */
    long updatedAt;
    /**
     * The time of the last try to update them. It is later than the other one after an error.
     */
    long checkedAt;
    /**
     * The number of the errors after the last good answer
     */
    int errors;
    /**
     * The random part of the time after the last error (from 0 to 1)
     */
    double errorRandom;
    /**
     * The reason why there are no arrivals or null if there are some. After an error the old
     * arrivals may still be shown.
     */
    String message;
    /**
     * The same reason for the small sizes
     */
    String shortMessage;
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
     * Choose how long to wait between two loads
     *
     * @param isOneLine     if only the chosen line is shown
     * @param nextVehicleMs the time to the next vehicle or null if there are no vehicles
     * @param errors        the number of the errors after the last good answer
     * @param errorRandom   the random part of the time after an error (from 0 to 1)
     */
    static long getLoadInterval(boolean isOneLine, Long nextVehicleMs, int errors, double errorRandom) {
        if (errors > 0) {
            return (errors == 1 ? LOAD_FIRST_ERROR_MS : LOAD_NEXT_ERROR_MS)
                    + (long) (errorRandom * LOAD_ERROR_RANDOM_MS);
        }
        if (nextVehicleMs == null) {
            return LOAD_NO_VEHICLES_MS;
        }
        if (nextVehicleMs > CLOSE_VEHICLE_MS) {
            return LOAD_LATER_MS;
        }

        return isOneLine ? LOAD_CLOSE_ONE_LINE_MS : LOAD_CLOSE_ALL_LINES_MS;
    }

    /**
     * Get the time to the next load. It is 0 if the arrivals are old.
     */
    long getTimeToLoad(long now) {
        // If all known vehicles have left, there may be new ones
        Long nextVehicleMs = arrivals.isEmpty() ? null : Long.valueOf(0);
        for (Arrival arrival : arrivals) {
            if (arrival.time >= now - ArrivalsWidgetRenderer.LATE_MS) {
                nextVehicleMs = arrival.time - now;
                break;
            }
        }

        // The clock may be moved back
        long age = now - checkedAt;
        return age < 0 ? 0 : Math.max(0,
                getLoadInterval(line != null, nextVehicleMs, errors, errorRandom) - age);
    }

    /**
     * Load the arrivals of a saved widget, but do not wait longer than the limit
     *
     * @param isUserRefresh if the user waits for the result, so an error should be shown
     */
    static ArrivalsWidgetData load(Context context, String json, boolean isUserRefresh, long limitMs) {
        ArrivalsWidgetData data = fromJson(json);
        FutureTask<ArrivalsWidgetData> task = new FutureTask<>(() -> data.load(context, isUserRefresh), data);
        new Thread(task).start();
        try {
            return task.get(limitMs, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            // The other thread may still change its data, so nobody uses them any more
            ArrivalsWidgetData lateData = fromJson(json);
            lateData.setError(context, isUserRefresh, e);
            return lateData;
        }
    }

    /**
     * Load the arrivals from the site
     *
     * @param isUserRefresh if the user waits for the result, so an error should be shown
     */
    void load(Context context, boolean isUserRefresh) {
        long startedAt = SystemClock.elapsedRealtime();
        long now = System.currentTimeMillis();
        try {
            StationsDataSource stationsDataSource = new StationsDataSource(context);
            stationsDataSource.open();
            StationEntity dbStation = stationsDataSource.getStation(station);
            stationsDataSource.close();

            // The number of the saved station is enough for the site
            station = dbStation == null ? station : dbStation;
            List<VehicleEntity> vehicles = readVehicles(context, startedAt);
            updatedAt = now;
            checkedAt = now;
            errors = 0;
            setArrivals(vehicles);
            if (!arrivals.isEmpty()) {
                message = null;
                shortMessage = null;
            } else if (dbStation != null) {
                String prefix = line == null ? "" : line + ": ";
                message = prefix + context.getString(R.string.arrivals_widget_no_arrivals);
                shortMessage = prefix + context.getString(R.string.arrivals_widget_no_arrivals_short);
            } else {
                shortMessage = context.getString(R.string.arrivals_widget_number_changed_short);
                message = Html.fromHtml(context.getString(R.string.app_station_number_changed,
                        Utils.getHtmlStationName(station.getName()) + " (" + station.getNumber() + ")")).toString();
            }
        } catch (Exception e) {
            setError(context, isUserRefresh, e);
        }
    }

    private void setError(Context context, boolean isUserRefresh, Exception e) {
        checkedAt = System.currentTimeMillis();
        errors++;
        errorRandom = Math.random();
        boolean isInternetError = e instanceof UnknownHostException || !Utils.haveNetworkConnection(context);
        message = context.getString(isInternetError ? R.string.app_internet_error : R.string.app_site_error);
        shortMessage = context.getString(isInternetError ? R.string.arrivals_widget_internet_error_short
                : R.string.arrivals_widget_site_error_short);

        // The old arrivals are still more useful than an error, for example in the metro
        if (isUserRefresh || arrivals.isEmpty()
                || arrivals.get(arrivals.size() - 1).time <= checkedAt) {
            updatedAt = checkedAt;
            arrivals.clear();
        }
    }

    private List<VehicleEntity> readVehicles(Context context, long startedAt) throws Exception {
        try {
            return RetrieveVirtualBoardsApi.readArrivals(context, station, null).getVehiclesList();
        } catch (SocketTimeoutException e) {
            throw e;
        } catch (Exception e) {
            if (SystemClock.elapsedRealtime() - startedAt > RETRY_LIMIT_MS) {
                throw e;
            }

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
            if (line == null || lineType == vehicle.getType() && Utils.getNumberWithLatinX(line)
                    .equals(Utils.getNumberWithLatinX(vehicle.getNumber()))) {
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
        int hour = Integer.parseInt(parts[0]) % 24;
        Calendar calendar = Calendar.getInstance();

        // A time that is more than an hour back is on the next day, for example the first night bus.
        // A smaller difference is a vehicle that is late, also when the midnight is between both
        // times. The rule is the same in Utils.getTimeDifference(). The days are not always 24 hours.
        int day = -1;
        do {
            calendar.setTimeInMillis(updatedAt);
            calendar.add(Calendar.DATE, day++);
            calendar.set(Calendar.HOUR_OF_DAY, hour);
            calendar.set(Calendar.MINUTE, Integer.parseInt(parts[1]));
            calendar.set(Calendar.SECOND, 0);
            calendar.set(Calendar.MILLISECOND, 0);
        } while (calendar.getTimeInMillis() < updatedAt - TimeUnit.HOURS.toMillis(1));

        // In the autumn there is an hour that comes twice and the calendar gives the second one. The
        // time is without seconds, so a vehicle that comes now may be up to a minute back.
        long millis = calendar.getTimeInMillis();
        calendar.add(Calendar.HOUR_OF_DAY, -1);
        boolean isFirst = calendar.get(Calendar.HOUR_OF_DAY) == hour
                && calendar.getTimeInMillis() > updatedAt - TimeUnit.MINUTES.toMillis(1);

        return isFirst ? calendar.getTimeInMillis() : millis;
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
