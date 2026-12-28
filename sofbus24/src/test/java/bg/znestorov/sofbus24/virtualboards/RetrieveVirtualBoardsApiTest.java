package bg.znestorov.sofbus24.virtualboards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Collections;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.HtmlRequestCodesEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;

/**
 * What the user sees after each answer of the transport site
 */
@RunWith(RobolectricTestRunner.class)
public class RetrieveVirtualBoardsApiTest {

    private static final String GOOD_ANSWER = "{\"A94\":{\"name\":\"94\",\"ext_id\":\"A94\",\"type\":1,"
            + "\"route_name\":\"СТАНЦИЯ - ТЕСТ\",\"last_stop\":\"A0682\",\"details\":[{\"t\":5}]}}";

    private static final String NO_INFORMATION =
            "В момента сайтът за градска мобилност не предоставя информация за ПЛ. ОРЛОВ МОСТ (1287)."
                    + " Моля опитайте пак по-късно.";
    private static final String OLD_NUMBER = "9999";
    private static final String NUMBER_CHANGED =
            "Номерът на спирка ПЛ. ОРЛОВ МОСТ (9999) е променен. Моля потърсете спирката по име.";
    private static final String SITE_ERROR =
            "Сайтът за градска мобилност не отговаря в момента. Моля опитайте пак по-късно.";
    private static final String INTERNET_ERROR =
            "Възникна грешка при извличането на информацията."
                    + " Моля проверете вашата интернет връзка и опитайте отново.";

    private Activity activity;

    @BeforeClass
    public static void setUpSite() {
        FakeTransportSite.install();
    }

    @Before
    public void setUp() {
        FakeTransportSite.reset();
        SkgtCookiesCacheUtils.clearCookiesCache();
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        activity = TestSupport.createActivityWithStationsDb();
    }

