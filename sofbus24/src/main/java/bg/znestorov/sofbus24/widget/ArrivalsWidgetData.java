package bg.znestorov.sofbus24.widget;

import android.content.Context;
import android.os.SystemClock;
import android.text.Html;
import android.text.TextUtils;

import com.google.gson.Gson;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Direction;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.StopName;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.virtualboards.RetrieveVirtualBoardsApi;

/**
 * The settings of a widget and its last loaded arrivals. They are saved, so the widget can be
 * drawn again without loading them (when its size or the settings of the application are changed).
 */
class ArrivalsWidgetData {

    /**
     * How often a widget is loaded by itself while the phone is used
     */
    private static final long LOAD_NORMAL_MS = TimeUnit.MINUTES.toMillis(3);
    /**
     * How often a live widget is loaded. The last minutes before the vehicle matter most, and the
     * site often corrects them. If more lines are shown, there is almost always a close vehicle, so
     * the site would be overloaded with the times for one line.
     */
    private static final long SOON_VEHICLE_MS = TimeUnit.MINUTES.toMillis(3);
    private static final long CLOSE_VEHICLE_MS = TimeUnit.MINUTES.toMillis(10);
    private static final long LOAD_SOON_ONE_LINE_MS = TimeUnit.SECONDS.toMillis(30);
    private static final long LOAD_SOON_MORE_LINES_MS = TimeUnit.SECONDS.toMillis(40);
    private static final long LOAD_CLOSE_ONE_LINE_MS = TimeUnit.SECONDS.toMillis(60);
    private static final long LOAD_LATER_MS = TimeUnit.SECONDS.toMillis(90);
    private static final long LOAD_NO_VEHICLES_MS = TimeUnit.MINUTES.toMillis(5);
    /**
     * The longest time between two loads and the delay of the alarm
     */
    private static final long TOO_OLD_MS = LOAD_NO_VEHICLES_MS + TimeUnit.SECONDS.toMillis(90);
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
     * The chosen lines. It is empty for all lines.
     */
    List<Line> lines = new ArrayList<>();
    /**
     * The only line of a widget that is saved before several lines could be chosen. It is only read,
     * see {@link #fromJson}.
     */
    private String line;
    private VehicleTypeEnum lineType;
    /**
     * If vehicles of different types have the same number at the station. Not all of them are
     * always expected.
     */
    boolean hasSameNumbers;
    /**
     * If the lines are in the order in which they come. Otherwise, also in a widget that is saved before
     * this could be chosen, they are in the order of the application: by type and number.
     */
    boolean isByTime;

    /**
     * The time of the last update or 0 if there isn't one
     */
    long updatedAt;
    /**
     * The end of the last try to update them. A slow load can be longer than the time between two
     * loads, so that time is counted from here. Otherwise the loads would have no pause.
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

    /**
     * @param lines the chosen lines or an empty list for all lines
     */
    ArrivalsWidgetData(StationEntity station, List<VehicleEntity> lines) {
        this.station = station;
        for (VehicleEntity vehicle : lines) {
            this.lines.add(new Line(vehicle.getNumber(), vehicle.getType()));
        }
    }

    static ArrivalsWidgetData fromJson(String json) {
        ArrivalsWidgetData data = new Gson().fromJson(json, ArrivalsWidgetData.class);
        if (data.lines == null) {
            data.lines = new ArrayList<>();
        }
        if (data.line != null) {
            data.lines.add(new Line(data.line, data.lineType));
            data.line = null;
            data.lineType = null;
        }
        return data;
    }

    String toJson() {
        return new Gson().toJson(this);
    }

    /**
     * Choose how long to wait between two loads
     *
     * @param isOneLine     if a single chosen line is shown
     * @param nextVehicleMs the time to the next vehicle or null if there are no vehicles
     * @param errors        the number of the errors after the last good answer
     * @param errorRandom   the random part of the time after an error (from 0 to 1)
     * @param isLive        if the widget is in the live mode
     */
    static long getLoadInterval(boolean isOneLine, Long nextVehicleMs, int errors, double errorRandom,
                                boolean isLive) {
        if (errors > 0) {
            return (errors == 1 ? LOAD_FIRST_ERROR_MS : LOAD_NEXT_ERROR_MS)
                    + (long) (errorRandom * LOAD_ERROR_RANDOM_MS);
        }
        if (nextVehicleMs == null) {
            return LOAD_NO_VEHICLES_MS;
        }
        if (!isLive) {
            return LOAD_NORMAL_MS;
        }
        if (nextVehicleMs <= SOON_VEHICLE_MS) {
            return isOneLine ? LOAD_SOON_ONE_LINE_MS : LOAD_SOON_MORE_LINES_MS;
        }

        return isOneLine && nextVehicleMs <= CLOSE_VEHICLE_MS ? LOAD_CLOSE_ONE_LINE_MS : LOAD_LATER_MS;
    }

