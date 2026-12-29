package bg.znestorov.sofbus24.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

/**
 * The live mode of a widget: for one hour its arrivals are loaded more often, and then it ends by
 * itself. It is saved apart from the data of the widget, so turning it on or off during a load
 * does not throw the result of the load away.
 */
class ArrivalsWidgetLive {

    static final long DURATION_MS = TimeUnit.HOURS.toMillis(1);
    /**
     * An alarm can't be sooner than after 5 seconds, so the mode ends a little earlier. Then the
     * widget never shows it as on after its end.
     */
    private static final long END_MARGIN_MS = TimeUnit.SECONDS.toMillis(5);

    private static final String KEY_END = "live_end_";
    private static final String KEY_BOOT = "live_boot_";
    /**
     * If the message that explains the mode is already shown. It is with the data of the widgets,
     * so it is not in the backup.
     */
    private static final String KEY_MESSAGE_SHOWN = "live_message_shown";

    private ArrivalsWidgetLive() {
    }

    /**
     * Get the time to the end of the live mode or 0 if it is off. The end is a time of a clock that
     * the user can't change. That clock starts again after a restart of the phone, so the number
     * of the start is saved with it. A widget that shows only the metro has no live mode.
     */
    static long getTimeLeft(Context context, int widgetId, ArrivalsWidgetData data) {
        long timeLeft = getSavedTimeLeft(context, widgetId);
        return timeLeft > 0 && !isMetroOnly(data) ? timeLeft : 0;
    }

    static boolean isMetroOnly(ArrivalsWidgetData data) {
        return data.station.isMetroStationByType() || data.lineType != null
                && VehicleTypeEnum.getStationTypeByVehicleType(data.lineType) == VehicleTypeEnum.METRO;
    }

    /**
     * Start the hour of the live mode. It does not start again while the mode is on. The first time
     * a message says what the mode does.
     */
    static void turnOn(Context context, int widgetId) {
        if (getSavedTimeLeft(context, widgetId) == 0) {
            ArrivalsWidget.getSettings(context).edit()
                    .putLong(KEY_END + widgetId, SystemClock.elapsedRealtime() + DURATION_MS)
                    .putInt(KEY_BOOT + widgetId, getBootCount(context))
                    .apply();
            showMessageOnce(context);
        }
    }

    private static void showMessageOnce(Context context) {
        SharedPreferences settings = ArrivalsWidget.getSettings(context);
        if (!settings.getBoolean(KEY_MESSAGE_SHOWN, false)) {
            settings.edit().putBoolean(KEY_MESSAGE_SHOWN, true).apply();
            // The application is in the background, so Android shows only a text of its own
            Toast.makeText(context, ArrivalsWidget.createLocalizedContext(context)
                    .getString(R.string.arrivals_widget_live_message), Toast.LENGTH_LONG).show();
        }
    }

    static void turnOff(Context context, int widgetId) {
        SharedPreferences.Editor editor = ArrivalsWidget.getSettings(context).edit();
        remove(editor, widgetId);
        editor.apply();
    }

    static void remove(SharedPreferences.Editor editor, int widgetId) {
        editor.remove(KEY_END + widgetId).remove(KEY_BOOT + widgetId);
    }

    private static long getSavedTimeLeft(Context context, int widgetId) {
        SharedPreferences settings = ArrivalsWidget.getSettings(context);
        long timeLeft = settings.getLong(KEY_END + widgetId, 0) - SystemClock.elapsedRealtime();
        boolean isOn = timeLeft > END_MARGIN_MS && timeLeft <= DURATION_MS
                && settings.getInt(KEY_BOOT + widgetId, -1) == getBootCount(context);

        return isOn ? timeLeft : 0;
    }

    private static int getBootCount(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

}
