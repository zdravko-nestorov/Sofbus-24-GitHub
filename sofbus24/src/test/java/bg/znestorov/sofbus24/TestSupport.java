package bg.znestorov.sofbus24;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import org.robolectric.Robolectric;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.main.R;

/**
 * Common setup for the unit tests
 */
public final class TestSupport {

    // The densities of most phones
    public static final String[] DENSITIES = {"hdpi", "xhdpi", "420dpi", "xxhdpi", "xxxhdpi"};

    private TestSupport() {
    }

    /**
     * Create an activity with the application theme
     */
    public static Activity createActivity() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.AppThemeLight);
        return activity;
    }

    /**
     * Create an activity and install the stations database that is bundled in the assets
     */
    public static Activity createActivityWithStationsDb() {
        Activity activity = createActivity();
        Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(activity);
        return activity;
    }

    /**
     * Give a row of a list its size and place, as a list with the width of the screen does
     */
    public static void layoutRow(View row) {
        int width = row.getResources().getDisplayMetrics().widthPixels;
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
    }

    /**
     * Get the place of a view inside one of its parents
     */
    public static Rect getBounds(View parent, int viewId) {
        View view = parent.findViewById(viewId);
        Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
        ((ViewGroup) parent).offsetDescendantRectToMyCoords(view, bounds);
        return bounds;
    }

    /**
     * Read a test resource as a UTF-8 text
     */
    public static String readResource(String name) throws IOException {
        try (InputStream in = TestSupport.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("No test resource " + name);
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;
            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