    @Test
    public void goodAnswer_theArrivalsAreOpened() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertArrivalsAreOpened();
    }

    @Test
    public void notJson_nothingIsOpened() {
        for (HtmlRequestCodesEnum request : new HtmlRequestCodesEnum[]{
                HtmlRequestCodesEnum.SINGLE_RESULT, HtmlRequestCodesEnum.FAVOURITES}) {
            FakeTransportSite.answer(200, "<html>error</html>");
            open(request);

            assertOnlyMessage(SITE_ERROR);
        }
    }

    @Test
    public void notJson_refreshClearsTheList() {
        FakeTransportSite.answer(200, "<html>error</html>");
        ArrivalsScreen screen = refresh();

        assertEquals(1, screen.refreshes);
        assertNull(screen.station);
        assertEquals(SITE_ERROR, screen.text);
    }

    @Test
    public void noVehicles_isNotAnError() {
        Object[][] answers = {{404, "error"}, {200, "{}"}, {200, "[]"}};
        for (Object[] answer : answers) {
            FakeTransportSite.reset();
            FakeTransportSite.answer((Integer) answer[0], (String) answer[1]);
            open(HtmlRequestCodesEnum.SINGLE_RESULT);

            assertOnlyMessage(NO_INFORMATION);
            assertEquals(1, Collections.frequency(FakeTransportSite.REQUESTS, "arrivals"));
        }
    }

    @Test
    public void oldCookies_newOnesAreTaken() {
        FakeTransportSite.answer(419, "Page Expired");
        FakeTransportSite.answer(200, GOOD_ANSWER);
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertArrivalsAreOpened();
        assertEquals(Arrays.asList("cookies", "arrivals", "cookies", "arrivals"), FakeTransportSite.REQUESTS);
    }

    @Test
    public void siteError_isTriedOnlyTwice() {
        FakeTransportSite.answer(500, "error");
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertOnlyMessage(SITE_ERROR);
        assertEquals(Arrays.asList("cookies", "arrivals", "cookies", "arrivals"), FakeTransportSite.REQUESTS);
    }

    @Test
    public void siteDoesNotAnswer_isTriedOnlyOnce() {
        FakeTransportSite.answer(new SocketTimeoutException());
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertOnlyMessage(SITE_ERROR);
        assertEquals(Arrays.asList("cookies", "arrivals"), FakeTransportSite.REQUESTS);
    }

    @Test
    public void missingCookies_areNotKept() {
        for (String[] cookies : new String[][]{{}, {"XSRF-TOKEN=token%3D; path=/"},
                {"sofia_traffic_session=session%3D; path=/"}}) {
            FakeTransportSite.reset();
            SkgtCookiesCacheUtils.clearCookiesCache();
            FakeTransportSite.cookies(cookies);
            FakeTransportSite.answer(200, GOOD_ANSWER);
            open(HtmlRequestCodesEnum.SINGLE_RESULT);
            assertOnlyMessage(SITE_ERROR);

            FakeTransportSite.reset();
            FakeTransportSite.answer(200, GOOD_ANSWER);
            open(HtmlRequestCodesEnum.SINGLE_RESULT);
            assertArrivalsAreOpened();
        }
    }

    @Test
    public void goodCookies_areUsedAgain() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        open(HtmlRequestCodesEnum.SINGLE_RESULT);
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertEquals(Arrays.asList("cookies", "arrivals", "arrivals"), FakeTransportSite.REQUESTS);
    }

    @Test
    public void noInternet_keepsItsText() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertOnlyMessage(INTERNET_ERROR);
    }

    @Test
    public void oldNumberOfAStation_isToldToTheUser() {
        for (HtmlRequestCodesEnum request : new HtmlRequestCodesEnum[]{
                HtmlRequestCodesEnum.SINGLE_RESULT, HtmlRequestCodesEnum.FAVOURITES}) {
            FakeTransportSite.answer(200, GOOD_ANSWER);
            open(request, null, OLD_NUMBER);

            assertOnlyMessage(NUMBER_CHANGED);
            assertTrue(FakeTransportSite.REQUESTS.isEmpty());
        }
    }

    @Test
    public void refresh_keepsAStationThatIsNotInTheDatabase() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        ArrivalsScreen screen = new ArrivalsScreen();
        open(HtmlRequestCodesEnum.REFRESH, screen, OLD_NUMBER);

        assertEquals(1, screen.refreshes);
        assertEquals(OLD_NUMBER, screen.station.getNumber());
    }

    private void assertOnlyMessage(String message) {
        assertNull("The arrivals are opened", shadowOf(activity).getNextStartedActivity());
        assertEquals(message, ShadowToast.getTextOfLatestToast());
    }

    private void assertArrivalsAreOpened() {
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull("The arrivals are not opened: " + ShadowToast.getTextOfLatestToast(), intent);
    }

    private void open(HtmlRequestCodesEnum request) {
        open(request, null, "1287");
    }

    private void open(HtmlRequestCodesEnum request, ArrivalsScreen screen, String number) {
        new RetrieveVirtualBoardsApi(activity, screen, createStation(number), null, request)
                .getSumcInformation();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private ArrivalsScreen refresh() {
        ArrivalsScreen screen = new ArrivalsScreen();
        open(HtmlRequestCodesEnum.REFRESH, screen, "1287");
        return screen;
    }

    private static StationEntity createStation(String number) {
        return new StationEntity("1", number, "ПЛ. ОРЛОВ МОСТ", "42.689337378", "23.3389001392",
                VehicleTypeEnum.BTT, "");
    }

    /**
     * The arrivals screen, which only remembers what it has to show
     */
    private static class ArrivalsScreen extends VirtualBoardsTime {

        private int refreshes;
        private VirtualBoardsStationEntity station;
        private String text;

        @Override
        public void refreshVirtualBoardsTimeFragment(VirtualBoardsStationEntity newVBTimeStation,
                                                     String vbTimeEmptyText) {
            refreshes++;
            station = newVBTimeStation;
            text = vbTimeEmptyText;
        }
    }
}
