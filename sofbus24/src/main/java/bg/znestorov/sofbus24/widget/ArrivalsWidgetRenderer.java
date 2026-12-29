package bg.znestorov.sofbus24.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.widget.ArrivalsWidgetData.Arrival;

/**
 * Draws the arrivals widget. The layout depends on the size of the widget and on the type of
 * the time, which is chosen in the settings of the application. All sizes are in dp.
 */
class ArrivalsWidgetRenderer {

    private static final int DEFAULT_WIDTH = 280;
    private static final int DEFAULT_HEIGHT = 233;

    /**
     * A vehicle, which is late, is shown for a minute more
     */
    static final long LATE_MS = TimeUnit.MINUTES.toMillis(1);

    /**
     * The width of a digit compared to the size of the text
     */
    private static final float DIGIT_WIDTH = 0.57f;
    private static final float SMALL_TEXT_DIGIT_WIDTH = 6.8f;
    private static final int LINE_TEXT_SIZE = 13;

    /**
     * The space between the minutes and the next vehicles in a tile
     */
    private static final int SIDE_MARGIN = 5;

    /**
     * The width of the icon in the small sizes together with the space after it
     */
    private static final int ICON_WIDTH = 14;

    /**
     * The width of the error sign and the padding after it. The usual padding is 9dp.
     */
    private static final int ERROR_WIDTH = 13;
    private static final int ERROR_PADDING = 2;

    /**
     * The width of a narrow widget without the number and the hour below the name: the paddings
     * and the arrow
     */
    private static final int NARROW_HEADER_CHROME = 44;

    /**
     * The width of a line and its direction. Only the first letters are enough for the metro,
     * because it goes in both directions.
     */
    private static final int MIN_DIRECTION_WIDTH = 85;
    private static final int MIN_METRO_DIRECTION_WIDTH = 38;

    private final Context context;
    private final ArrivalsWidgetData data;
    private final long now;
    private final List<List<Arrival>> lines;

    private final float fontScale;
    private final int widthDp;
    private final int width;
    private final int height;
    private final boolean isNarrow;
    private final boolean isSmall;
    private final boolean hasHeader;
    private final boolean hasErrorSign;
    private final boolean isArrivalTime;
    private final boolean isBothTimes;

    private int layoutId;
    private int columns;
    private int rows;

