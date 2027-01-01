package bg.znestorov.sofbus24.utils;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.model.Marker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The window over a marker of a map. It looks like the one of Google, which has a single row for the name and a
 * single row for the text under it, and cuts their ends. Here each row of the text is seen whole
 */
public class StopWindow implements GoogleMap.InfoWindowAdapter {

    private static final float MAX_PART_OF_THE_SCREEN = 0.8f;
    private static final int TEXT_SIZE = 14;

    // Only the map of the closest stops has one more row, the distance
    private static final int ROWS_WITHOUT_DISTANCE = 3;

    // In dp: the bars over and under a map that is not drawn yet, and the marker with the frame of the window.
    // The marker is in the middle of the map, so the window has the upper half without them
    private static final int BARS_HEIGHT = 92;
    private static final int MARKER_HEIGHT = 63;

    private final Activity context;

    private StopWindow(Activity context) {
        this.context = context;
    }

    public static void setWindow(Activity context, GoogleMap map) {
        map.setInfoWindowAdapter(new StopWindow(context));
    }

    @Override
    public View getInfoWindow(Marker marker) {
        // The frame is the one of Google
        return null;
    }

    /**
     * On a low screen (a small phone in landscape) the map of the closest stops leaves the distance out. If this is
     * not enough, the text gets smaller until the window fits over the marker, but never smaller than the normal font
     */
    @Override
    public View getInfoContents(Marker marker) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float maxHeight = getMapHeight(metrics) / 2 - MARKER_HEIGHT * metrics.density;
        float minTextSize = TEXT_SIZE * metrics.density;
        float textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE, metrics);

        List<String> texts = new ArrayList<>();
        texts.add(marker.getTitle());
        Collections.addAll(texts, marker.getSnippet().split("\n"));

        View window = createWindow(texts, textSize);
        if (window.getMeasuredHeight() > maxHeight && texts.size() > ROWS_WITHOUT_DISTANCE) {
            texts.remove(ROWS_WITHOUT_DISTANCE);
            window = createWindow(texts, textSize);
        }
        while (window.getMeasuredHeight() > maxHeight && textSize > minTextSize) {
            textSize = Math.max(textSize - metrics.density, minTextSize);
            window = createWindow(texts, textSize);
        }
        return window;
    }

    private float getMapHeight(DisplayMetrics metrics) {
        // It has the bars of Android as its padding
        View content = context.findViewById(android.R.id.content);
        return content.getHeight() > 0
                ? content.getHeight() - content.getPaddingTop() - content.getPaddingBottom()
                : (context.getResources().getConfiguration().screenHeightDp - BARS_HEIGHT) * metrics.density;
    }

    private View createWindow(List<String> texts, float textSize) {
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        addRow(rows, texts.get(0), textSize, Color.BLACK, Typeface.BOLD);
        for (String text : texts.subList(1, texts.size())) {
            addRow(rows, text, textSize, Color.DKGRAY, Typeface.NORMAL);
        }
        rows.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        return rows;
    }

    private void addRow(LinearLayout rows, String text, float textSize, int color, int style) {
        if (Utils.isEmpty(text)) {
            return;
        }

        // The window is white in all themes
        TextView row = new TextView(context);
        row.setText(text);
        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize);
        row.setTextColor(color);
        row.setTypeface(null, style);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.setMaxWidth((int) (context.getResources().getDisplayMetrics().widthPixels * MAX_PART_OF_THE_SCREEN));
        rows.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }
}
