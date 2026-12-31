package bg.znestorov.sofbus24.route.changes;

import android.app.Activity;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Processing the notices for the passengers (GTFS Realtime, "Service Alerts"), so take the needed
 * data in an array list. The numbers of the fields are from gtfs-realtime.proto
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
class ProcessRouteChanges {

    private final Activity context;
    private final byte[] answer;
    private final Collection<VehicleEntity> vehicles;

    /**
     * @param context  the current activity context
     * @param answer   the answer of the site
     * @param vehicles all vehicles from the database (the notices have only their ids)
     */
    ProcessRouteChanges(Activity context, byte[] answer, Collection<VehicleEntity> vehicles) {
        this.context = context;
        this.answer = answer;
        this.vehicles = vehicles;
    }

    /**
     * Get the notices. The site sends one for each line, so the ones with the same text are one
     *
     * @return the notices, the newest first
     * @throws IOException if the answer is empty or damaged
     */
    ArrayList<RouteChangesEntity> getRouteChangesList() throws IOException {

        ProtobufMessage feed = new ProtobufMessage(answer);
        if (feed.getMessages(1).isEmpty()) {
            throw new IOException("The answer has no header");
        }

        Map<String, Notice> notices = new LinkedHashMap<>();
        for (ProtobufMessage entity : feed.getMessages(2)) {
            for (ProtobufMessage alert : entity.getMessages(5)) {
                String text = getText(alert);
                long start = getStart(alert);

                // The end is not used, because it is often earlier than the one in the text. The changes that have
                // not started yet are shown too, with their date.
                if (text.isEmpty()) {
                    continue;
                }

                Notice notice = notices.get(text);
                if (notice == null) {
                    notice = new Notice(text, start);
                    notices.put(text, notice);
                }
                notice.start = Math.min(notice.start, start);
                for (ProtobufMessage line : alert.getMessages(5)) {
                    notice.lines.add(line.getText(2));
                }
            }
        }

        List<Notice> sortedNotices = new ArrayList<>(notices.values());
        Collections.sort(sortedNotices, (first, second) -> Long.compare(second.start, first.start));

        ArrayList<RouteChangesEntity> routeChangesList = new ArrayList<>();
        for (Notice notice : sortedNotices) {
            Map<VehicleTypeEnum, String> numbers = getNumbers(notice.lines);
            routeChangesList.add(new RouteChangesEntity(getTitle(numbers), getDate(notice.start), notice.text,
                    numbers.size() == 1 ? numbers.keySet().iterator().next() : VehicleTypeEnum.BTT));
        }

        return routeChangesList;
    }

    /**
     * Get the text in the language of the application, or in another one if it is missing
     */
    private String getText(ProtobufMessage alert) throws IOException {
        String language = LanguageChange.getUserLocale(context);
        String otherText = "";

        for (ProtobufMessage description : alert.getMessages(11)) {
            for (ProtobufMessage translation : description.getMessages(1)) {
                String text = translation.getText(1).trim();
                if (!text.isEmpty() && language.equals(translation.getText(2))) {
                    return text;
                }
                otherText = otherText.isEmpty() ? text : otherText;
            }
        }

        return otherText;
    }

    /**
     * Get the time of the start in milliseconds (zero if it is not known)
     */
    private static long getStart(ProtobufMessage alert) throws IOException {
        long start = Long.MAX_VALUE;
        for (ProtobufMessage period : alert.getMessages(1)) {
            start = Math.min(start, period.getNumber(1) * 1000);
        }
        return start == Long.MAX_VALUE ? 0 : start;
    }

    /**
     * Get the numbers of the lines, for example "72, 75, 213", for every type of vehicle
     */
    private Map<VehicleTypeEnum, String> getNumbers(Set<String> lines) {
        Map<VehicleTypeEnum, String> numbers = new LinkedHashMap<>();
        for (VehicleEntity vehicle : vehicles) {
            if (lines.contains(vehicle.getSkgtExtId())) {
                VehicleTypeEnum type = VehicleTypeEnum.getStationTypeByVehicleType(vehicle.getType())
                        == VehicleTypeEnum.METRO ? VehicleTypeEnum.METRO : vehicle.getType();
                String previous = numbers.get(type);
                numbers.put(type, previous == null
                        ? vehicle.getNumber() : previous + ", " + vehicle.getNumber());
            }
        }

        return numbers;
    }

    /**
     * Make a title from the lines, because the notices have none. For example "Автобус 72, 75, 213"
     */
    private String getTitle(Map<VehicleTypeEnum, String> numbers) {
        StringBuilder title = new StringBuilder();
        for (Map.Entry<VehicleTypeEnum, String> entry : numbers.entrySet()) {
            title.append(title.length() == 0 ? "" : "; ").append(ActivityUtils.getVehicleTitle(
                    context, new VehicleEntity(entry.getValue(), entry.getKey(), null)));
        }

        // Some notices are for the whole transport, and a new line may be missing in the database
        return title.length() == 0
                ? context.getString(R.string.route_changes_general_title) : title.toString();
    }

    private static String getDate(long time) {
        if (time <= 0) {
            return "";
        }
        SimpleDateFormat dateFormat = new SimpleDateFormat("dd.MM.yyyy", Locale.ENGLISH);
        dateFormat.setTimeZone(TimeZone.getTimeZone("Europe/Sofia"));
        return dateFormat.format(new Date(time));
    }

    private static class Notice {
        final String text;
        final Set<String> lines = new HashSet<>();
        long start;

        Notice(String text, long start) {
            this.text = text;
            this.start = start;
        }
    }
}
