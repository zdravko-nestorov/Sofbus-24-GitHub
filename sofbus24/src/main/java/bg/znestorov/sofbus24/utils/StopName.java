package bg.znestorov.sofbus24.utils;

import android.content.Context;
import android.text.TextUtils;

import java.util.regex.Pattern;

import bg.znestorov.sofbus24.main.R;

/**
 * The name of a stop and the small line under it, as the lists of stops show them. The ending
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
     * The small line under a name: the parts and, for a stop on request, "on request"
     */
    public static String getSmallLine(Context context, String originalName, String... parts) {
        String line = TextUtils.join(SEPARATOR, parts);
        return isOnRequest(originalName)
                ? line + SEPARATOR + context.getString(R.string.app_station_on_request) : line;
    }
}
