package bg.znestorov.sofbus24.virtualboards;

import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.databases.Sofbus24SQLite;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;
import android.text.Html;
import android.widget.TextView;

import com.google.gson.Gson;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.entity.HtmlRequestCodesEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import org.robolectric.shadows.ShadowDialog;

/**
 * What the user sees after each answer of the transport site
 */
@RunWith(RobolectricTestRunner.class)
public class RetrieveVirtualBoardsApiTest {

    private static final String GOOD_ANSWER = "{\"A94\":{\"name\":\"94\",\"ext_id\":\"A94\",\"type\":1,"
            + "\"route_name\":\"СТАНЦИЯ - ТЕСТ\",\"last_stop\":\"A0682\",\"details\":[{\"t\":5}]}}";

    private static final String NO_INFORMATION =
            "В момента сайтът на ЦГМ не дава информация за ПЛ. ОРЛОВ МОСТ (1287)."
                    + " Моля, опитайте пак по-късно.";
    private static final String OLD_NUMBER = "9999";
    private static final String NUMBER_CHANGED =
            "Номерът на спирка ПЛ. ОРЛОВ МОСТ (9999) е променен. Моля, потърсете спирката по име.";
    private static final String SITE_ERROR =
            "Сайтът на ЦГМ не отговаря в момента. Моля, опитайте пак по-късно.";
    private static final String INTERNET_ERROR =
            "Възникна грешка при извличането на информацията."
                    + " Моля, проверете вашата интернет връзка и опитайте отново.";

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

    /**
     * The search is only in the stops of the application, so the site has nothing to do with it
     */
    @Test
    public void search_noResults() {
        assertEquals("Няма намерени спирки за това търсене. Моля, опитайте с друго име или номер.",
                searchWithoutResults("ЩЩЩЩ"));
        assertTrue(FakeTransportSite.REQUESTS.isEmpty());
    }

    @Test
    public void search_databaseErrorIsNotAnInternetError() {
        assertTrue(activity.deleteDatabase(Sofbus24SQLite.DB_NAME));
        assertTrue(activity.getDatabasePath(Sofbus24SQLite.DB_NAME).mkdir());
        assertEquals(activity.getString(R.string.app_database_error), searchWithoutResults("ОРЛОВ"));
    }

    /**
     * @return the message in place of the list
     */
    private String searchWithoutResults(String text) {
        String[] message = new String[1];
        VirtualBoardsFragment fragment = new VirtualBoardsFragment() {
            @Override
            public void setAdapterViaSearch(ArrayList<StationEntity> stationsList, String emptyListMsg) {
                assertTrue(stationsList.isEmpty());
                message[0] = emptyListMsg;
            }
        };
        new RetrieveVirtualBoardsApi(activity, fragment, createStation(text), null,
                HtmlRequestCodesEnum.MULTIPLE_RESULTS).getSumcInformation();
        shadowOf(Looper.getMainLooper()).idle();
        return message[0];
    }

    /**
     * After a day the hour would be the one of now
     */
    @Test
    public void vehicleAfterExactly23Hours_isNotShown() {
        FakeTransportSite.answer(200, GOOD_ANSWER.replace("{\"t\":5}", "{\"t\":5},{\"t\":1379},{\"t\":1380}"));
        open(HtmlRequestCodesEnum.SINGLE_RESULT);
        assertEquals(2, getOpenedStation().getVehiclesList().get(0).getArrivalTimes().size());
    }

