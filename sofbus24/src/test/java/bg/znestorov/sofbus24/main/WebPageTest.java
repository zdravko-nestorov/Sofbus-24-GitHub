package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.Looper;
import android.os.Parcel;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.time.Duration;

import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the page of the transport site
 */
@RunWith(RobolectricTestRunner.class)
public class WebPageTest {

    private static final String OTHER_PAGE = "https://www.sofiatraffic.bg/bg/other-page";
    // The page is loaded a moment after the start of the screen
    private static final Duration LOAD_DELAY = Duration.ofSeconds(1);
    // The limit for the page and a little for the views
    private static final int MAX_STATE_SIZE = 110 * 1024;

    @Test
    public void rotationBeforeTheFirstPage_loadsThePage() {
        ActivityController<WebPage> controller = open();

        controller.recreate();
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);

        assertEquals(Constants.SUMC_SITE_SCHEDULE_URL_ADDRESS, getLoadedAddress(controller));
    }

    @Test
    public void rotation_keepsTheOpenPage() {
        ActivityController<WebPage> controller = open();
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);
        shadowOf(getWebView(controller)).pushEntryToHistory(OTHER_PAGE);

        controller.recreate();
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);

        assertEquals(OTHER_PAGE, getLoadedAddress(controller));
    }

    @Test
    public void manyPages_theSavedStateIsSmall() {
        ActivityController<WebPage> controller = open();
        openManyPages(controller);
        Bundle state = new Bundle();

        controller.pause().stop().saveInstanceState(state);

        int size = getSize(state);
        assertTrue(size + " bytes", size < MAX_STATE_SIZE);
    }

    @Test
    public void manyPages_theLastPageIsLoadedAgain() {
        ActivityController<WebPage> controller = open();
        openManyPages(controller);

        controller.recreate();
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);

        assertEquals(OTHER_PAGE, getLoadedAddress(controller));
    }

    @Test
    public void oldPages_areNotShownFromTheCache() {
        assertEquals(WebSettings.LOAD_DEFAULT, getWebView(open()).getSettings().getCacheMode());
    }

    @Test
    public void refreshBeforeTheFirstPage_loadsThePage() {
        ActivityController<WebPage> controller = open();

        refresh(controller);

        assertEquals(Constants.SUMC_SITE_SCHEDULE_URL_ADDRESS, getLoadedAddress(controller));
    }

    @Test
    public void refresh_loadsTheOpenPage() {
        ActivityController<WebPage> controller = open();
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);
        shadowOf(getWebView(controller)).pushEntryToHistory(OTHER_PAGE);

        refresh(controller);

        assertEquals(OTHER_PAGE, getLoadedAddress(controller));
    }

    @Test
    public void stoppedProcessOfThePage_theScreenHasAnErrorAndCanBeRefreshed() {
        ActivityController<WebPage> controller = open();
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);
        WebView stopped = getWebView(controller);
        WebViewClient client = shadowOf(stopped).getWebViewClient();
        client.onPageStarted(stopped, OTHER_PAGE, null);

        assertTrue("The system stops the application", client.onRenderProcessGone(stopped, null));

        assertTrue(shadowOf(stopped).wasDestroyCalled());
        assertNotSame(stopped, getWebView(controller));
        assertEquals(View.VISIBLE, controller.get().findViewById(R.id.web_page_error).getVisibility());
        assertEquals(View.GONE, controller.get().findViewById(R.id.web_page_loading).getVisibility());
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.get().getRequestedOrientation());

        refresh(controller);

        assertEquals(Constants.SUMC_SITE_SCHEDULE_URL_ADDRESS, getLoadedAddress(controller));
        assertEquals(View.GONE, controller.get().findViewById(R.id.web_page_error).getVisibility());
    }

    @Test
    public void stoppedProcessOfThePage_afterTheScreenIsClosed() {
        ActivityController<WebPage> controller = open();
        WebView stopped = getWebView(controller);
        controller.pause().stop().destroy();

        assertTrue("The system stops the application",
                shadowOf(stopped).getWebViewClient().onRenderProcessGone(stopped, null));
    }

    /**
     * Click on "Refresh" and check only the address that is loaded after that
     */
    private static void refresh(ActivityController<WebPage> controller) {
        controller.get().onOptionsItemSelected(new RoboMenuItem(R.id.action_web_page_refresh));
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);
    }

    private static ActivityController<WebPage> open() {
        Intent intent = new Intent().putExtra(WebPage.BUNDLE_VEHICLE,
                new VehicleEntity("M1", VehicleTypeEnum.METRO1, ""));
        return Robolectric.buildActivity(WebPage.class, intent).setup();
    }

    /**
     * Open so many pages that their history is larger than the limit
     */
    private static void openManyPages(ActivityController<WebPage> controller) {
        shadowOf(Looper.getMainLooper()).idleFor(LOAD_DELAY);
        for (int i = 0; i < MAX_STATE_SIZE / OTHER_PAGE.length(); i++) {
            shadowOf(getWebView(controller)).pushEntryToHistory(OTHER_PAGE);
        }
    }

    private static int getSize(Bundle state) {
        Parcel parcel = Parcel.obtain();
        parcel.writeBundle(state);
        int size = parcel.dataSize();
        parcel.recycle();
        return size;
    }

    private static WebView getWebView(ActivityController<WebPage> controller) {
        return controller.get().findViewById(R.id.web_page);
    }

    private static String getLoadedAddress(ActivityController<WebPage> controller) {
        return getWebView(controller).getUrl();
    }
}
