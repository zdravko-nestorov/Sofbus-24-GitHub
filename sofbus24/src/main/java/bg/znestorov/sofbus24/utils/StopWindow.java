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

/**
 * The window over a marker of a map. The one of Google has a single row for the name and a single row for
 * the text under it, so with a large font their ends are not seen
 */
public class StopWindow implements GoogleMap.InfoWindowAdapter {

    private static final float NORMAL_FONT = 1f;
    private static final float MAX_PART_OF_THE_SCREEN = 0.8f;
    private static final int TEXT_SIZE = 14;

    // In dp: the bars over and under the map, and the marker with the frame of the window. The marker is in
    // the middle of the map, so the window has the upper half without them
    private static final int BARS_HEIGHT = 92;
    private static final int MARKER_HEIGHT = 63;

    private final Activity context;

    private StopWindow(Activity context) {
        this.context = context;
    }

    /**
     * Use this window only with a larger font. With the normal one the window of Google shows everything
     */
    public static void setWindow(Activity context, GoogleMap map) {
        if (context.getResources().getConfiguration().fontScale > NORMAL_FONT) {
            map.setInfoWindowAdapter(new StopWindow(context));
        }
    }

    @Override
    public View getInfoWindow(Marker marker) {
        // The frame is the one of Google
        return null;
    }

    /**
     * On a low screen (a small phone in landscape) the text gets smaller until the window fits over the marker,
     * but never smaller than the normal font
     */
    @Override
    public View getInfoContents(Marker marker) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int screenHeight = context.getResources().getConfiguration().screenHeightDp;
        float maxHeight = ((screenHeight - BARS_HEIGHT) / 2f - MARKER_HEIGHT) * metrics.density;
        float minTextSize = TEXT_SIZE * metrics.density;
        float textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE, metrics);

        View window = createWindow(marker, textSize);
        while (window.getMeasuredHeight() > maxHeight && textSize > minTextSize) {
            textSize = Math.max(textSize - metrics.density, minTextSize);
            window = createWindow(marker, textSize);
        }
        return window;
    }

    private View createWindow(Marker marker, float textSize) {
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        addRow(rows, marker.getTitle(), textSize, Color.BLACK, Typeface.BOLD);
        addRow(rows, marker.getSnippet(), textSize, Color.DKGRAY, Typeface.NORMAL);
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