    /**
     * An error with code 200 is not "no vehicles"
     */
    @Test
    public void unknownObject_isAnError() {
        FakeTransportSite.answer(200, "{\"message\":\"Server Error\"}");
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertOnlyMessage(SITE_ERROR);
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
    public void preparedCookies_areUsedForTheFirstArrivals() {
        SkgtCookiesCacheUtils.prepareCookies();
        assertEquals(Collections.singletonList("cookies"), FakeTransportSite.REQUESTS);

        FakeTransportSite.answer(200, GOOD_ANSWER);
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertArrivalsAreOpened();
        assertEquals(Arrays.asList("cookies", "arrivals"), FakeTransportSite.REQUESTS);
    }

    @Test
    public void cookiesCannotBePrepared_nothingIsShownAndTheArrivalsTryAgain() {
        for (IOException error : new IOException[]{new UnknownHostException("www.sofiatraffic.bg"),
                new SocketTimeoutException()}) {
            FakeTransportSite.reset();
            SkgtCookiesCacheUtils.clearCookiesCache();
            FakeTransportSite.cookies(error);
            SkgtCookiesCacheUtils.prepareCookies();
            shadowOf(Looper.getMainLooper()).idle();
            assertNull(ShadowToast.getLatestToast());

            FakeTransportSite.reset();
            FakeTransportSite.answer(200, GOOD_ANSWER);
            open(HtmlRequestCodesEnum.SINGLE_RESULT);
            assertArrivalsAreOpened();
        }
    }

    @Test
    public void siteDoesNotAnswerWhileTheCookiesArePrepared_theArrivalsDoNotWaitForIt() throws Exception {
        CountDownLatch request = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        Thread preparation = new Thread(SkgtCookiesCacheUtils::prepareCookies);
        FakeTransportSite.beforeAnswer(() -> {
            if (Thread.currentThread() == preparation) {
                request.countDown();
                try {
                    answer.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        preparation.start();
        assertTrue("The cookies are not requested", request.await(10, TimeUnit.SECONDS));

        try {
            FakeTransportSite.answer(200, GOOD_ANSWER);
            open(HtmlRequestCodesEnum.SINGLE_RESULT);
            assertArrivalsAreOpened();
            assertTrue(preparation.isAlive());
        } finally {
            answer.countDown();
            preparation.join();
        }
    }

    @Test
    public void noInternet_keepsItsText() {
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        open(HtmlRequestCodesEnum.SINGLE_RESULT);

        assertOnlyMessage(INTERNET_ERROR);
    }

    @Test
    public void missingStation_theArrivalsAreOpened() {
        for (HtmlRequestCodesEnum request : new HtmlRequestCodesEnum[]{
                HtmlRequestCodesEnum.SINGLE_RESULT, HtmlRequestCodesEnum.FAVOURITES}) {
            FakeTransportSite.answer(200, GOOD_ANSWER);
            open(request, null, OLD_NUMBER);

            assertEquals(OLD_NUMBER, getOpenedStation().getNumber());
            assertEquals("{\"stop\":\"9999\"}", FakeTransportSite.lastBody.toString());
        }
    }

    @Test
    public void missingStation_noInformationMeansAChangedNumber() {
        Object[][] answers = {{404, "error"}, {200, "{}"}, {200, "[]"}};
        for (Object[] answer : answers) {
            FakeTransportSite.reset();
            FakeTransportSite.answer((Integer) answer[0], (String) answer[1]);
            open(HtmlRequestCodesEnum.FAVOURITES, null, OLD_NUMBER);

            assertOnlyMessage(NUMBER_CHANGED);
            assertEquals(1, Collections.frequency(FakeTransportSite.REQUESTS, "arrivals"));
        }
    }

    @Test
    public void missingStation_errorsKeepTheirText() {
        FakeTransportSite.answer(500, "error");
        open(HtmlRequestCodesEnum.FAVOURITES, null, OLD_NUMBER);
        assertOnlyMessage(SITE_ERROR);

        FakeTransportSite.reset();
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        open(HtmlRequestCodesEnum.FAVOURITES, null, OLD_NUMBER);
        assertOnlyMessage(INTERNET_ERROR);
    }

    @Test
    public void percentInTheName() {
        StationEntity station = createStation(OLD_NUMBER);
        station.setName("100% ПАРК");
        FakeTransportSite.answer(404, "error");
        open(HtmlRequestCodesEnum.FAVOURITES, null, station);

        assertOnlyMessage(NUMBER_CHANGED.replace("ПЛ. ОРЛОВ МОСТ", "100% ПАРК"));
    }

    /**
     * The favourites give the type BTT to a metro station that is not in the database
     */
    @Test
    public void missingMetroStation_isAskedAsMetro() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        open(HtmlRequestCodesEnum.FAVOURITES, null, "100999");

        assertEquals(VehicleTypeEnum.METRO, getOpenedStation().getType());
        assertEquals("{\"stop\":\"999\", \"type\":\"3\"}", FakeTransportSite.lastBody.toString());
    }

    /**
     * The history knows only the number and the name
     */
    @Test
    public void missingStationFromTheHistory_canBeAddedToTheFavourites() {
        for (String number : new String[]{OLD_NUMBER, "100999"}) {
            StationEntity historyStation = new StationEntity();
            historyStation.setNumber(number);
            historyStation.setName("ПЛ. ОРЛОВ МОСТ");
            FakeTransportSite.answer(200, GOOD_ANSWER);
            open(HtmlRequestCodesEnum.SINGLE_RESULT, null, historyStation);

            VirtualBoardsStationEntity station = getOpenedStation();
            assertFalse(station.hasCoordinates());

            FavouritesDataSource favourites = new FavouritesDataSource(activity);
            ActivityUtils.toggleFavouritesStation(activity, favourites, station, null);
            favourites.open();
            StationEntity favourite = favourites.getStation(station);
            favourites.close();
            assertEquals(number, favourite.getNumber());
            assertFalse(favourite.hasCoordinates());
            assertEquals(number.length() == 6, favourite.isMetroStation());
        }
    }

    @Test
    public void refresh_missingStationWithoutVehiclesHasNotAChangedNumber() {
        FakeTransportSite.answer(200, "{}");
        ArrivalsScreen screen = new ArrivalsScreen();
        open(HtmlRequestCodesEnum.REFRESH, screen, OLD_NUMBER);

        assertEquals(NO_INFORMATION.replace("1287", OLD_NUMBER), Html.fromHtml(screen.text).toString());
    }

    @Test
    public void refresh_keepsAStationThatIsNotInTheDatabase() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        ArrivalsScreen screen = new ArrivalsScreen();
        open(HtmlRequestCodesEnum.REFRESH, screen, OLD_NUMBER);

        assertEquals(1, screen.refreshes);
        assertEquals(OLD_NUMBER, screen.station.getNumber());
    }

    /**
     * The number of a favourite can be given to a stop at another place
     */
    @Test
    public void favourite_messageWhenItsNumberBelongsToAnotherStop() {
        StationEntity now = createStation("1287");
        double lat = Double.parseDouble(now.getLat());
        double lon = Double.parseDouble(now.getLon());

        // One degree of the latitude is about 111 km
        String message = "Номер 1287 вече е на друга спирка: " + TestSupport.query(activity,
                "SELECT STAT_NAME FROM SOF_STAT WHERE STAT_NUMBER = 1287").get(0) + ".";
        assertEquals(message, openFavourite(lat + 0.0095, lon));
        assertEquals(message, openFavourite(lat, lon - 0.2));
        assertNull(openFavourite(lat + 0.0085, lon));
        assertNull(openFavourite(lat, lon));

        // Without a place, and with the wrong ones of the old versions
        assertNull(openFavourite(null, null));
        assertNull(openFavourite("", ""));
        assertNull(openFavourite("EMPTY", "EMPTY"));
        assertNull(openFavourite(lat, lat));
        assertNull(openFavourite(0, 0));
    }

    private String openFavourite(Object lat, Object lon) {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        ShadowToast.reset();
        StationEntity favourite = createStation("1287");
        favourite.setName("Работа");
        favourite.setLat(lat == null ? null : lat.toString());
        favourite.setLon(lon == null ? null : lon.toString());

        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        favourites.createStation(favourite);
        String saved = new Gson().toJson(favourites.getStation(favourite));
        open(HtmlRequestCodesEnum.FAVOURITES, null, favourite);
        assertArrivalsAreOpened();
        assertEquals("The favourite is not changed", saved, new Gson().toJson(favourites.getStation(favourite)));
        favourites.deleteStation(favourite);
        favourites.close();
        return ShadowToast.getTextOfLatestToast();
    }

    /**
     * Only a favourite has its own saved place
     */
    @Test
    public void otherScreens_noMessageForAMovedStop() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        StationEntity station = createStation("1287");
        station.setLat("42.75");
        open(HtmlRequestCodesEnum.SINGLE_RESULT, null, station);
        assertArrivalsAreOpened();
        assertNull(ShadowToast.getLatestToast());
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

    private VirtualBoardsStationEntity getOpenedStation() {
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull("The arrivals are not opened: " + ShadowToast.getTextOfLatestToast(), intent);
        return (VirtualBoardsStationEntity) intent.getSerializableExtra(
                Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION);
    }

    private void open(HtmlRequestCodesEnum request, ArrivalsScreen screen, String number) {
        open(request, screen, createStation(number));
    }

    private void open(HtmlRequestCodesEnum request, ArrivalsScreen screen, StationEntity station) {
        new RetrieveVirtualBoardsApi(activity, screen, station, null, request)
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

    @Test
    public void search_theTypedTextIsShownAsItIs() {
        Object[] message = new Object[1];
        ShadowPausedAsyncTask.overrideExecutor(task -> message[0] = ((TextView) ShadowDialog.getLatestDialog().findViewById(android.R.id.message)).getText().toString());

        new RetrieveVirtualBoardsApi(activity, new VirtualBoardsFragment(), createStation("<b>5 & 7"), null,
                HtmlRequestCodesEnum.MULTIPLE_RESULTS).getSumcInformation();

        assertEquals("Извличане на времената на пристигане за <b>5 & 7\u2026", message[0]);
    }

    /**
     * The site sends an error as a good answer
     */
    @Test
    public void errorOfTheSiteInJson_isNotNoVehicles() {
        for (String error : new String[]{"{\"error\":\"x\"}", "{\"message\":{\"details\":\"x\"}}", "[\"error\"]"}) {
            FakeTransportSite.answer(200, error);
            open(HtmlRequestCodesEnum.SINGLE_RESULT);

            assertOnlyMessage(SITE_ERROR);
        }
    }
}
