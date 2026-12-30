package bg.znestorov.sofbus24.utils;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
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

    @Override
    public View getInfoContents(Marker marker) {
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        addRow(rows, marker.getTitle(), Color.BLACK, Typeface.BOLD);
        addRow(rows, marker.getSnippet(), Color.DKGRAY, Typeface.NORMAL);
        return rows;
    }

    private void addRow(LinearLayout rows, String text, int color, int style) {
        if (Utils.isEmpty(text)) {
            return;
        }

        // The window is white in all themes
        TextView row = new TextView(context);
        row.setText(text);
        row.setTextSize(14);
        row.setTextColor(color);
        row.setTypeface(null, style);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.setMaxWidth((int) (context.getResources().getDisplayMetrics().widthPixels * MAX_PART_OF_THE_SCREEN));
        rows.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }
}