    ArrivalsWidgetRenderer(Context context, ArrivalsWidgetData data, Bundle options,
                           boolean isPortrait) {
        this.context = context;
        this.data = data;
        this.now = System.currentTimeMillis();

        String timeType = PreferenceManager.getDefaultSharedPreferences(context).getString(
                Constants.PREFERENCE_KEY_TIME_TYPE, Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE);
        this.isArrivalTime = Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL.equals(timeType);
        this.isBothTimes = !isArrivalTime
                && !Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE.equals(timeType);

        // The narrowest and highest size is the one in portrait orientation
        int optionsWidth = options.getInt(isPortrait ? AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
                : AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
        int optionsHeight = options.getInt(isPortrait ? AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                : AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);

        // Some launchers don't set the size. A larger text needs more space.
        this.fontScale = Math.max(1, context.getResources().getConfiguration().fontScale);
        this.widthDp = optionsWidth == 0 ? DEFAULT_WIDTH : optionsWidth;
        this.width = (int) (widthDp / fontScale);
        this.height = (int) ((optionsHeight == 0 ? DEFAULT_HEIGHT : optionsHeight) / fontScale);
        this.isNarrow = width < 150;
        this.isSmall = isNarrow || height < 130;
        this.hasHeader = height >= (isNarrow ? 115 : 68);

        this.lines = data.isTooOld(now) ? new ArrayList<>() : getLines();
        // Without the time in the header the old arrivals would look like new ones
        this.hasErrorSign = !hasHeader && data.errors > 0 && !isEmpty();

        selectLayout();
    }

    boolean isEmpty() {
        return lines.isEmpty();
    }

    /**
     * Create a widget without a station. A tap opens its settings.
     */
    static RemoteViews createChooseViews(Context context, int widgetId) {
        Intent intent = new Intent(context, ArrivalsWidgetActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.arrivals_widget);
        views.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, widgetId,
                intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        views.setTextViewText(R.id.arrivals_widget_text, context.getString(R.string.arrivals_widget_choose));

        // The views may be applied on the old ones
        views.removeAllViews(R.id.arrivals_widget_header);
        views.setViewVisibility(R.id.arrivals_widget_text, View.VISIBLE);
        views.setViewVisibility(R.id.arrivals_widget_rows, View.GONE);

        return views;
    }

    RemoteViews createViews(int widgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.arrivals_widget);
        // On Android 12+ the background and the icon follow the launcher together with the colors
        boolean isFixed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S;
        boolean isNight = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (isFixed) {
            views.setInt(android.R.id.background, "setBackgroundResource", isNight
                    ? R.drawable.arrivals_widget_background_dark : R.drawable.arrivals_widget_background_light);
        }
        setPadding(views, android.R.id.background, isSmall ? 9 : 5, isSmall ? 6 : 5,
                hasErrorSign ? ERROR_PADDING : isSmall ? 9 : 5);
        setPadding(views, R.id.arrivals_widget_header, isSmall ? 3 : 9, 0, isSmall ? 3 : 9);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        views.setOnClickPendingIntent(android.R.id.background,
                PendingIntent.getActivities(context, widgetId, createOpenIntents(), flags));

        // The views may be applied on the old ones, so they should be removed
        views.removeAllViews(R.id.arrivals_widget_header);
        if (hasHeader) {
            RemoteViews header = createHeader();
            if (isFixed) {
                header.setTextViewCompoundDrawablesRelative(R.id.arrivals_widget_refresh, 0, 0, isNight
                        ? R.drawable.arrivals_widget_refresh_dark : R.drawable.arrivals_widget_refresh_light, 0);
            }
            header.setOnClickPendingIntent(R.id.arrivals_widget_refresh, PendingIntent.getBroadcast(
                    context, widgetId, ArrivalsWidget.createRefreshIntent(context, widgetId), flags));
            views.addView(R.id.arrivals_widget_header, header);
        }

        views.setTextViewText(R.id.arrivals_widget_text, getText());
        setColor(views, R.id.arrivals_widget_text, "setTextColor", R.color.arrivals_widget_text);
        views.setViewVisibility(R.id.arrivals_widget_text, isEmpty() ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.arrivals_widget_rows, isEmpty() ? View.GONE : View.VISIBLE);

        views.removeAllViews(R.id.arrivals_widget_rows);
        for (int row = 0; row < rows && !isEmpty(); row++) {
            RemoteViews rowViews = new RemoteViews(context.getPackageName(), R.layout.arrivals_widget_row);
            for (int i = row * columns; i < (row + 1) * columns; i++) {
                // The missing lines take space too, so all items have the same size
                RemoteViews item = i < lines.size() ? createItem(lines.get(i), i == 0)
                        : new RemoteViews(context.getPackageName(), layoutId);
                item.setViewVisibility(R.id.arrivals_widget_item,
                        i < lines.size() ? View.VISIBLE : View.INVISIBLE);
                rowViews.addView(R.id.arrivals_widget_row, item);
            }
            if (hasErrorSign) {
                rowViews.addView(R.id.arrivals_widget_row, createErrorSign(row == 0));
            }
            views.addView(R.id.arrivals_widget_rows, rowViews);
        }

        return views;
    }

    /**
     * Get the text that is shown if there are no vehicles. It is shorter if there isn't enough space.
     */
    private String getText() {
        if (data.updatedAt == 0 || data.isTooOld(now)) {
            return context.getString(R.string.arrivals_widget_loading);
        }

        // All vehicles may have left after the last load
        String text = data.message != null ? data.message
                : context.getString(R.string.arrivals_widget_no_arrivals);
        String shortText = data.shortMessage != null ? data.shortMessage
                : context.getString(R.string.arrivals_widget_no_arrivals_short);

        // A letter takes about 7.5dp and a row 15dp. The ends of the rows are empty.
        double textRows = Math.ceil(text.length() * 7.5 / (width - 26)) + 1;
        int textHeight = height - 12 - (hasHeader ? isNarrow ? 29 : 22 : 0);
        return textRows * 15 > textHeight ? shortText : text;
    }

