package bg.znestorov.sofbus24.virtualboards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.HtmlRequestCodesEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;

/**
 * What the user sees after each answer of the transport site
 */
@RunWith(RobolectricTestRunner.class)
public class RetrieveVirtualBoardsApiTest {

    private static final String GOOD_ANSWER = "{\"A94\":{\"name\":\"94\",\"ext_id\":\"A94\",\"type\":1,"
            + "\"route_name\":\"СТАНЦИЯ - ТЕСТ\",\"last_stop\":\"A0682\",\"details\":[{\"t\":5}]}}";

    private Activity activity;

    @BeforeClass
    public static void setUpSite() {
        FakeTransportSite.install();
    }

    @Before
    public void setUp() {
        FakeTransportSite.reset();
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

            assertNull("The arrivals are opened", shadowOf(activity).getNextStartedActivity());
            assertNotNull("No message", ShadowToast.getTextOfLatestToast());
        }
    }

    @Test
    public void notJson_refreshClearsTheList() {
        FakeTransportSite.answer(200, "<html>error</html>");
        ArrivalsScreen screen = refresh();

        assertEquals(1, screen.refreshes);
        assertNull(screen.station);
        assertNotNull(screen.text);
    }

    private void assertArrivalsAreOpened() {
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull("The arrivals are not opened: " + ShadowToast.getTextOfLatestToast(), intent);
    }

    private void open(HtmlRequestCodesEnum request) {
        new RetrieveVirtualBoardsApi(activity, null, createStation("1287"), null, request)
                .getSumcInformation();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private ArrivalsScreen refresh() {
        ArrivalsScreen screen = new ArrivalsScreen();
        new RetrieveVirtualBoardsApi(activity, screen, createStation("1287"), null,
                HtmlRequestCodesEnum.REFRESH).getSumcInformation();
        shadowOf(Looper.getMainLooper()).idle();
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
