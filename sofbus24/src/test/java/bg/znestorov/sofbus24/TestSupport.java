package bg.znestorov.sofbus24;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;

import org.robolectric.Robolectric;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.entity.VehicleEntity;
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
     * The arrivals are in whole minutes, so a test that compares them should not start at the end of one
     */
    public static void waitForTheMinute(long testMs) throws InterruptedException {
        long left = 60000 - System.currentTimeMillis() % 60000;
        if (left < testMs) {
            Thread.sleep(left);
        }
    }

    /**
     * Read the first column of a query from the stations database. It is changed for every version of the
     * application, so the tests ask it for the numbers that they expect
     */
    public static List<String> query(Activity activity, String sql) {
        List<String> values = new ArrayList<>();
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(
                activity.getDatabasePath("sofbus24.db").getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = database.rawQuery(sql, null)) {
            while (cursor.moveToNext()) {
                values.add(cursor.getString(0));
            }
        }
        return values;
    }

    /**
     * Change the installed copy of the stations database
     */
    public static void execute(Activity activity, String sql) {
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(
                activity.getDatabasePath("sofbus24.db").getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            database.execSQL(sql);
        }
    }

    /**
     * Get the number of the rows in a table of the stations database, for example "SOF_VEHI WHERE VEHI_TYPE = 'BUS'"
     */
    public static int count(Activity activity, String table) {
        return Integer.parseInt(query(activity, "SELECT COUNT(*) FROM " + table).get(0));
    }

    /**
     * Filter the rows of a list and wait for the result
     */
    public static void filter(Filter filter, String text) throws InterruptedException {
        CountDownLatch filtered = new CountDownLatch(1);
        filter.filter(text, count -> filtered.countDown());
        // The filter works in another thread and publishes the result in this one
        for (int i = 0; i < 500 && filtered.getCount() > 0; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(0, filtered.getCount());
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

    /**
     * The chosen lines of a widget. Without a line (null) all lines are chosen
     */
    public static List<VehicleEntity> toLines(VehicleEntity... lines) {
        List<VehicleEntity> chosen = new ArrayList<>();
        for (VehicleEntity line : lines) {
            if (line != null) {
                chosen.add(line);
            }
        }
        return chosen;
    }
}