    /**
     * Group the vehicles by line, starting from the line that comes first. The trains in both
     * directions stop at the same metro station, so they are always separated. The directions of
     * the other vehicles differ only by their last station.
     */
    private List<List<Arrival>> getLines() {
        Map<String, List<Arrival>> groups = new LinkedHashMap<>();
        for (Arrival arrival : data.arrivals) {
            if (arrival.time >= now - LATE_MS) {
                String key = arrival.type + "|" + arrival.line
                        + (isMetro(arrival) ? "|" + arrival.direction : "");
                ArrivalsWidgetStation.addToGroup(groups, key, arrival);
            }
        }

        return new ArrayList<>(groups.values());
    }

    private static boolean isMetro(Arrival arrival) {
        return getIconId(arrival.type) == 0;
    }

    /**
     * Some vehicles of a line may have a different last station
     */
    private static boolean hasSameDirection(List<Arrival> vehicles) {
        for (Arrival vehicle : vehicles) {
            if (!vehicle.direction.equals(vehicles.get(0).direction)) {
                return false;
            }
        }

        return true;
    }

    private void selectLayout() {
        // The height without the title and the padding
        int bodyHeight = height - 35;
        boolean isList = false;
        if (isNarrow) {
            layoutId = R.layout.arrivals_widget_line;
            columns = 1;
            rows = height < 115 ? (height - 12) / 31 : (height - 41) / 36;
            isList = true;
        } else if (height < 130) {
            layoutId = R.layout.arrivals_widget_cell;
            columns = width < 250 ? 2 : width < 330 ? 3 : 4;
            // The direction of the metro doesn't fit next to the longer text of the time
            if (isArrivalTime && columns > 2 && !isEmpty() && isMetro(lines.get(0).get(0))
                    || data.hasSameNumbers && getSideWidth() < getIconAndLineWidth(lines)
                    || (hasErrorSign || isArrivalTime) && getSideWidth() < getIconAndLineWidth(lines) - ICON_WIDTH) {
                columns--;
            }
            rows = bodyHeight / 36;
        } else if (isArrivalTime) {
            layoutId = R.layout.arrivals_widget_time_tile;
            columns = width < 250 ? 1 : 2;
            rows = bodyHeight / (columns == 1 ? 38 : 49);
        } else {
            layoutId = R.layout.arrivals_widget_tile;
            columns = Math.min(5, (width - 10) / 66);
            rows = bodyHeight / 95;
        }
        rows = Math.max(1, rows);

        // The tiles are larger if there are less lines
        if (!isList && !isEmpty()) {
            rows = Math.min(rows, lines.size());
            columns = Math.min(columns, (lines.size() + rows - 1) / rows);
        }
    }

    /**
     * Open the station without its vehicles, so they are loaded there. A station that is already
     * opened by a widget is closed, because otherwise Android only shows it again.
     * <p>
     * The home screen is under it. The first intent is the same as the one of the application
     * icon, so an opened application only comes to the front and does not load its data again
     * (TaskStackBuilder would close it). If it is closed, Android creates the home screen when the
     * user goes back to it. The station takes the whole screen on the tablets too, because under a
     * dialog the home screen would be created at once.
     */
    private Intent[] createOpenIntents() {
        Intent home = Intent.makeMainActivity(new ComponentName(context, HomeScreenSelect.class))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Date updatedAt = new Date(data.updatedAt);
        Intent station = new Intent(context, ArrivalsWidgetStationActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_LOAD, true)
                .putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION, new VirtualBoardsStationEntity(
                        data.station, updatedAt, updatedAt, new ArrayList<>()));

