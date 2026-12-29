package bg.znestorov.sofbus24.about;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.ProgressDialog;
import android.os.Bundle;
import android.os.Looper;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Tests with the check for a new version from the "Information" screen
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = RetrieveAppConfigurationTest.FakeSite.class)
public class RetrieveAppConfigurationTest {

    private static final String CONFIGURATION = "<Configuration>"
            + "<NewVersionCode>%d</NewVersionCode>"
            + "<NewVersionName>9.9.9</NewVersionName>"
            + "<NewSofbus24DBVersion>%d</NewSofbus24DBVersion>"
            + "</Configuration>";
    private static final int NEW = 1000000;
    private static final int OLD = 1;

    private ActivityController<FragmentActivity> controller;
    private FragmentActivity activity;
    private ProgressDialog progressDialog;

    @Before
    public void openTheScreen() {
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        controller = Robolectric.buildActivity(FragmentActivity.class).setup();
        activity = controller.get();
        progressDialog = new ProgressDialog(activity);
    }

    @After
    public void resetTheSite() {
        FakeSite.answer = null;
    }

    @Test
    public void failedCheckOfTheApplication_isNotTheLatestVersion() {
        assertNoInternetMessage(true);
    }

    @Test
    public void failedCheckOfTheStations_isNotTheLatestVersion() {
        assertNoInternetMessage(false);
    }

    @Test
    public void check_theAnswerIsShownOnTheOpenScreen() {
        for (int version : new int[]{NEW, OLD}) {
            for (boolean updateApp : new boolean[]{true, false}) {
                openTheScreen();
                startCheck(null, updateApp, version);
                endCheck();

                assertNotNull(findDialog(activity));
                assertFalse(progressDialog.isShowing());
            }
        }
    }

    @Test
    public void check_theAnswerIsShownInTheOpenTab() {
        Fragment tab = addTab();
        startCheck(tab, true, NEW);
        endCheck();

        assertNotNull(tab.getChildFragmentManager().findFragmentByTag("dialogFragment"));
    }

    @Test
    public void check_theUserHasLeftTheApplication() {
        for (int version : new int[]{NEW, OLD}) {
            for (boolean updateApp : new boolean[]{true, false}) {
                openTheScreen();
                startCheck(null, updateApp, version);
                controller.pause().stop().saveInstanceState(new Bundle());
                endCheck();

                assertNull(findDialog(activity));
                assertFalse(progressDialog.isShowing());
            }
        }
    }

    @Test
    public void check_theScreenIsClosed() {
        for (boolean updateApp : new boolean[]{true, false}) {
            openTheScreen();
            startCheck(null, updateApp, NEW);
            controller.pause().stop().destroy();
            endCheck();

            assertNull(findDialog(activity));
        }
    }

    /**
     * The screen is still visible for a moment after its end
     */
    @Test
    public void check_theScreenIsClosingNow() {
        for (boolean updateApp : new boolean[]{true, false}) {
            openTheScreen();
            startCheck(null, updateApp, NEW);
            activity.finish();
            endCheck();

            assertNull(findDialog(activity));
            assertFalse(progressDialog.isShowing());
        }
    }

    @Test
    public void check_theTabIsClosed() {
        Fragment tab = addTab();
        startCheck(tab, true, NEW);
        activity.getSupportFragmentManager().beginTransaction().remove(tab).commitNow();
        endCheck();

        assertNull(findDialog(activity));
        assertFalse(progressDialog.isShowing());
    }

    @Test
    public void download_theUserIsAskedForARestart() {
        startDownload();
        endCheck();

        assertNotNull(activity.getSupportFragmentManager().findFragmentByTag("dialog"));
        assertFalse(progressDialog.isShowing());
        assertTrue(activity.getFileStreamPath("sofbus24.db").exists());
    }

    @Test
    public void download_theUserHasLeftTheApplication() {
        startDownload();
        controller.pause().stop().saveInstanceState(new Bundle());
        endCheck();

        assertNull(activity.getSupportFragmentManager().findFragmentByTag("dialog"));
        assertFalse(progressDialog.isShowing());
        assertTrue(activity.getFileStreamPath("sofbus24.db").exists());
    }

    @Test
    public void download_theScreenIsClosed() {
        startDownload();
        controller.pause().stop().destroy();
        // The system closes the windows of a destroyed screen
        activity.getWindowManager().removeViewImmediate(progressDialog.getWindow().getDecorView());
        endCheck();

        assertTrue(activity.getFileStreamPath("sofbus24.db").exists());
    }

    @Test
    public void failedDownload_theScreenIsClosed() {
        new RetrieveDatabases(activity, progressDialog, new ConfigEntity()).execute();
        controller.pause().stop().destroy();
        activity.getWindowManager().removeViewImmediate(progressDialog.getWindow().getDecorView());
        endCheck();

        assertFalse(activity.getFileStreamPath("sofbus24.db").exists());
    }

    private void assertNoInternetMessage(boolean updateApp) {
        new RetrieveAppConfiguration(activity, null, progressDialog, updateApp).execute();
        endCheck();

        assertFalse(progressDialog.isShowing());
        assertNull(findDialog(activity));
        assertEquals(activity.getString(R.string.app_internet_error), ShadowToast.getTextOfLatestToast());
    }

    private Fragment addTab() {
        Fragment tab = new Fragment();
        activity.getSupportFragmentManager().beginTransaction().add(tab, "tab").commitNow();
        return tab;
    }

    /**
     * Start the check. The answer is here, but the screen has not seen it yet
     */
    private void startCheck(Fragment tab, boolean updateApp, int version) {
        FakeSite.answer = String.format(CONFIGURATION, version, version);
        new RetrieveAppConfiguration(activity, tab, progressDialog, updateApp).execute();
        assertTrue(progressDialog.isShowing());
    }

    /**
     * Start the download of the stations. The file is here, but the screen does not know it yet
     */
    private void startDownload() {
        FakeSite.answer = "The new stations";
        new RetrieveDatabases(activity, progressDialog, new ConfigEntity()).execute();
        assertTrue(progressDialog.isShowing());
    }

    private static void endCheck() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Fragment findDialog(FragmentActivity activity) {
        return activity.getSupportFragmentManager().findFragmentByTag("dialogFragment");
    }

    /**
     * Sends the answer of the test or refuses the connection, so the tests do not need a network
     */
    @Implements(Utils.class)
    public static class FakeSite {

        static String answer;

        @Implementation
        protected static HttpURLConnection openConnection(String url) throws IOException {
            if (answer == null) {
                throw new IOException("No network in the tests: " + url);
            }

            return new HttpURLConnection(new URL(url)) {
                @Override
                public InputStream getInputStream() {
                    return new ByteArrayInputStream(answer.getBytes(StandardCharsets.UTF_8));
                }

                @Override
                public void connect() {
                }

                @Override
                public void disconnect() {
                }

                @Override
                public boolean usingProxy() {
                    return false;
                }
            };
        }
    }
}