    /**
     * Get the time to the next load. It is 0 if the arrivals are old.
     */
    long getTimeToLoad(long now, boolean isLive) {
        // If all known vehicles have left, there may be new ones
        Long nextVehicleMs = arrivals.isEmpty() ? null : Long.valueOf(0);
        for (Arrival arrival : arrivals) {
            if (arrival.time >= now - ArrivalsWidgetRenderer.LATE_MS) {
                nextVehicleMs = arrival.time - now;
                break;
            }
        }

        return Math.max(0,
                getLoadInterval(lines.size() == 1, nextVehicleMs, errors, errorRandom, isLive) - getAge(now));
    }

    /**
     * Check if these are the arrivals of this station and lines
     *
     * @param chosenLines the lines in any order or an empty list for all lines
     */
    boolean isFor(StationEntity station, List<VehicleEntity> chosenLines) {
        if (!this.station.getNumber().equals(station.getNumber()) || chosenLines.size() != lines.size()) {
            return false;
        }
        for (VehicleEntity vehicle : chosenLines) {
            if (!isChosen(vehicle)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Get the name of the stop without "on request" at its end, there is no place for it
     */
    String getStationName(Context context) {
        return StopName.getName(context, station.getOriginalName(), station.getName());
    }

    /**
     * Check if the other data is for a different stop that has the same name in its widget, for example
     * on the other side of the street. The metro stations show no number.
     */
    boolean hasSameName(Context context, ArrivalsWidgetData other) {
        return !station.isMetroStationByType() && !other.station.isMetroStationByType()
                && !station.getNumber().equals(other.station.getNumber())
                && getStationName(context).equalsIgnoreCase(other.getStationName(context));
    }

    private boolean isChosen(VehicleEntity vehicle) {
        for (Line line : lines) {
            if (line.isSame(vehicle.getNumber(), vehicle.getType())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Get the numbers of the chosen lines for the start of a message
     */
    private String getPrefix() {
        Set<String> numbers = new LinkedHashSet<>();
        for (Line line : lines) {
            numbers.add(line.number);
        }
        return numbers.isEmpty() ? "" : TextUtils.join(", ", numbers) + ": ";
    }

    /**
     * Get the time from the last try to load them. It is unknown if the clock is moved back.
     */
    long getAge(long now) {
        long age = now - checkedAt;
        return age < 0 ? Long.MAX_VALUE : age;
    }

    /**
     * Check if the arrivals are so old that they are not shown until the new ones come. While the
     * phone is used, they are always newer, so it was locked for a long time. After an error they
     * are still useful, for example in the metro.
     */
    boolean isTooOld(long now) {
        return errors == 0 && updatedAt > 0 && now - updatedAt > TOO_OLD_MS;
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
            checkedAt = System.currentTimeMillis();
            errors = 0;
            setArrivals(vehicles);
            if (!arrivals.isEmpty()) {
                message = null;
                shortMessage = null;
            } else if (dbStation != null) {
                message = getPrefix() + context.getString(R.string.arrivals_widget_no_arrivals);
                // The small sizes have a place for one number only
                shortMessage = (lines.size() == 1 ? getPrefix() : "")
                        + context.getString(R.string.arrivals_widget_no_arrivals_short);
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

        // The old arrivals are still more useful than an error, for example in the metro. The battery saver
        // stops the internet, so with it the error is not news for the user.
        if (isUserRefresh && !ArrivalsWidget.isSavingBattery(context) || arrivals.isEmpty()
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
     * Set the arrivals of the chosen lines, starting from the soonest one
     */
    void setArrivals(List<VehicleEntity> vehicles) {
        arrivals.clear();
        for (VehicleEntity vehicle : vehicles) {
            if (lines.isEmpty() || isChosen(vehicle)) {
                for (String time : vehicle.getArrivalTimes()) {
                    arrivals.add(new Arrival(vehicle, Utils.getArrivalMillis(time, updatedAt)));
                }
            }
        }
        Collections.sort(arrivals, (first, second) -> Long.compare(first.time, second.time));
    }

    /**
     * A line that is chosen in the settings of the widget
     */
    static class Line {

        final String number;
        final VehicleTypeEnum type;

        private Line(String number, VehicleTypeEnum type) {
            this.number = number;
            this.type = type;
        }

        boolean isSame(String number, VehicleTypeEnum type) {
            return this.type == type
                    && Utils.getNumberWithLatinX(this.number).equals(Utils.getNumberWithLatinX(number));
        }

    }

    /**
     * A single vehicle that is expected at the station
     */
    static class Arrival {

        /**
         * The time of a chosen line without expected vehicles. It is only drawn and never saved.
         */
        private static final long NO_TIME = Long.MAX_VALUE;

        final String line;
        final VehicleTypeEnum type;
        final String direction;
        final long time;

        private Arrival(VehicleEntity vehicle, long time) {
            this.line = vehicle.getNumber();
            this.type = vehicle.getType();
            this.direction = Direction.getLastStation(vehicle.getDirection());
            this.time = time;
        }

        /**
         * Create the place of a chosen line without expected vehicles
         */
        Arrival(Line line) {
            this.line = line.number;
            this.type = line.type;
            this.direction = "";
            this.time = NO_TIME;
        }

        boolean isMissing() {
            return time == NO_TIME;
        }

    }

}
