package bg.znestorov.sofbus24.about;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.ProgressDialog;
import android.os.Looper;

import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.io.IOException;
import java.net.HttpURLConnection;

import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Tests with the check for a new version from the "Information" screen
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = RetrieveAppConfigurationTest.NoNetwork.class)
public class RetrieveAppConfigurationTest {

    @Test
    public void failedCheckOfTheApplication_isNotTheLatestVersion() {
        assertNoInternetMessage(true);
    }

    @Test
    public void failedCheckOfTheStations_isNotTheLatestVersion() {
        assertNoInternetMessage(false);
    }

    private static void assertNoInternetMessage(boolean updateApp) {
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        ProgressDialog progressDialog = new ProgressDialog(activity);

        new RetrieveAppConfiguration(activity, null, progressDialog, updateApp).execute();
        shadowOf(Looper.getMainLooper()).idle();

        assertFalse(progressDialog.isShowing());
        assertNull(activity.getSupportFragmentManager().findFragmentByTag("dialogFragment"));
        assertEquals(activity.getString(R.string.app_internet_error), ShadowToast.getTextOfLatestToast());
    }

    /**
     * Refuses all connections, so the tests do not need a network
     */
    @Implements(Utils.class)
    public static class NoNetwork {

        @Implementation
        protected static HttpURLConnection openConnection(String url) throws IOException {
            throw new IOException("No network in the tests: " + url);
        }
    }
}