        return new Intent[]{home, station};
    }

    private RemoteViews createHeader() {
        String number = data.station.getFormattedNumber();
        String updatedAt = data.updatedAt == 0 ? "" : getTime(data.updatedAt);
        RemoteViews views = new RemoteViews(context.getPackageName(), isNarrow
                ? R.layout.arrivals_widget_header_narrow : R.layout.arrivals_widget_header);
        views.setTextViewText(R.id.arrivals_widget_station, data.station.getName());
        setColor(views, R.id.arrivals_widget_station, "setTextColor", R.color.arrivals_widget_text);
        setColor(views, R.id.arrivals_widget_station_number, "setTextColor", R.color.arrivals_widget_secondary_text);
        setColor(views, R.id.arrivals_widget_refresh, "setTextColor", R.color.arrivals_widget_secondary_text);
        if (isNarrow) {
            views.setTextViewText(R.id.arrivals_widget_station_number, getNumberAndTime(number, updatedAt));
        } else {
            views.setTextViewText(R.id.arrivals_widget_station_number, number);
            views.setViewVisibility(R.id.arrivals_widget_station_number,
                    width < 200 ? View.GONE : View.VISIBLE);
            views.setTextViewText(R.id.arrivals_widget_refresh, updatedAt);
        }
        views.setContentDescription(R.id.arrivals_widget_refresh,
                context.getString(R.string.action_vb_time_refresh)
                        + (updatedAt.isEmpty() ? "" : ", " + updatedAt));

        return views;
    }

    /**
     * Get the second row of the head of a narrow widget. The hour is more important than the
     * number of the stop, so the number is left out if they don't fit together.
     */
    private String getNumberAndTime(String number, String updatedAt) {
        if (updatedAt.isEmpty()) {
            return number;
        }

        // There is never a place for the long numbers of the metro stations
        String both = number + " · " + updatedAt;
        boolean isFitting = number.length() <= 4
                && measureText(both, 11) <= toPixels(widthDp - NARROW_HEADER_CHROME);

        return isFitting ? both : updatedAt;
    }

    private float measureText(String text, int size) {
        Paint paint = new Paint();
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size,
                context.getResources().getDisplayMetrics()));
        return paint.measureText(text);
    }

    private float toPixels(int dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    /**
     * Create the sign that the shown arrivals are old. It takes space on all rows, so they look
     * the same.
     */
    private RemoteViews createErrorSign(boolean isVisible) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.arrivals_widget_error);
        setColor(views, R.id.arrivals_widget_error, "setColorFilter", R.color.arrivals_widget_text);
        views.setViewVisibility(R.id.arrivals_widget_error, isVisible ? View.VISIBLE : View.INVISIBLE);
        views.setContentDescription(R.id.arrivals_widget_error,
                data.shortMessage + ", " + getTime(data.updatedAt));

        return views;
    }

    /**
     * Fill the item of a line. The views that are missing in the layout are skipped.
     *
     * @param vehicles the vehicles of the line, starting from the soonest one
     */
    private RemoteViews createItem(List<Arrival> vehicles, boolean isFirst) {
        Arrival arrival = vehicles.get(0);
        int minutes = getMinutes(arrival);
        boolean isTile = layoutId == R.layout.arrivals_widget_tile;
        boolean isCell = layoutId == R.layout.arrivals_widget_cell;
        boolean isLine = layoutId == R.layout.arrivals_widget_line;
        boolean isTimeTile = layoutId == R.layout.arrivals_widget_time_tile;

        float size;
        int laterWidth;
        int laterLimit = 2;
        if (isTile) {
            laterWidth = (width - 10) / columns - 18;
            size = getTileTextSize(minutes, laterWidth);
        } else if (isTimeTile) {
            size = width < 330 ? 22 : 25;
            laterWidth = (width - 10) / columns - 28 - (int) (size * 2.6f);
        } else {
            size = isArrivalTime ? 15 : minutes > 99 ? 17 : isLine ? 21 : 20;
            laterWidth = getSideWidth();
            laterLimit = 1;
        }

        // The small sizes have no icons, but then only the color would distinguish the same numbers
        int iconId = getIconId(arrival.type);
        boolean hasIcon = iconId != 0 && (data.hasSameNumbers
                || !isLine && !(isCell && (width < 250 || isArrivalTime)))
                && (!hasErrorSign || getSideWidth() >= getIconAndLineWidth(lines));
        boolean hasTime = isBothTimes;
        float lineSize = LINE_TEXT_SIZE;
        if (isLine) {
            // They are on the same row. Without its last digit the number would be of another line, so
            // it is smaller if there isn't enough space. A letter may take as much as two digits.
            float rowWidth = getRowWidth(hasIcon);
            float digits = arrival.line.replaceAll("[^0-9]", "00").length() * DIGIT_WIDTH;
            lineSize = Math.min(lineSize, rowWidth / digits);
            laterWidth = (int) (rowWidth - lineSize * digits);
            hasTime &= laterWidth >= 2.5f * SMALL_TEXT_DIGIT_WIDTH;
        }

        // There is a place only for one of them next to the minutes
        String later;
        if (isTile) {
            int digits = String.valueOf(minutes).length();
            later = getSideMinutes(vehicles, laterWidth - digits * DIGIT_WIDTH * size - SIDE_MARGIN);
        } else if (isLine && (isArrivalTime || isBothTimes)) {
            later = "";
        } else if (isArrivalTime) {
            later = getLater(vehicles, true, laterLimit, laterWidth);
        } else if (isBothTimes) {
            later = getLater(vehicles, true, 1, laterWidth - 20);
        } else {
            later = getLater(vehicles, false, laterLimit, laterWidth);
        }

        RemoteViews views = new RemoteViews(context.getPackageName(), layoutId);
        int colorId = getColorId(arrival.type);
        setColor(views, R.id.arrivals_widget_background, "setColorFilter",
                isFirst ? getTintId(arrival.type) : R.color.arrivals_widget_tile);
        setColor(views, R.id.arrivals_widget_line, "setTextColor", colorId);
        // The colors of the texts and of their background should always be from the same mode
        setColor(views, R.id.arrivals_widget_minutes, "setTextColor", R.color.arrivals_widget_text);
        setColor(views, R.id.arrivals_widget_time, "setTextColor", R.color.arrivals_widget_text);
        setColor(views, R.id.arrivals_widget_later, "setTextColor", R.color.arrivals_widget_secondary_text);
        setColor(views, R.id.arrivals_widget_next_time, "setTextColor", R.color.arrivals_widget_secondary_text);
        setColor(views, R.id.arrivals_widget_direction, "setTextColor", R.color.arrivals_widget_secondary_text);
        views.setTextViewText(R.id.arrivals_widget_line, arrival.line);
        if (lineSize < LINE_TEXT_SIZE) {
            views.setTextViewTextSize(R.id.arrivals_widget_line, TypedValue.COMPLEX_UNIT_SP, lineSize);
        }

        views.setViewVisibility(R.id.arrivals_widget_icon, hasIcon ? View.VISIBLE : View.GONE);
        if (hasIcon) {
            views.setImageViewResource(R.id.arrivals_widget_icon, iconId);
            setColor(views, R.id.arrivals_widget_icon, "setColorFilter", colorId);
        }

        views.setTextViewText(R.id.arrivals_widget_minutes, isArrivalTime
                ? getTime(arrival.time) : String.valueOf(minutes));
        views.setTextViewTextSize(R.id.arrivals_widget_minutes, TypedValue.COMPLEX_UNIT_DIP, size);
        views.setTextViewText(R.id.arrivals_widget_time, getTime(arrival.time).substring(2));
        views.setViewVisibility(R.id.arrivals_widget_time,
                hasTime ? View.VISIBLE : View.GONE);
        views.setTextViewText(R.id.arrivals_widget_later, later);
        if (isTile) {
            views.setTextViewText(R.id.arrivals_widget_next_time,
                    getLater(vehicles, true, 2, laterWidth - 20));
            views.setViewVisibility(R.id.arrivals_widget_next_time,
                    isBothTimes ? View.VISIBLE : View.GONE);
        }
        // The next vehicles are more important, so the direction is only in the space after the line
        boolean hasSpace = isMetro(arrival) ? !isCell || laterWidth >= MIN_METRO_DIRECTION_WIDTH
                : !isLine && laterWidth >= MIN_DIRECTION_WIDTH && hasSameDirection(vehicles);
        views.setTextViewText(R.id.arrivals_widget_direction, arrival.direction);
        views.setViewVisibility(R.id.arrivals_widget_direction,
                hasSpace ? View.VISIBLE : View.GONE);
        views.setContentDescription(R.id.arrivals_widget_item,
                getDescription(vehicles, hasSpace || isMetro(arrival)));
        if (isCell || isTimeTile) {
            views.setViewVisibility(R.id.arrivals_widget_later,
                    later.isEmpty() ? View.GONE : View.VISIBLE);
        }

        return views;
    }

    /**
     * Get the width next to the minutes in the small sizes
     */
    private int getSideWidth() {
        int padding = 9 + (hasErrorSign ? ERROR_WIDTH + ERROR_PADDING : 9);
        return (width - padding) / columns - (isArrivalTime ? 53 : 43);
    }

    /**
     * Get the width for the number of the line and the text after it in the narrow sizes. A larger
     * font changes only the texts there, but not the minutes, the icon and the spaces.
     */
    private float getRowWidth(boolean hasIcon) {
        int padding = 9 + (hasErrorSign ? ERROR_WIDTH + ERROR_PADDING : 9);
        int minutesWidth = isArrivalTime ? 46 : 38;
        return width - (padding + minutesWidth + 8 + (hasIcon ? ICON_WIDTH : 0)) / fontScale;
    }

    /**
     * Get the width of the icon and the longest number of the lines
     */
    private static int getIconAndLineWidth(List<List<Arrival>> lines) {
        int length = 0;
        for (List<Arrival> vehicles : lines) {
            length = Math.max(length, vehicles.get(0).line.length());
        }

        return ICON_WIDTH + 8 * length;
    }

    /**
     * Get what a screen reader says for a line. The type of the vehicle is only an icon or a color
     * on the screen.
     */
    private String getDescription(List<Arrival> vehicles, boolean hasDirection) {
        Arrival arrival = vehicles.get(0);
        List<Integer> minutes = new ArrayList<>();
        List<String> times = new ArrayList<>();
        for (Arrival vehicle : vehicles.subList(0, Math.min(3, vehicles.size()))) {
            minutes.add(getMinutes(vehicle));
            times.add(getTime(vehicle.time));
        }

        String description = context.getString(getNameId(arrival.type)) + " " + arrival.line;
        if (hasDirection) {
            description += " " + context.getString(R.string.arrivals_widget_to, arrival.direction);
        }
        if (!isArrivalTime) {
            description += " " + context.getResources().getQuantityString(R.plurals.arrivals_widget_in_minutes,
                    minutes.get(minutes.size() - 1), TextUtils.join(", ", minutes));
        }
        if (isArrivalTime || isBothTimes) {
            description += " " + context.getString(R.string.arrivals_widget_at, TextUtils.join(", ", times));
        }

        return description;
    }

    /**
     * Get the largest size of the minutes, with which everything fits in a tile. It is the same
     * for one and two digits, so the tiles look the same.
     */
    private float getTileTextSize(int minutes, int contentWidth) {
        // The line and the padding take 28dp and the exact time 14dp more
        float contentHeight = (height - 35f) / rows - 28 - (isBothTimes ? 14 : 0);
        float digits = Math.max(2, String.valueOf(minutes).length()) * DIGIT_WIDTH;

        return Math.min(26, Math.min(contentHeight / 1.17f,
                (contentWidth - 2 * SMALL_TEXT_DIGIT_WIDTH - SIDE_MARGIN) / digits));
    }

    /**
     * Get the minutes of the next two vehicles, one below the other
     */
    private String getSideMinutes(List<Arrival> vehicles, float maxWidth) {
        StringBuilder side = new StringBuilder();
        for (int i = 1; i <= 2 && i < vehicles.size(); i++) {
            String minutes = String.valueOf(getMinutes(vehicles.get(i)));
            // There is always space only for two digits
            if (minutes.length() > 2 && maxWidth < minutes.length() * SMALL_TEXT_DIGIT_WIDTH) {
                break;
            }
            side.append(i == 1 ? "" : "\n").append(minutes);
        }

        return side.toString();
    }

    private int getMinutes(Arrival arrival) {
        return (int) Math.max(0, Math.ceil((arrival.time - now) / 60000.0));
    }

    /**
     * Get the vehicles after the first one, for which there is enough space
     */
    private String getLater(List<Arrival> vehicles, boolean isTime, int limit, int maxWidth) {
        String later = "";
        for (int i = 1; i <= limit && i < vehicles.size(); i++) {
            String text = isTime ? getShortTime(vehicles.get(i - 1), vehicles.get(i))
                    : String.valueOf(getMinutes(vehicles.get(i)));
            String longer = later.isEmpty() ? text : later + (isTime ? " " : ", ") + text;
            // The punctuation is two times narrower than the digits
            int digits = longer.replaceAll("[^0-9]", "").length();
            if ((digits + (longer.length() - digits) / 2f) * SMALL_TEXT_DIGIT_WIDTH > maxWidth) {
                break;
            }
            later = longer;
        }

        return later;
    }

    private static String getTime(long time) {
        return new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(time));
    }

    /**
     * Get only the minutes (":03"), because the hour is clear from the previous vehicle. It isn't
     * if the next one is after more than an hour.
     */
    private static String getShortTime(Arrival previous, Arrival arrival) {
        boolean isClear = arrival.time - previous.time < TimeUnit.HOURS.toMillis(1);
        return isClear ? getTime(arrival.time).substring(2) : getTime(arrival.time);
    }

    private void setPadding(RemoteViews views, int viewId, int start, int vertical, int end) {
        float density = context.getResources().getDisplayMetrics().density;
        int verticalPx = Math.round(vertical * density);
        views.setViewPadding(viewId, Math.round(start * density), verticalPx,
                Math.round(end * density), verticalPx);
    }

    /**
     * On Android 12+ the launcher changes the color itself when the dark mode is turned on
     */
    private void setColor(RemoteViews views, int viewId, String method, int colorId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColor(viewId, method, colorId);
        } else {
            views.setInt(viewId, method, context.getColor(colorId));
        }
    }

    /**
     * Get the icon of a type or 0 for the metro
     */
    static int getIconId(VehicleTypeEnum type) {
        switch (type) {
            case BUS:
                return R.drawable.arrivals_widget_bus;
            case TROLLEY:
                return R.drawable.arrivals_widget_trolley;
            case TRAM:
                return R.drawable.arrivals_widget_tram;
            default:
                return 0;
        }
    }

    /**
     * Get the name of a type
     */
    static int getNameId(VehicleTypeEnum type) {
        switch (type) {
            case BUS:
                return R.string.sch_search_tab_bus;
            case TROLLEY:
                return R.string.sch_search_tab_trolley;
            case TRAM:
                return R.string.sch_search_tab_tram;
            default:
                return R.string.sch_search_tab_metro;
        }
    }

    static int getColorId(VehicleTypeEnum type) {
        switch (type) {
            case BUS:
                return R.color.arrivals_widget_bus;
            case TROLLEY:
                return R.color.arrivals_widget_trolley;
            case TRAM:
                return R.color.arrivals_widget_tram;
            case METRO1:
                return R.color.arrivals_widget_metro_1;
            case METRO2:
                return R.color.arrivals_widget_metro_2;
            case METRO3:
                return R.color.arrivals_widget_metro_3;
            default:
                return R.color.arrivals_widget_metro_4;
        }
    }

    /**
     * Get the background of the first line
     */
    static int getTintId(VehicleTypeEnum type) {
        switch (type) {
            case BUS:
                return R.color.arrivals_widget_bus_tint;
            case TROLLEY:
                return R.color.arrivals_widget_trolley_tint;
            case TRAM:
                return R.color.arrivals_widget_tram_tint;
            case METRO1:
                return R.color.arrivals_widget_metro_1_tint;
            case METRO2:
                return R.color.arrivals_widget_metro_2_tint;
            case METRO3:
                return R.color.arrivals_widget_metro_3_tint;
            default:
                return R.color.arrivals_widget_metro_4_tint;
        }
    }

}
