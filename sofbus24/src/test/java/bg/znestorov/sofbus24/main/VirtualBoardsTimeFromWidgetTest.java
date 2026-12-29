package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import com.nostra13.universalimageloader.core.ImageLoader;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.util.ReflectionHelpers;

import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Executor;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.Sofbus24SQLite;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.history.HistoryOfSearches;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.virtualboards.FakeTransportSite;

/**
 * The screen with the arrivals when it is opened from the widget, so it loads them itself
 */
@RunWith(RobolectricTestRunner.class)
public class VirtualBoardsTimeFromWidgetTest {

    private static final String GOOD_ANSWER = "{\"A94\":{\"name\":\"94\",\"ext_id\":\"A94\",\"type\":1,"
            + "\"route_name\":\"СТАНЦИЯ - ТЕСТ\",\"last_stop\":\"A0682\",\"details\":[{\"t\":5}]}}";

    @Before
    public void setUp() {
        FakeTransportSite.install();
        FakeTransportSite.reset();
        SkgtCookiesCacheUtils.clearCookiesCache();
        Activity activity = TestSupport.createActivityWithStationsDb();

        // Do not download the picture of the stop
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
    }

    /**
     * The arrivals widget has no information from the site before it opens the screen
     */
    @Test
    public void noInformation_theNumberOfTheStopIsChanged() {
        FakeTransportSite.answer(200, "{}");
        ActivityController<VirtualBoardsTime> controller = start("9999", Runnable::run);

        assertEquals("Номерът на спирка ПЛ. ОРЛОВ МОСТ (9999) е променен. Моля, потърсете спирката по име.",
                getEmptyText(controller.get()));
    }

    @Test
    public void noInformationAfterAGoodAnswer_theNumberIsNotChanged() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        ActivityController<VirtualBoardsTime> controller = start("9999", Runnable::run);
        assertEquals(Collections.singletonList("94"), getShownLines(controller.get()));

