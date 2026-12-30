package bg.znestorov.sofbus24.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.LeadingMarginSpan;
import android.text.style.ReplacementSpan;
import android.text.style.TtsSpan;

import java.util.ArrayList;
import java.util.List;

import bg.znestorov.sofbus24.main.R;

/**
 * One direction of a line: an arrow and the last stop. In a text the arrow is {@link #ARROW}, and on the
 * screen it is drawn, so it is the same on every Android
 */
public final class Direction {

    public static final String ARROW = "\u2b95 ";

    private static final String SEPARATOR = " - ";
    // The names of some stops have a second part, for example "Ж.К. ЛЮЛИН-3 - УХО". After it there can be
    // the count of the stops
    private static final String SECOND_PART = "(?i)(УХО|ВРЕМЕННА|ЗАПАД|ПО ЖЕЛАНИЕ|UHO|VREMENNA|ZAPAD|PO ZHELANIE)( \\(.*\\))?";

    private Direction() {
    }

    /**
     * Get the last stop of a direction, which is "first stop - last stop" in the database and an arrow
     * with the last stop in the arrivals
     */
    public static String getLastStation(String direction) {
        return direction.startsWith(ARROW) ? direction.substring(ARROW.length()).trim()
                : direction.substring(getEndOfFirstStation(direction, SEPARATOR.length())).trim();
    }

    /**
     * Get the place where the first stop ends, together with the separator, or 0 when there is only one stop
     */
    private static int getEndOfFirstStation(String direction, int separatorLength) {
        int separator = direction.lastIndexOf(SEPARATOR);
        if (separator > 0 && direction.substring(separator + SEPARATOR.length()).trim().matches(SECOND_PART)) {
            separator = direction.lastIndexOf(SEPARATOR, separator - 1);
        }
        return separator > 0 ? separator + separatorLength : 0;
    }

    /**
     * Get the names of all directions of a line, as they are shown. A direction has also its first stop when
     * another direction has the same last stop
     */
    public static List<String> getNames(List<String> directions) {
        List<String> lastStations = new ArrayList<>();
        for (String direction : directions) {
            lastStations.add(getLastStation(direction).toUpperCase());
        }

        List<String> names = new ArrayList<>();
        for (int i = 0; i < directions.size(); i++) {
            String direction = directions.get(i);
            String firstStation = direction.startsWith(ARROW) ? ""
                    : direction.substring(0, getEndOfFirstStation(direction, 0)).trim();
            String lastStation = lastStations.get(i);
            boolean isFirstShown = !firstStation.isEmpty()
                    && lastStations.indexOf(lastStation) != lastStations.lastIndexOf(lastStation);
            names.add((isFirstShown ? firstStation + " " : "") + ARROW + getLastStation(direction));
        }
        return names;
    }

    /**
     * Get the name of a direction in words, for TalkBack
     */
    public static String getSpokenName(Context context, String name) {
        int arrow = name.indexOf(ARROW);
        if (arrow == -1) {
            return name;
        }

        String lastStation = name.substring(arrow + ARROW.length());
        return arrow == 0 ? context.getString(R.string.direction_to, lastStation)
                : context.getString(R.string.direction_from_to, name.substring(0, arrow).trim(), lastStation);
    }

    /**
     * Get the name of a direction for a place with one row, for example the bar at the top
     */
    public static CharSequence getTitle(Context context, String name) {
        CharSequence title = draw(context, name, null);
        if (title instanceof SpannableString) {
            ((SpannableString) title).setSpan(new TtsSpan.TextBuilder(getSpokenName(context, name)).build(),
                    0, title.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        }
        return title;
    }

    /**
     * Draw the arrow in the name of a direction. The next rows start under the name, not under the arrow
     *
     * @param paint the paint of the view that shows the name, or null when it has only one row
     */
    public static CharSequence draw(Context context, CharSequence name, TextPaint paint) {
        int arrow = name.toString().indexOf(ARROW);
        if (arrow == -1) {
            return name;
        }

        SpannableString drawn = new SpannableString(name);
        Arrow span = new Arrow(ThemeChange.getColor(context, R.attr.appThemeDirectionArrow));
        drawn.setSpan(span, arrow, arrow + ARROW.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (arrow == 0 && paint != null) {
            drawn.setSpan(new NextRows(span, paint), 0, drawn.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        }
        return drawn;
    }

    /**
     * A thin arrow with round ends, in the middle of the capital letters. It grows with them
     */
    private static class Arrow extends ReplacementSpan {

        private static final float WIDTH = 1.25f;
        private static final float SPACE = 0.45f;
        private static final float HALF_HEIGHT = 0.36f;
        private static final float LINE = 0.14f;

        private final int color;

        private Arrow(int color) {
            this.color = color;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            return Math.round(getCapitalHeight(paint) * (WIDTH + SPACE));
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y,
                         int bottom, Paint paint) {
            float height = getCapitalHeight(paint);
            float line = height * LINE;
            float middle = y - height / 2;
            float right = x + height * WIDTH - line / 2;
            float half = height * HALF_HEIGHT;

            Path path = new Path();
            path.moveTo(x + line / 2, middle);
            path.lineTo(right, middle);
            path.moveTo(right - half, middle - half);
            path.lineTo(right, middle);
            path.lineTo(right - half, middle + half);

            Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
            pen.setColor(color);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(line);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(path, pen);
        }

        /**
         * The letter is measured big, so its height is not rounded
         */
        private static float getCapitalHeight(Paint paint) {
            Paint big = new Paint(paint);
            big.setTextSize(1000);
            Rect capital = new Rect();
            big.getTextBounds("H", 0, 1, capital);
            return capital.height() * paint.getTextSize() / 1000;
        }
    }

    private static class NextRows implements LeadingMarginSpan {

        private final Arrow arrow;
        private final TextPaint paint;

        private NextRows(Arrow arrow, TextPaint paint) {
            this.arrow = arrow;
            this.paint = paint;
        }

        @Override
        public int getLeadingMargin(boolean isFirstRow) {
            return isFirstRow ? 0 : arrow.getSize(paint, ARROW, 0, ARROW.length(), null);
        }

        @Override
        public void drawLeadingMargin(Canvas canvas, Paint paint, int x, int direction, int top, int baseline,
                                      int bottom, CharSequence text, int start, int end, boolean isFirstRow,
                                      Layout layout) {
            // It is only an empty space
        }
    }
}
