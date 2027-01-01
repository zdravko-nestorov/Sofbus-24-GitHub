package bg.znestorov.sofbus24.utils;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.main.R;

/**
 * The name of a stop and the small line under it, as the application shows them. The ending
 * "- ПО ЖЕЛАНИЕ" of a name goes to the small line. Only what is shown changes, not what is saved
 */
public class StopName {

    private static final String SEPARATOR = " \u00B7 ";

    // Only at the end of a name and only after a hyphen that follows a name
    private static final Pattern ON_REQUEST = Pattern.compile("(?<=\\S)\\s*-\\s*по желание\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private StopName() {
    }

    public static boolean isOnRequest(String originalName) {
        return ON_REQUEST.matcher(originalName).find();
    }

    /**
     * The name for a list
     *
     * @param originalName the name in Cyrillic, as it is in the database
     * @param shownName    the name in the language of the application
     */
    public static String getName(Context context, String originalName, String shownName) {
        if (!isOnRequest(originalName)) {
            return shownName;
        }

        String name = ON_REQUEST.matcher(originalName).replaceFirst("").trim();
        return "bg".equals(LanguageChange.getUserLocale(context))
                ? name : TranslatorCyrillicToLatin.translate(context, name);
    }

    /**
     * The name of a station that can be a favourite
     *
     * @return the name that can have the ending, or an empty one when there is no ending to move. A name
     * that the user wrote is shown as it is, also when it ends like this
     */
    public static String getNameOfStop(Activity context, StationEntity station) {
        if (isOnRequest(station.getOriginalName())) {
            String name = new FavouritesDataSource(context).getNameOfStop(station);
            if (name != null) {
                return name;
            }
        }

        return "";
    }

    /**
     * The title of a marker on a map: the name with the number of the stop after it
     */
    public static String getMarkerTitle(Context context, StationEntity station, String originalName) {
        return String.format("%s (%s)", getName(context, originalName, station.getName()), station.getNumber());
    }

    /**
     * The small line under a name: the parts that are not empty and, for a stop on request, "on request"
     */
    public static String getSmallLine(Context context, String originalName, String... parts) {
        List<String> line = new ArrayList<>(Arrays.asList(parts));
        if (isOnRequest(originalName)) {
            line.add(context.getString(R.string.app_station_on_request));
        }
        line.removeAll(Collections.singleton(""));
        return TextUtils.join(SEPARATOR, line);
    }
}
