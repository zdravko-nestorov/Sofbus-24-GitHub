package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.nostra13.universalimageloader.core.ImageLoader;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.History;
import bg.znestorov.sofbus24.main.PublicTransport;
import bg.znestorov.sofbus24.main.PublicTransportDialog;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.main.VirtualBoardsTimeDialog;
import bg.znestorov.sofbus24.main.WebPage;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.widget.ArrivalsWidgetStationActivity;

/**
 * Tests with many screens that open each other. The number of the screens is only in {@link ScreenChain}
 */
@RunWith(RobolectricTestRunner.class)
public class ScreenChainTest {

    private static final int MAX = ScreenChain.MAX_SCREENS;
    private final List<ActivityController<? extends Activity>> screens = new ArrayList<>();

    @Before
    public void setUp() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
    }

    @Test
    public void manyScreens_onlyTheLastOnesAndTheFirstStay() {
        open(History.class);
        openChain(3 * MAX, VirtualBoardsTime.class, PublicTransport.class);

        assertOpen(MAX, true);
        for (int step = 0; step < MAX; step++) {
            back();
        }
        assertEquals(History.class, getTop().getClass());
        assertFalse(getTop().isFinishing());
    }

    @Test
    public void oneScreenAtATime_isClosedAndNeverTheNewOne() {
        open(History.class);
        for (int count = 1; count <= 3 * MAX; count++) {
            openChain(1, VirtualBoardsTime.class);
            assertOpen(Math.min(count, MAX), true);
        }
    }

    @Test
    public void tablet_isTheSame() {
        open(History.class);
        openChain(3 * MAX, VirtualBoardsTimeDialog.class, PublicTransportDialog.class);

        assertOpen(MAX, true);
    }

    @Test
    public void arrivalsFromTheWidget_areAFirstScreen() {
        open(ArrivalsWidgetStationActivity.class);
        openChain(3 * MAX, PublicTransport.class, VirtualBoardsTime.class);

        assertOpen(MAX, true);
    }

    @Test
    public void rotation_isNotANewScreen() {
        open(History.class);
        openChain(MAX, VirtualBoardsTime.class, PublicTransport.class);
        for (int turn = 0; turn < 3; turn++) {
            rotate(screens.size() - 1);
        }
        assertOpen(MAX, true);

        // The rotated screen has its old place: it is the last one that closes
        openChain(MAX - 1, VirtualBoardsTime.class);
        assertOpen(MAX, true);
        openChain(1, VirtualBoardsTime.class);
        assertOpen(MAX, true);
    }

    /**
     * On a tablet all windows are visible, so Android creates all of them again
     */
    @Test
    public void rotationOfAllScreens_keepsTheirOrder() {
        open(History.class);
        openChain(MAX, VirtualBoardsTimeDialog.class, PublicTransportDialog.class);
        for (int screen = screens.size() - 1; screen > 0; screen--) {
            rotate(screen);
        }
        openChain(1, VirtualBoardsTimeDialog.class);

        assertOpen(MAX, true);
    }

    @Test
    public void stepBackAndForward_countsOnlyTheOpenScreens() {
        open(History.class);
        openChain(MAX, VirtualBoardsTime.class);
        // Android destroys a closed screen a little later
        screens.remove(screens.size() - 1).get().finish();
        openChain(1, PublicTransport.class);

        assertOpen(MAX, true);
        assertFalse(screens.get(1).get().isFinishing());
    }

    /**
     * After the application was stopped, or with "Don't keep activities"
     */
    @Test
    public void screensThatAndroidCreatesAgain_areNotClosed() {
        open(History.class);
        openChain(MAX, VirtualBoardsTime.class);
        List<Bundle> states = new ArrayList<>();
        for (int screen = 1; screen <= MAX; screen++) {
            Bundle state = new Bundle();
            screens.get(screen).pause().stop().saveInstanceState(state).destroy();
            states.add(state);
        }
        for (int screen = 1; screen <= MAX; screen++) {
            screens.set(screen, Robolectric.buildActivity(VirtualBoardsTime.class, createIntent())
                    .setup(states.get(screen - 1)));
        }
        List<ActivityController<? extends Activity>> restored = new ArrayList<>(screens);
        openChain(3 * MAX, PublicTransport.class);

        for (ActivityController<? extends Activity> screen : restored) {
            assertFalse(screen.get().isFinishing());
        }
        assertOpen(MAX, false);
    }

    @Test
    public void webPage_countsToo() {
        open(History.class);
        openChain(MAX, VirtualBoardsTime.class, PublicTransport.class);
        openChain(1, WebPage.class);

        assertTrue(screens.get(1).get().isFinishing());
        assertOpen(MAX, true);
    }

    @SafeVarargs
    private final void openChain(int count, Class<? extends Activity>... types) {
        for (int screen = 0; screen < count; screen++) {
            open(types[screen % types.length]);
        }
    }

    private void open(Class<? extends Activity> type) {
        if (!screens.isEmpty()) {
            screens.get(screens.size() - 1).pause().stop();
        }
        screens.add(Robolectric.buildActivity(type, createIntent()).setup());
    }

    private void back() {
        Activity top = getTop();
        top.finish();
        screens.removeIf(screen -> screen.get().isFinishing());
    }

    private Activity getTop() {
        return screens.get(screens.size() - 1).get();
    }

    private void rotate(int screen) {
        screens.get(screen).recreate();
    }

    /**
     * The last screens are open, and with "onlyThem" all others over the first one are closed
     */
    private void assertOpen(int count, boolean onlyThem) {
        assertFalse(screens.get(0).get().isFinishing());
        for (int screen = 1; screen < screens.size(); screen++) {
            boolean isLast = screen >= screens.size() - count;
            if (isLast || onlyThem) {
                assertEquals("Screen " + screen + " of " + screens.size(), !isLast,
                        screens.get(screen).get().isFinishing());
            }
        }
    }

    /**
     * All screens are with the same stop and the same line
     */
    private static Intent createIntent() {
        VehicleEntity line = new VehicleEntity("204", VehicleTypeEnum.BUS, "");
        StationEntity stop = new StationEntity("1287", "1287", "ПЛ. ОРЛОВ МОСТ", "42.69", "23.33",
                VehicleTypeEnum.BTT, "");
        ArrayList<ArrayList<StationEntity>> stops = new ArrayList<>();
        stops.add(new ArrayList<>(Collections.singletonList(stop)));
        return new Intent()
                .putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION, new VirtualBoardsStationEntity(
                        stop, new Date(), new Date(), new ArrayList<>(Collections.singletonList(line))))
                .putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_VEHICLE, line)
                .putExtra(Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE, new DirectionsEntity(line, 0,
                        new ArrayList<>(Collections.singletonList("А - Б")), stops))
                .putExtra(WebPage.BUNDLE_VEHICLE, line);
    }
}
