package bg.znestorov.sofbus24.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.entity.VehicleEntity;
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
     * Older arrivals are not marked as live
     */
    static final long LIVE_DOT_MS = TimeUnit.MINUTES.toMillis(2);

    /**
     * The width of a digit compared to the size of the text
     */
    private static final float DIGIT_WIDTH = 0.57f;
    private static final float SMALL_TEXT_DIGIT_WIDTH = 6.8f;
    /**
     * A dash as wide as a digit
     */
    private static final String NO_MINUTES = "\u2013";

    private static final int LINE_TEXT_SIZE = 13;
    private static final int MESSAGE_TEXT_SIZE = 13;
    private static final int MIN_TEXT_SIZE = 11;

    /**
     * The space between the minutes and the next vehicles in a tile
     */
    private static final int SIDE_MARGIN = 5;

    /**
     * The width of the icon in the small sizes together with the space after it
     */
    private static final int ICON_WIDTH = 14;

    /**
     * The space from the left and the right edge of the widget to the letters and the cells. With
     * the space above the head it keeps them away from the round corners, which are up to 28dp.
     */
    private static final int SIDE_SPACE = 15;

    /**
     * A narrow widget with a large text gives a part of this space to the number of the line
     */
    private static final int MIN_SIDE_SPACE = 5;

    /**
     * The space after a cell of a low widget, the same as in its layout
     */
    private static final int CELL_PADDING = 2;

    /**
     * Added above and below the fields of two rows of cells, otherwise they nearly touch
     */
    private static final int CELL_ROW_SPACE = 2;

    /**
     * The width of the error sign and the space after it. A narrow widget has no place for the
     * whole space, and the sign is in the middle of the height, away from the corners.
     */
    private static final int ERROR_WIDTH = 13;
    private static final int ERROR_PADDING = 14;
    private static final int NARROW_ERROR_PADDING = 6;

    /**
     * From this width the words of the live mode say when it ends, and from the second one together
     * with its name. In a smaller widget they are only its name.
     */
    private static final int LIVE_WORDS_WIDTH = 300;
    private static final int LIVE_LONG_WIDTH = 360;

    /**
     * The button of the live mode without its words, and the space before it
     */
    private static final int LIVE_WORDS_SIDES = 25;
    private static final int LIVE_WORDS_SPACE = 8;

    /**
     * The field does not follow such a small difference between the words for on and off
     */
    private static final int LIVE_WORDS_SIMILAR = 4;

    /**
     * The space on both sides of the button when it has only the sign, up to the area of a tap
     */
    private static final int LIVE_SIGN_SPACE = 9;

    /**
     * The sign and the space on its both sides in the field, the same as in its layout
     */
    private static final int LIVE_SIGN_WIDTH = 16;
    private static final int LIVE_FIELD_PADDING = 7;

    /**
     * The width of the area of a tap on the sign or on the arrow
     */
    private static final int TOUCH_WIDTH = 48;

    /**
     * The sign is not shown if the name of the stop would have less than this width
     */
    private static final int MIN_NAME_WIDTH = 58;

    /**
     * The width of the arrow together with its space to the name in a narrow widget. The rest of
     * its area is over the name or over the empty end of the sign. It is the same as in the layout.
     */
    private static final int NARROW_ARROW_WIDTH = 20;

    /**
     * The width of a line and its direction. Only the first letters are enough for the metro,
     * because it goes in both directions.
     */
    private static final int MIN_DIRECTION_WIDTH = 85;
    private static final int MIN_METRO_DIRECTION_WIDTH = 38;

    private final Context context;
    private final ArrivalsWidgetData data;
    private final long now;
    private List<List<Arrival>> lines;

    private final float fontScale;
    private final int widthDp;
    private final int heightDp;
    private final int width;
    private final int height;
    private final boolean isNarrow;
    private final boolean isSmall;
    private final boolean hasHeader;
    private final boolean hasErrorSign;
    private final boolean isSavingBattery;
    private final boolean isArrivalTime;
    private final boolean isBothTimes;

    private int layoutId;
    private int columns;
    private int rows;
    private int sideSpace = SIDE_SPACE;
    private long liveLeft;
    /**
     * If another widget is for a different stop with the same name. Then the number of the stop is more
     * important than the words of the live mode.
     */
    boolean isNumberImportant;

    ArrivalsWidgetRenderer(Context context, ArrivalsWidgetData data, Bundle options,
                           boolean isPortrait) {
        this.context = context;
        this.data = data;
        this.now = System.currentTimeMillis();

        String timeType = PreferenceManager.getDefaultSharedPreferences(context).getString(
                Constants.PREFERENCE_KEY_TIME_TYPE, Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE);
        this.isSavingBattery = ArrivalsWidget.isSavingBattery(context);
        this.isArrivalTime = isSavingBattery
                || Constants.PREFERENCE_DEFAULT_VALUE_TIME_TYPE_ARRIVAL.equals(timeType);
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
        this.heightDp = optionsHeight == 0 ? DEFAULT_HEIGHT : optionsHeight;
        this.height = (int) (heightDp / fontScale);
        this.isNarrow = width < 150;
        this.isSmall = isNarrow || height < 130;
        this.hasHeader = height >= (isNarrow ? 115 : 68);

        // In the battery saver no new ones come, so each hour is useful until its vehicle leaves
        this.lines = data.isTooOld(now) && !isSavingBattery ? new ArrayList<>() : getLines();
        // Without the time in the header the old arrivals would look like new ones. In the battery saver the
        // next drawing may be after its end, so the sign is there from the start.
        this.hasErrorSign = !hasHeader && (data.errors > 0 || data.isTooOld(now) || isSavingBattery) && !isEmpty();

        selectLayout();
        if (!data.isByTime) {
            addMissingLines();
        }
        if (isNarrow) {
            fitSideSpace();
        }
        if (!data.isByTime) {
            // Only the shown lines, because they are the ones that come first
            Collections.sort(lines.subList(0, getShownCount()),
                    (first, second) -> toVehicle(first.get(0)).compareTo(toVehicle(second.get(0))));
        }
    }

    private static VehicleEntity toVehicle(Arrival arrival) {
        return new VehicleEntity(arrival.line, arrival.type, arrival.direction);
    }

    private int getShownCount() {
        return Math.min(rows * columns, lines.size());
    }

    /**
     * Keep the places of the chosen lines without expected vehicles. The other lines are more important, so
     * these get only the places after them.
     */
    private void addMissingLines() {
        List<List<Arrival>> expected = lines;
        List<List<Arrival>> all = new ArrayList<>(expected);
        for (ArrivalsWidgetData.Line line : data.lines) {
            boolean isExpected = false;
            for (List<Arrival> vehicles : expected) {
                isExpected |= line.isSame(vehicles.get(0).line, vehicles.get(0).type);
            }
            if (!isExpected) {
                all.add(Collections.singletonList(new Arrival(line)));
            }
        }
        if (isEmpty() || all.size() == expected.size()) {
            return;
        }

        int shownCount = getShownCount();
        lines = all;
        selectLayout();
        if (rows * columns < shownCount) {
            // The number of such a line is so wide that there are less columns
            lines = expected;
            selectLayout();
        }
    }

    /**
     * Get the place of the line that comes first. If several lines come in the same minute, it is the first
     * one of them.
     */
    private int getSoonest() {
        int soonest = 0;
        for (int i = 1; i < getShownCount(); i++) {
            if (lines.get(i).get(0).time < lines.get(soonest).get(0).time) {
                soonest = i;
            }
        }

        return soonest;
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
        views.setTextViewTextSize(R.id.arrivals_widget_text, TypedValue.COMPLEX_UNIT_SP, MESSAGE_TEXT_SIZE);

        // The views may be applied on the old ones
        float density = context.getResources().getDisplayMetrics().density;
        int padding = Math.round(12 * density);
        int textPadding = Math.round(4 * density);
        views.setViewPadding(android.R.id.background, padding, padding, padding, padding);
        views.setViewPadding(R.id.arrivals_widget_text, textPadding, 0, textPadding, 0);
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
        // In the battery saver nothing is loaded, but the hour goes on
        liveLeft = isSavingBattery ? 0 : ArrivalsWidgetLive.getTimeLeft(context, widgetId, data);
        setPaddings(views);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openIntent = PendingIntent.getActivities(context, widgetId, createOpenIntents(), flags);
        views.setOnClickPendingIntent(android.R.id.background, openIntent);

        // The views may be applied on the old ones, so they should be removed
        views.removeAllViews(R.id.arrivals_widget_header);
        if (hasHeader) {
            RemoteViews header = createHeader(widgetId);
            if (isFixed) {
                // "Right" and not "end": a home screen may measure the text before it knows where the
                // end is, and then there is no place for the hour next to the arrow
                header.setTextViewCompoundDrawables(R.id.arrivals_widget_refresh, 0, 0, isNight
                        ? R.drawable.arrivals_widget_refresh_dark : R.drawable.arrivals_widget_refresh_light, 0);
            }
            // In the battery saver only an opened application has internet
            header.setOnClickPendingIntent(R.id.arrivals_widget_refresh, isSavingBattery ? openIntent
                    : PendingIntent.getBroadcast(context, widgetId,
                    ArrivalsWidget.createRefreshIntent(context, widgetId), flags));
            views.addView(R.id.arrivals_widget_header, header);
        }

        views.setTextViewText(R.id.arrivals_widget_text, getText());
        setColor(views, R.id.arrivals_widget_text, "setTextColor", R.color.arrivals_widget_text);
        views.setViewVisibility(R.id.arrivals_widget_text, isEmpty() ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.arrivals_widget_rows, isEmpty() ? View.GONE : View.VISIBLE);

        views.removeAllViews(R.id.arrivals_widget_rows);
        int soonest = getSoonest();
        for (int row = 0; row < rows && !isEmpty(); row++) {
            RemoteViews rowViews = new RemoteViews(context.getPackageName(), R.layout.arrivals_widget_row);
            for (int i = row * columns; i < (row + 1) * columns; i++) {
                // The missing lines take space too, so all items have the same size
                RemoteViews item = i < lines.size() ? createItem(lines.get(i), i == soonest)
                        : new RemoteViews(context.getPackageName(), layoutId);
                item.setViewVisibility(R.id.arrivals_widget_item,
                        i < lines.size() ? View.VISIBLE : View.INVISIBLE);
                rowViews.addView(R.id.arrivals_widget_row, item);
            }
            if (hasErrorSign) {
                rowViews.addView(R.id.arrivals_widget_row, createErrorSign(row == 0));
            }
            if (layoutId == R.layout.arrivals_widget_cell && rows == 2) {
                setPadding(rowViews, R.id.arrivals_widget_row,
                        0, row * CELL_ROW_SPACE, 0, (1 - row) * CELL_ROW_SPACE);
            }
            views.addView(R.id.arrivals_widget_rows, rowViews);
        }

        return views;
    }

    /**
     * The head starts at the top of the widget, so its whole height can be tapped, and the rows get
     * the rest
     */
    private void setPaddings(RemoteViews views) {
        boolean isTiles = layoutId == R.layout.arrivals_widget_tile
                || layoutId == R.layout.arrivals_widget_time_tile;
        // The tiles have a margin and the cells of the low widgets have a padding after them
        int start = isTiles ? sideSpace - 3 : sideSpace;
        int end = hasErrorSign ? getErrorPadding() : layoutId == R.layout.arrivals_widget_cell
                ? sideSpace - CELL_PADDING : start;
        if (hasHeader) {
            int top = getHeadTop();
            // The lowest widgets need the whole space for their rows or their message
            int headerHeight = isNarrow ? 35 : 32;
            int rowsHeight = isEmpty() ? 36 : rows * 32;
            int bottom = Math.max(2, Math.min(layoutId == R.layout.arrivals_widget_cell ? 12 : 10,
                    height - top - headerHeight - rowsHeight));
            // The space above the head and after the arrow is a part of the buttons, so a tap there is for them
            setPadding(views, android.R.id.background, 0, 0, 0, bottom);
            setPadding(views, R.id.arrivals_widget_rows, start, 0, end, 0);
            int textSide = sideSpace;
            if (isEmpty()) {
                // The two rows of the head of a narrow widget grow with the font
                float headHeight = Math.max(toPixels(headerHeight),
                        isNarrow ? getLineHeight(13) + getLineHeight(MIN_TEXT_SIZE) : 0);
                textSide = fitText(views, toPixels(heightDp - top - bottom) - headHeight);
            }
            setPadding(views, R.id.arrivals_widget_text, textSide, 0, textSide, 0);
            // The letters and the drawing of the arrow have some empty space around them
            setPadding(views, R.id.arrivals_widget_header, sideSpace - 1, 0, 0, 0);
        } else {
            int vertical = isNarrow && !isEmpty()
                    ? Math.max(6, Math.min(11, (height - rows * 32) / 2)) : isSmall ? 6 : 5;
            // In a very low row the space gets smaller before anything is cut
            vertical = Math.max(0, Math.min(vertical, (heightDp - 32) / 2));
            setPadding(views, android.R.id.background, start, vertical, end, vertical);
            setPadding(views, R.id.arrivals_widget_rows, 0, 0, 0, 0);
            setPadding(views, R.id.arrivals_widget_text, 0, 0, 0, 0);
            if (isEmpty()) {
                int side = fitText(views, toPixels(heightDp - 2 * vertical));
                setPadding(views, android.R.id.background, side, vertical, side, vertical);
            }
        }
    }

    /**
     * The two rows of the head of a narrow widget are closer to its top. A larger font takes a part of the
     * space above the letters
     */
    private int getHeadTop() {
        return (isNarrow ? 8 : 2) + Math.round(3 * Math.max(0, fontScale - 1));
    }

    /**
     * Make the message of an empty widget closer to the sides or smaller, if otherwise one of its words would
     * be cut on two rows or its last row would be missing. The smallest widgets with a large font have no place
     * even then.
     *
     * @param textHeight in pixels
     * @return the space from the left and the right edge of the widget to the message
     */
    private int fitText(RemoteViews views, float textHeight) {
        String text = getText();
        int[][] choices = {{MESSAGE_TEXT_SIZE, sideSpace}, {MESSAGE_TEXT_SIZE, MIN_SIDE_SPACE},
                {MIN_TEXT_SIZE, sideSpace}, {MIN_TEXT_SIZE, MIN_SIDE_SPACE}};
        int[] chosen = choices[choices.length - 1];
        for (int[] choice : choices) {
            if (isTextWhole(text, choice[0], choice[1], textHeight)) {
                chosen = choice;
                break;
            }
        }
        views.setTextViewTextSize(R.id.arrivals_widget_text, TypedValue.COMPLEX_UNIT_SP, chosen[0]);

        return chosen[1];
    }

    private boolean isTextWhole(String text, int size, int side, float textHeight) {
        return hasRoomForWords(text, size, side) && StaticLayout.Builder.obtain(text, 0, text.length(),
                new TextPaint(createPaint(size)), getTextWidth(side)).build().getHeight() <= textHeight;
    }

    private boolean hasRoomForWords(String text, int size, int side) {
        Paint paint = createPaint(size);
        for (String word : text.split("\\s+")) {
            if (paint.measureText(word) > getTextWidth(side)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The width of the message in pixels
     */
    private int getTextWidth(int side) {
        return (int) (toPixels(widthDp) - 2 * Math.round(toPixels(side)));
    }

    /**
     * The height of a row of the head in pixels
     */
    private float getLineHeight(int size) {
        Paint.FontMetricsInt metrics = createPaint(size).getFontMetricsInt();
        return metrics.descent - metrics.ascent;
    }

    /**
     * Get the text that is shown if there are no vehicles. It is shorter if there isn't enough space.
     */
    private String getText() {
        // The battery saver may last for hours, so a message from before it says nothing about now
        if (isSavingBattery) {
            return getTapText();
        }
        if (data.updatedAt == 0 || data.isTooOld(now)) {
            return context.getString(R.string.arrivals_widget_loading);
        }

        // All vehicles may have left after the last load
        String text = data.message != null ? data.message
                : context.getString(R.string.arrivals_widget_no_arrivals);
        String shortText = data.shortMessage != null ? data.shortMessage
                : context.getString(R.string.arrivals_widget_no_arrivals_short);

        return isLongTextFitting(text) ? text : shortText;
    }

    /**
     * The message in the battery saver. The short one is for the widgets where the rows of the long one don't
     * fit, or where its longest word would be cut on two rows.
     */
    private String getTapText() {
        String text = context.getString(R.string.arrivals_widget_tap);
        return isLongTextFitting(text) ? text : context.getString(R.string.arrivals_widget_tap_short);
    }

    /**
     * Whether the rows of a long message fit and none of its words is cut on two rows
     */
    private boolean isLongTextFitting(String text) {
        return !hasTooManyRows(text) && hasRoomForWords(text, MESSAGE_TEXT_SIZE, sideSpace);
    }

    private boolean hasTooManyRows(String text) {
        // A letter takes about 7.5dp and a row 15dp. The ends of the rows are empty.
        double textRows = Math.ceil(text.length() * 7.5 / (width - 2 * sideSpace)) + 1;
        int textHeight = height - (hasHeader ? isNarrow ? 52 : 46 : 12);
        return textRows * 15 > textHeight;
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
            rows = Math.max(1, bodyHeight / 36);
            // The direction of the metro doesn't fit next to the longer text of the time
            if (isArrivalTime && columns > 2 && !isEmpty() && isMetro(lines.get(0).get(0))
                    || data.hasSameNumbers && getSideWidth() < getIconAndLineWidth(lines)
                    || (hasErrorSign || isArrivalTime) && getSideWidth() < getIconAndLineWidth(lines) - ICON_WIDTH) {
                columns--;
            }
            // The estimates above keep the space between the columns. A number that is still wider than its
            // place is measured here, because without its last character it is of another line. Only the
            // icons that tell the same numbers apart keep their place.
            while (columns > 1 && !areNumbersWhole(data.hasSameNumbers)) {
                columns--;
            }
        } else if (isArrivalTime) {
            layoutId = R.layout.arrivals_widget_time_tile;
            columns = width < 250 ? 1 : 2;
            rows = Math.max(1, bodyHeight / 49);
            if (columns == 2 && !areNumbersWhole(data.hasSameNumbers)) {
                columns = 1;
            }
            rows = bodyHeight / (columns == 1 ? 38 : 49);
        } else {
            layoutId = R.layout.arrivals_widget_tile;
            columns = Math.min(5, (width - 2 * SIDE_SPACE + 6) / 62);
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
     * The number of a line in a narrow widget is smaller if it doesn't fit, but it is not smaller
     * than the smallest text, while there is a space at the sides that it can take. The hour in the
     * head takes a part of this space too, because it is never cut.
     */
    private void fitSideSpace() {
        for (int i = 0; i < Math.min(rows, lines.size()); i++) {
            Arrival arrival = lines.get(i).get(0);
            boolean hasIcon = data.hasSameNumbers && getIconId(arrival.type) != 0;
            // The same counting as in getRowWidth()
            int free = (int) ((width - MIN_TEXT_SIZE * getDigits(arrival.line)) * fontScale)
                    - (isArrivalTime ? 44 : 32) - 7 - (hasIcon ? ICON_WIDTH : 0);
            int space = hasErrorSign ? free - ERROR_WIDTH - getErrorPadding() : free / 2;
            sideSpace = Math.max(MIN_SIDE_SPACE, Math.min(sideSpace, space));
        }
        if (hasHeader && data.updatedAt > 0) {
            float hourWidth = measureText(getTime(data.updatedAt), 11) / toPixels(1);
            // 1dp is spare, because the paddings are rounded to whole pixels
            int space = (int) (widthDp + 3 - NARROW_ARROW_WIDTH - hourWidth) / 2;
            sideSpace = Math.max(MIN_SIDE_SPACE, Math.min(sideSpace, space));
        }
    }

    /**
     * Get the width of a number of a line compared to the size of its text. A letter may take as
     * much as two digits.
     */
    private static float getDigits(String line) {
        return line.replaceAll("[^0-9]", "00").length() * DIGIT_WIDTH;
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

    private RemoteViews createHeader(int widgetId) {
        // The metro stations have only an inner number, and nobody knows it
        String number = data.station.isMetroStationByType() ? context.getString(R.string.sch_search_tab_metro)
                : data.station.getFormattedNumber();
        String updatedAt = data.updatedAt == 0 ? "" : getTime(data.updatedAt);
        RemoteViews views = new RemoteViews(context.getPackageName(), isNarrow
                ? R.layout.arrivals_widget_header_narrow : R.layout.arrivals_widget_header);
        views.setTextViewText(R.id.arrivals_widget_station, getStationName());
        setColor(views, R.id.arrivals_widget_station, "setTextColor", R.color.arrivals_widget_text);
        setColor(views, R.id.arrivals_widget_station_number, "setTextColor", R.color.arrivals_widget_secondary_text);
        setColor(views, R.id.arrivals_widget_refresh, "setTextColor", R.color.arrivals_widget_secondary_text);
        boolean hasSign = hasLiveSign(updatedAt);
        boolean hasWords = hasLiveWords(number, updatedAt);
        if (isNarrow) {
            views.setTextViewText(R.id.arrivals_widget_station_number,
                    getNumberAndTime(number, updatedAt, hasSign));
        } else {
            views.setTextViewText(R.id.arrivals_widget_station_number, number);
            views.setViewVisibility(R.id.arrivals_widget_station_number,
                    width < 200 || hasSign && !isNumberFitting(number, updatedAt, hasWords) ? View.GONE : View.VISIBLE);
            views.setTextViewText(R.id.arrivals_widget_refresh, updatedAt);
        }
        // The space before the hour. The sign without words has its own space
        int refreshStart = hasSign ? hasWords ? 8 : 0 : isNarrow ? 0 : 4;
        if (hasSign) {
            views.addView(R.id.arrivals_widget_live_place, createLiveSign(widgetId, hasWords));
        }
        // Each part is rounded alone, so the parts of the head stay on the same pixels
        int top = toWholePixels(getHeadTop());
        int end = toWholePixels(sideSpace - 3);
        views.setViewPadding(R.id.arrivals_widget_title_block, 0, top, 0, 0);
        views.setViewPadding(R.id.arrivals_widget_refresh, toWholePixels(refreshStart),
                top + (isNarrow ? 0 : toWholePixels(1)), end, 0);
        views.setInt(R.id.arrivals_widget_refresh, "setMinWidth", toWholePixels(TOUCH_WIDTH) + end);
        views.setInt(R.id.arrivals_widget_refresh, "setMinHeight", toWholePixels(isNarrow ? 35 : 32) + top);
        views.setContentDescription(R.id.arrivals_widget_refresh,
                context.getString(isSavingBattery ? R.string.vb_time_title : R.string.action_vb_time_refresh)
                        + (updatedAt.isEmpty() ? "" : ", " + updatedAt));

        return views;
    }

    private String getStationName() {
        return data.getStationName(context);
    }

    /**
     * Get the second row of the head of a narrow widget. The hour is more important than the
     * number of the stop, so the number is left out if they don't fit together.
     */
    private String getNumberAndTime(String number, String updatedAt, boolean hasSign) {
        if (updatedAt.isEmpty()) {
            return number;
        }

        String both = number + " · " + updatedAt;
        int arrowWidth = hasSign ? 2 * TOUCH_WIDTH : NARROW_ARROW_WIDTH;
        boolean isFitting = measureText(both, 11) <= toPixels(widthDp - 2 * sideSpace + 4 - arrowWidth);

        return isFitting ? both : updatedAt;
    }

    /**
     * The sign needs a head and a place for two areas of a tap next to the name
     */
    private boolean hasLiveSign(String updatedAt) {
        return hasHeader && !isSavingBattery && !ArrivalsWidgetLive.isMetroOnly(data)
                && getNameAndSignWidth(updatedAt) - toPixels(TOUCH_WIDTH) >= toPixels(MIN_NAME_WIDTH);
    }

    /**
     * Get the width that is left for the name, the number and the sign of the live mode
     */
    private float getNameAndSignWidth(String updatedAt) {
        // The space before the hour, the one after it and the arrow
        float arrowWidth = isNarrow ? toPixels(TOUCH_WIDTH) : Math.max(toPixels(TOUCH_WIDTH),
                toPixels(8 + 5 + 16) + measureText(updatedAt, 12));
        return toPixels(widthDp - 2 * sideSpace + 4) - arrowWidth;
    }

    /**
     * The number is left out if it doesn't fit next to the name and the sign of the live mode. The
     * sign takes the same width when it is on and off, so turning it on moves nothing else.
     */
    private boolean isNumberFitting(String number, String updatedAt, boolean hasWords) {
        float signWidth = hasWords ? getLiveWordsWidth() : toPixels(TOUCH_WIDTH);
        return measureName(getStationName()) + toPixels(5) + measureText(number, 12)
                <= getNameAndSignWidth(updatedAt) - signWidth;
    }

    /**
     * The button has words if the name of the stop is whole next to them. A wide widget has them
     * also next to a name that is too long even for the sign alone. If the number is important, the
     * words are left out when only without them it has a place. It is the same when the mode is on
     * and off.
     */
    private boolean hasLiveWords(String number, String updatedAt) {
        if (isNarrow || isNumberImportant && width >= 200 && !isNumberFitting(number, updatedAt, true)
                && isNumberFitting(number, updatedAt, false)) {
            return false;
        }

        float nameSpace = getNameAndSignWidth(updatedAt) - measureName(getStationName()) - 1;
        return nameSpace >= getLiveWordsWidth()
                || width >= LIVE_WORDS_WIDTH && nameSpace < toPixels(TOUCH_WIDTH);
    }

    /**
     * Get the width of the button with its longest words and the space before it
     */
    private float getLiveWordsWidth() {
        return Math.max(toPixels(TOUCH_WIDTH), toPixels(LIVE_WORDS_SPACE + LIVE_WORDS_SIDES)
                + measureStrongText(getLongestLiveWords(), 12));
    }

    /**
     * Create the button of the live mode: a round field with words, or only with the sign if there
     * is no place for them. A tap turns the mode on or off.
     */
    private RemoteViews createLiveSign(int widgetId, boolean hasWords) {
        boolean isLive = liveLeft > 0;
        String until = getTime(now + liveLeft);
        int colorId = isLive ? R.color.arrivals_widget_metro_3 : R.color.arrivals_widget_secondary_text;
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.arrivals_widget_live);
        setColor(views, R.id.arrivals_widget_live_background, "setColorFilter",
                isLive ? R.color.arrivals_widget_metro_3_tint : R.color.arrivals_widget_tile);
        setColor(views, R.id.arrivals_widget_live_sign, "setColorFilter", colorId);
        if (hasWords) {
            views.setImageViewResource(R.id.arrivals_widget_live_sign, isLive
                    ? R.drawable.arrivals_widget_live_words_on : R.drawable.arrivals_widget_live_words_off);
            views.setTextViewText(R.id.arrivals_widget_live_words, isLive ? getLiveWords(until)
                    : context.getString(R.string.arrivals_widget_live));
            views.setViewVisibility(R.id.arrivals_widget_live_words, View.VISIBLE);
            setColor(views, R.id.arrivals_widget_live_words, "setTextColor", colorId);
            // Both are there on two rows, so the view itself finds the longer one
            String bothWords = context.getString(R.string.arrivals_widget_live) + "\n" + getLiveWords("00:00");
            views.setTextViewText(R.id.arrivals_widget_live_space, bothWords);
            views.setViewVisibility(R.id.arrivals_widget_live_space, View.INVISIBLE);
            if (areLiveWordsSimilar()) {
                views.setTextViewText(R.id.arrivals_widget_live_words_space, bothWords);
                views.setViewVisibility(R.id.arrivals_widget_live_words_space, View.INVISIBLE);
            }
            // The same as in the layout of the words, so both have one middle line
            setPadding(views, R.id.arrivals_widget_live_sign, 0, 1, 0, 0);
            setPadding(views, R.id.arrivals_widget_live, LIVE_WORDS_SPACE, getHeadTop(), 0, 0);
        } else {
            views.setImageViewResource(R.id.arrivals_widget_live_sign, isLive
                    ? R.drawable.arrivals_widget_live_on : R.drawable.arrivals_widget_live_off);
            // In a narrow widget the area of the arrow is over the end of this one
            // The rest up to the whole width, because the parts are rounded to whole pixels
            int start = toWholePixels(LIVE_SIGN_SPACE);
            int end = toWholePixels(isNarrow ? 2 * TOUCH_WIDTH - NARROW_ARROW_WIDTH : TOUCH_WIDTH)
                    - start - 2 * toWholePixels(LIVE_FIELD_PADDING) - toWholePixels(LIVE_SIGN_WIDTH);
            views.setViewPadding(R.id.arrivals_widget_live, start, toWholePixels(getHeadTop()), end, 0);
        }
        views.setContentDescription(R.id.arrivals_widget_live, isLive
                ? context.getString(R.string.arrivals_widget_live_on_description, until)
                : context.getString(R.string.arrivals_widget_live_off_description));
        views.setOnClickPendingIntent(R.id.arrivals_widget_live, PendingIntent.getBroadcast(context, widgetId,
                ArrivalsWidget.createLiveIntent(context, widgetId, !isLive),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        return views;
    }

    /**
     * Get the words of the sign when the live mode is on
     */
    private String getLiveWords(String until) {
        if (width < LIVE_WORDS_WIDTH) {
            return context.getString(R.string.arrivals_widget_live);
        }

        String words = context.getString(R.string.arrivals_widget_live_until, until);
        return width < LIVE_LONG_WIDTH ? words
                : context.getString(R.string.arrivals_widget_live) + " " + words;
    }

    /**
     * Then the field has the same width for both, because a change of a pixel or two looks like a mistake
     */
    private boolean areLiveWordsSimilar() {
        return Math.abs(measureStrongText(context.getString(R.string.arrivals_widget_live), 12)
                - measureStrongText(getLiveWords("00:00"), 12)) <= toPixels(LIVE_WORDS_SIMILAR);
    }

    private String getLongestLiveWords() {
        String off = context.getString(R.string.arrivals_widget_live);
        String on = getLiveWords("00:00");
        return measureStrongText(on, 12) > measureStrongText(off, 12) ? on : off;
    }

    /**
     * Mark the soonest time of a live widget, while its arrivals are new
     */
    private void showLiveDot(RemoteViews views, boolean isSoonest) {
        long age = now - data.updatedAt;
        boolean isShown = isSoonest && liveLeft > 0 && data.errors == 0 && age >= 0 && age <= LIVE_DOT_MS;
        views.setViewVisibility(R.id.arrivals_widget_live_dot, isShown ? View.VISIBLE : View.GONE);
        setColor(views, R.id.arrivals_widget_live_dot, "setColorFilter", R.color.arrivals_widget_metro_3);
    }

    private float measureText(String text, int size) {
        return createLayoutPaint(size).measureText(text);
    }

    private float measureName(String text) {
        return measureStrongText(text, 13);
    }

    private float measureStrongText(String text, int size) {
        return createStrongPaint(createLayoutPaint(size).getTextSize()).measureText(text);
    }

    /**
     * The paint of the medium font of the names and the numbers, with a size in pixels
     */
    private static Paint createStrongPaint(float textSize) {
        Paint paint = new Paint();
        paint.setTextSize(textSize);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return paint;
    }

    /**
     * The paint of a text whose size is in a layout. There the size is rounded to whole pixels, so
     * without this a text that seems to fit may be cut.
     */
    private Paint createLayoutPaint(int size) {
        Paint paint = createPaint(size);
        paint.setTextSize(Math.round(paint.getTextSize()));
        return paint;
    }

    private Paint createPaint(float size) {
        Paint paint = new Paint();
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size,
                context.getResources().getDisplayMetrics()));
        return paint;
    }

    private float toPixels(int dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    private int toWholePixels(int dp) {
        return Math.round(toPixels(dp));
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
                (data.shortMessage == null || isSavingBattery ? "" : data.shortMessage + ", ")
                        + context.getString(R.string.vb_time_current_time, getTime(data.updatedAt)));

        return views;
    }

    /**
     * Fill the item of a line. The views that are missing in the layout are skipped.
     *
     * @param vehicles  the vehicles of the line, starting from the soonest one
     * @param isSoonest if this line comes before the other ones
     */
    private RemoteViews createItem(List<Arrival> vehicles, boolean isSoonest) {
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
            laterWidth = (width - 2 * SIDE_SPACE + 6) / columns - 18;
            size = getTileTextSize(minutes, laterWidth);
        } else if (isTimeTile) {
            size = getMinutesSize(arrival);
            laterWidth = (width - 2 * SIDE_SPACE + 6) / columns - 31 - (int) (size * 2.6f);
        } else {
            size = getMinutesSize(arrival);
            laterWidth = getSideWidth();
            laterLimit = 1;
        }

        // The small sizes have no icons, but then only the color would distinguish the same numbers. Without
        // a place for all numbers with their icons the cells and the tiles with the time have no icons.
        int iconId = getIconId(arrival.type);
        boolean hasIcon = iconId != 0 && (data.hasSameNumbers
                || !isLine && !(isCell && (width < 250 || isArrivalTime)))
                && (!hasErrorSign || getSideWidth() >= getIconAndLineWidth(lines))
                && (isTile || isLine || areNumbersWhole(true));
        boolean hasTime = isBothTimes && !arrival.isMissing();
        float lineSize = LINE_TEXT_SIZE;
        if (isLine) {
            // They are on the same row. Without its last digit the number would be of another line, so
            // it is smaller if there isn't enough space.
            float rowWidth = getRowWidth(hasIcon);
            float digits = getDigits(arrival.line);
            lineSize = Math.min(lineSize, rowWidth / digits);
            laterWidth = (int) (rowWidth - lineSize * digits);
            hasTime &= laterWidth >= 2.5f * SMALL_TEXT_DIGIT_WIDTH;
        }

        // The widths above are estimates of how much to show. The texts are also measured, so none is cut.
        float space = isTile ? Float.MAX_VALUE : getColumnWidth(arrival);
        if (isLine) {
            // The number is before them, and there is a space between it and the later vehicles
            space -= (hasIcon ? getIconWidth() : 0) + toWholePixels(4) + Math.ceil(createStrongPaint(
                    lineSize < LINE_TEXT_SIZE ? createPaint(lineSize).getTextSize()
                            : createLayoutPaint(LINE_TEXT_SIZE).getTextSize()).measureText(arrival.line));
        }
        // In a cell there is a space after the next time
        String time = hasTime ? getTime(arrival.time).substring(2) : "";
        float timeWidth = (float) Math.ceil(createStrongPaint(createLayoutPaint(12).getTextSize())
                .measureText(time)) + (isCell ? toWholePixels(3) : 0);
        hasTime &= isTile || timeWidth <= space;
        if (hasTime && isCell) {
            space -= timeWidth;
        }

        // There is a place only for one of them next to the minutes
        String later;
        if (isTile) {
            int digits = String.valueOf(minutes).length();
            later = getSideMinutes(vehicles, laterWidth - digits * DIGIT_WIDTH * size - SIDE_MARGIN);
        } else if (isLine && (isArrivalTime || isBothTimes)) {
            later = "";
        } else if (isArrivalTime) {
            later = getLater(vehicles, true, laterLimit, laterWidth, space);
        } else if (isBothTimes) {
            later = getLater(vehicles, true, 1, laterWidth - 20, space);
        } else {
            later = getLater(vehicles, false, laterLimit, laterWidth, space);
        }

        RemoteViews views = new RemoteViews(context.getPackageName(), layoutId);
        int colorId = getColorId(arrival.type);
        setColor(views, R.id.arrivals_widget_background, "setColorFilter",
                isSoonest ? getTintId(arrival.type) : R.color.arrivals_widget_tile);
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

        views.setTextViewText(R.id.arrivals_widget_minutes, getMinutesText(arrival));
        views.setTextViewTextSize(R.id.arrivals_widget_minutes, TypedValue.COMPLEX_UNIT_DIP, size);
        views.setTextViewText(R.id.arrivals_widget_time, time);
        views.setViewVisibility(R.id.arrivals_widget_time,
                hasTime ? View.VISIBLE : View.GONE);
        views.setTextViewText(R.id.arrivals_widget_later, later);
        if (isLine) {
            // An empty text of a larger size would move the number of the line out of the middle
            views.setViewVisibility(R.id.arrivals_widget_later,
                    later.length() == 0 && !hasTime ? View.GONE : View.VISIBLE);
            if (lineSize < LINE_TEXT_SIZE) {
                // The letters of a smaller text are higher, so the minutes are not moved down
                setPadding(views, R.id.arrivals_widget_minutes, 3, 0, 3, 0);
            }
        }
        if (arrival.isMissing() && (isCell || isLine)) {
            int fieldSpace = getMinutesWidth(arrival) - measureMinutes(arrival, NO_MINUTES);
            views.setViewPadding(R.id.arrivals_widget_minutes, fieldSpace / 2, 0, fieldSpace - fieldSpace / 2, 0);
        }
        if (isTile) {
            if (fontScale > 1) {
                // A larger font and a narrow tile leave the minutes too high
                setPadding(views, R.id.arrivals_widget_minutes, 0, 1, 0, 0);
            }
            views.setTextViewText(R.id.arrivals_widget_next_time,
                    getLater(vehicles, true, 2, laterWidth - 20, Float.MAX_VALUE));
            views.setViewVisibility(R.id.arrivals_widget_next_time,
                    isBothTimes ? View.VISIBLE : View.GONE);
            if (!isBothTimes) {
                // Without the exact time the minutes go down, so they are in the middle of the space
                // under the line. The line has an empty space below its letters.
                setPadding(views, R.id.arrivals_widget_tile_content, 7, 8, 5,
                        Math.round(3 * fontScale) - 1);
            }
        }
        // The next vehicles are more important, so the direction is only in the space after the line
        boolean hasSpace = !arrival.isMissing() && (isMetro(arrival)
                ? !isCell || laterWidth >= MIN_METRO_DIRECTION_WIDTH
                : !isLine && laterWidth >= MIN_DIRECTION_WIDTH && hasSameDirection(vehicles));
        views.setTextViewText(R.id.arrivals_widget_direction, arrival.direction);
        views.setViewVisibility(R.id.arrivals_widget_direction,
                hasSpace ? View.VISIBLE : View.GONE);
        views.setContentDescription(R.id.arrivals_widget_item,
                getDescription(vehicles, hasSpace || isMetro(arrival), isSoonest && getShownCount() > 1));
        if (isCell || isTimeTile) {
            views.setViewVisibility(R.id.arrivals_widget_later,
                    later.isEmpty() ? View.GONE : View.VISIBLE);
        }
        showLiveDot(views, isSoonest);

        return views;
    }

    private int getErrorPadding() {
        return isNarrow ? NARROW_ERROR_PADDING : ERROR_PADDING;
    }

    /**
     * Get the width next to the minutes in the small sizes
     */
    private int getSideWidth() {
        int padding = SIDE_SPACE + (hasErrorSign ? ERROR_WIDTH + getErrorPadding() : SIDE_SPACE - CELL_PADDING);
        // The cell has its padding, the minutes and the space after them
        return (width - padding) / columns - CELL_PADDING - (isArrivalTime ? 46 : 35);
    }

    /**
     * Get the width for the number of the line and the text after it in the narrow sizes. A larger
     * font changes only the texts there, but not the minutes, the icon and the spaces.
     */
    private float getRowWidth(boolean hasIcon) {
        int padding = sideSpace + (hasErrorSign ? ERROR_WIDTH + getErrorPadding() : sideSpace);
        int minutesWidth = isArrivalTime ? 44 : 32;
        return width - (padding + minutesWidth + 7 + (hasIcon ? ICON_WIDTH : 0)) / fontScale;
    }

    /**
     * Get the size of the text of the minutes in dp, in all sizes but the large tiles
     */
    private int getMinutesSize(Arrival arrival) {
        if (layoutId == R.layout.arrivals_widget_time_tile) {
            return width < 270 ? 20 : width < 330 ? 22 : 25;
        }

        return isArrivalTime ? 15 : getMinutes(arrival) > 99 ? 17 : 20;
    }

    /**
     * Get the width in pixels of the field of the minutes, or of their text in a tile without a field for them
     */
    private int getMinutesWidth(Arrival arrival) {
        // The field of a dash is as wide as the ones of the hours, so the numbers of the lines are in a column
        int textWidth = measureMinutes(arrival, arrival.isMissing() && isArrivalTime ? "00:00" : getMinutesText(arrival));
        if (layoutId == R.layout.arrivals_widget_time_tile) {
            return textWidth;
        }

        // The field has a padding around the text and a smallest width. In the low rows it is wider, so
        // the dot of the live mode does not touch the digits.
        return Math.max(toWholePixels(layoutId == R.layout.arrivals_widget_line ? 34 : 32), textWidth + 2 * toWholePixels(3));
    }

    private int measureMinutes(Arrival arrival, String text) {
        return (int) Math.ceil(createStrongPaint(toPixels(getMinutesSize(arrival))).measureText(text));
    }

    /**
     * Get the width in pixels that is left next to the minutes, for the number of the line and the texts after
     * it. The spaces are the same as in setPaddings() and in the layouts.
     */
    private int getColumnWidth(Arrival arrival) {
        boolean isTimeTile = layoutId == R.layout.arrivals_widget_time_tile;
        boolean isCell = layoutId == R.layout.arrivals_widget_cell;
        int start = isTimeTile ? sideSpace - 3 : sideSpace;
        int end = hasErrorSign ? getErrorPadding() : isCell ? sideSpace - CELL_PADDING : start;
        int rowWidth = toWholePixels(widthDp) - toWholePixels(start) - toWholePixels(end)
                - (hasErrorSign ? toWholePixels(ERROR_WIDTH) : 0);
        int itemWidth = rowWidth / columns - getMinutesWidth(arrival);
        if (isTimeTile) {
            // The margins and the paddings of the tile
            return itemWidth - 2 * toWholePixels(3) - toWholePixels(7) - toWholePixels(12);
        }

        // The space after the minutes, and the one after a cell
        return itemWidth - toWholePixels(3) - (isCell ? toWholePixels(CELL_PADDING) : 0);
    }

    /**
     * Get the width in pixels of an icon and its space
     */
    private int getIconWidth() {
        return toWholePixels(layoutId == R.layout.arrivals_widget_time_tile ? 12 : 11) + toWholePixels(3);
    }

    /**
     * Whether the number of each shown line has a place next to its minutes, with its icon if asked
     */
    private boolean areNumbersWhole(boolean withIcons) {
        int textSize = layoutId == R.layout.arrivals_widget_time_tile ? 13 : 12;
        Paint paint = createStrongPaint(createLayoutPaint(textSize).getTextSize());
        for (int i = 0; i < Math.min(rows * columns, lines.size()); i++) {
            Arrival arrival = lines.get(i).get(0);
            int iconWidth = withIcons && !isMetro(arrival) ? getIconWidth() : 0;
            if (iconWidth + Math.ceil(paint.measureText(arrival.line)) > getColumnWidth(arrival)) {
                return false;
            }
        }

        return true;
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
     * on the screen, and the soonest line is only in another color.
     */
    private String getDescription(List<Arrival> vehicles, boolean hasDirection, boolean isSoonest) {
        Arrival arrival = vehicles.get(0);
        if (arrival.isMissing()) {
            return context.getString(getNameId(arrival.type)) + " " + arrival.line + ": "
                    + context.getString(R.string.arrivals_widget_no_arrivals_short);
        }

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

        return isSoonest ? description + ", " + context.getString(R.string.arrivals_widget_soonest) : description;
    }

    /**
     * Get the largest size of the minutes, with which everything fits in a tile. It is the same
     * for one and two digits, so the tiles look the same.
     */
    private float getTileTextSize(int minutes, int contentWidth) {
        // The line and the padding take 28dp and the exact time 14dp more
        float contentHeight = (height - 44f) / rows - 28 - (isBothTimes ? 14 : 0);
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
        return arrival.isMissing() ? 0 : (int) Math.max(0, Math.ceil((arrival.time - now) / 60000.0));
    }

    /**
     * Get the large text of a line: the minutes, the hour or a dash if it has no expected vehicles
     */
    private String getMinutesText(Arrival arrival) {
        return arrival.isMissing() ? NO_MINUTES
                : isArrivalTime ? getTime(arrival.time) : String.valueOf(getMinutes(arrival));
    }

    /**
     * Get the vehicles after the first one, for which there is enough space
     */
    private String getLater(List<Arrival> vehicles, boolean isTime, int limit, int maxWidth, float space) {
        String later = "";
        for (int i = 1; i <= limit && i < vehicles.size(); i++) {
            String text = isTime ? getShortTime(vehicles.get(i - 1), vehicles.get(i))
                    : String.valueOf(getMinutes(vehicles.get(i)));
            String longer = later.isEmpty() ? text : later + (isTime ? " " : ", ") + text;
            // The punctuation is two times narrower than the digits
            int digits = longer.replaceAll("[^0-9]", "").length();
            if ((digits + (longer.length() - digits) / 2f) * SMALL_TEXT_DIGIT_WIDTH > maxWidth
                    || createLayoutPaint(12).measureText(longer) > space) {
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

    private void setPadding(RemoteViews views, int viewId, int start, int top, int end, int bottom) {
        views.setViewPadding(viewId, Math.round(toPixels(start)), Math.round(toPixels(top)),
                Math.round(toPixels(end)), Math.round(toPixels(bottom)));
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
     * Get the background of the soonest line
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
