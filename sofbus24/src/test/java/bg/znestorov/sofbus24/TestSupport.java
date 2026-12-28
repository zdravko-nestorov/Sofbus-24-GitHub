package bg.znestorov.sofbus24;

import android.app.Activity;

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