        FakeTransportSite.reset();
        FakeTransportSite.answer(200, "{}");
        shadowOf(controller.get()).clickMenuItem(R.id.action_vb_time_refresh);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("В момента сайтът на ЦГМ не дава информация за ПЛ. ОРЛОВ МОСТ (9999)."
                + " Моля, опитайте пак по-късно.", getEmptyText(controller.get()));
    }

    /**
     * The stop is taken from the database. Its short name is only shown, the history has the whole one
     */
    @Test
    public void onRequest_theHistoryKeepsTheWholeName() {
        ReflectionHelpers.setStaticField(HistoryOfSearches.class, "instance", null);
        FakeTransportSite.answer(200, GOOD_ANSWER);
        ActivityController<VirtualBoardsTime> controller = start("2696", Runnable::run);

        Activity activity = controller.get();
        assertEquals("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР (2696)",
                ((TextView) activity.findViewById(R.id.vb_time_station_caption)).getText().toString());
        String time = ((TextView) activity.findViewById(R.id.vb_time_current_time)).getText().toString();
        assertTrue(time, time.endsWith(" · по желание"));
        String history = HistoryOfSearches.getInstance(activity).getLastHistoryEntity(activity).getHistoryValue();
        assertTrue(history, history.contains("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"));
    }

    /**
     * The stop is in the intent of the widget, so the screen is opened without the database too, for example
     * when there is no free space for it. "On request" may stay in the name then.
     */
    @Test
    public void databaseCanNotBeOpened_theScreenIsOpened() {
        FakeTransportSite.answer(200, GOOD_ANSWER);
        Activity activity = Robolectric.setupActivity(Activity.class);
        assertTrue(activity.deleteDatabase(Sofbus24SQLite.DB_NAME));
        assertTrue(activity.getDatabasePath(Sofbus24SQLite.DB_NAME).mkdir());

        for (String name : new String[]{"ПЛ. ОРЛОВ МОСТ", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"}) {
            ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
            Intent intent = new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_LOAD, true)
                    .putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION, new VirtualBoardsStationEntity(
                            new StationEntity("2220", "2696", name, "42.62", "23.297", VehicleTypeEnum.BTT, ""),
                            new Date(), new Date(), new ArrayList<>()));
            activity = Robolectric.buildActivity(VirtualBoardsTime.class, intent).setup().get();
            shadowOf(Looper.getMainLooper()).idle();

            String caption = ((TextView) activity.findViewById(R.id.vb_time_station_caption)).getText().toString();
            assertTrue(caption, caption.startsWith(name.split(" - ")[0]) && caption.endsWith("(2696)"));
            assertFalse(activity.isFinishing());
        }
    }

    /**
     * There is no picture for this extra
     */
    @Test
    public void doubledecker_isShownWithoutAPicture() {
        FakeTransportSite.answer(200, GOOD_ANSWER.replace("{\"t\":5}", "{\"t\":5,\"ac\":true,\"dd\":true}"));
        ActivityController<VirtualBoardsTime> controller = start("2696", Runnable::run);

        assertEquals(Collections.singletonList("94"), getShownLines(controller.get()));
        TextView times = controller.get().findViewById(R.id.cs_list_item_vehicle_time);
        assertEquals(1, ((Spanned) times.getText()).getSpans(0, times.length(), ImageSpan.class).length);
        assertFalse(times.getText().toString(), times.getText().toString().contains("ic_vb_"));
        assertTrue(times.getContentDescription().toString(),
                times.getContentDescription().toString().contains("Климатик Двуетажен"));
    }

    @Test
    public void everyLoadShowsProgress() {
        List<Runnable> tasks = new ArrayList<>();
        FakeTransportSite.answer(new UnknownHostException("www.sofiatraffic.bg"));
        ActivityController<VirtualBoardsTime> controller = start("2696", tasks::add);
        assertLoads(controller.get(), tasks);
        assertEquals(Collections.emptyList(), getShownLines(controller.get()));

        // The list is empty, so it is loaded again after a rotation
        FakeTransportSite.reset();
        FakeTransportSite.answer(200, GOOD_ANSWER);
        controller.recreate();
        shadowOf(Looper.getMainLooper()).idle();
        assertLoads(controller.get(), tasks);
        assertEquals(Collections.singletonList("94"), getShownLines(controller.get()));
    }

    /**
     * Check that the progress is visible until the end of the only load
     */
    private static void assertLoads(Activity activity, List<Runnable> tasks) {
        assertEquals(View.VISIBLE, activity.findViewById(R.id.vb_time_loading).getVisibility());
        assertEquals(1, tasks.size());
        tasks.remove(0).run();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.GONE, activity.findViewById(R.id.vb_time_loading).getVisibility());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.vb_time_fragment).getVisibility());
    }

    private static ActivityController<VirtualBoardsTime> start(String number, Executor executor) {
        ShadowPausedAsyncTask.overrideExecutor(executor);
        Date time = new Date();
        VirtualBoardsStationEntity station = new VirtualBoardsStationEntity(new StationEntity("2220", number,
                "ПЛ. ОРЛОВ МОСТ", "42.6199401895", "23.2973613422", VehicleTypeEnum.BTT, ""),
                time, time, new ArrayList<>());
        ActivityController<VirtualBoardsTime> controller = Robolectric.buildActivity(VirtualBoardsTime.class,
                new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION, station)
                        .putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_LOAD, true)).setup();
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private static String getEmptyText(Activity activity) {
        return ((TextView) activity.findViewById(R.id.vb_list_empty_text)).getText().toString();
    }

    private static List<String> getShownLines(Activity activity) {
        ListView list = activity.findViewById(android.R.id.list);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < list.getCount(); i++) {
            lines.add(((VehicleEntity) list.getItemAtPosition(i)).getNumber());
        }
        return lines;
    }

}
