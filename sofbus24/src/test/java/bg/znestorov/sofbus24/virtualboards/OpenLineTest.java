package bg.znestorov.sofbus24.virtualboards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ListView;
import android.widget.TextView;

import com.nostra13.universalimageloader.core.ImageLoader;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.DroidTransDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.PublicTransport;
import bg.znestorov.sofbus24.main.PublicTransportDialog;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Tests with a tap on a line in the arrivals, that opens the stops of the line
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
public class OpenLineTest {

    // The background tasks wait here, until the test runs them
    private final List<Runnable> tasks = new ArrayList<>();
    private GlobalEntity application;
    private ActivityController<VirtualBoardsTime> controller;

    @Before
    public void setUp() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setPhoneDevice(true);
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    /**
     * All lines and all of their stops, with the real routes of the vehicles. A route can be a short run,
     * the application shows it in the tab of the longer one. The stops change each week, so there are no fixed
     * counts here
     */
    @Test
    public void allLinesAndStops_neverAWrongDirection() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        DroidTransDataSource droidTrans = new DroidTransDataSource(activity);
        droidTrans.open();
        int oneDirection = 0;
        int moreDirections = 0;
        int sureByStop = 0;
        int sureByLastStop = 0;
        int questions = 0;
        Set<String> linesWithQuestion = new LinkedHashSet<>();
        StringBuilder errors = new StringBuilder();
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(
                activity.getDatabasePath("sofbus24.db").getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor lines = database.rawQuery("SELECT PK_VEHI_ID, VEHI_TYPE, VEHI_NUMBER FROM SOF_VEHI", null)) {
            while (lines.moveToNext()) {
                VehicleTypeEnum type = VehicleTypeEnum.valueOf(lines.getString(1));
                String line = lines.getString(2);
                ArrayList<ArrayList<StationEntity>> tabs = new ArrayList<>();
                List<List<String>> numbersInTabs = new ArrayList<>();
                Set<String> stops = new HashSet<>();
                for (Integer route : droidTrans.getVehicleRoutes(type, line)) {
                    tabs.add(droidTrans.getVehicleStations(type, line, route));
                    numbersInTabs.add(getNumbers(tabs.get(tabs.size() - 1)));
                    stops.addAll(numbersInTabs.get(numbersInTabs.size() - 1));
                }
                DirectionsEntity directions = new DirectionsEntity(null, 0, new ArrayList<>(), tabs);
                for (String stop : stops) {
                    int count = 0;
                    for (List<String> tab : numbersInTabs) {
                        count += tab.contains(stop) ? 1 : 0;
                    }
                    oneDirection += count == 1 ? 1 : 0;
                    moreDirections += count > 1 ? 1 : 0;
                }

                try (Cursor routes = database.rawQuery("SELECT DISTINCT VEST_DIRECTION FROM SOF_VEST WHERE"
                        + " FK_VEST_VEHI_ID = " + lines.getInt(0), null)) {
                    while (routes.moveToNext()) {
                        List<String> run = getNumbers(droidTrans.getVehicleStations(type, line, routes.getInt(0)));
                        String lastStop = run.get(run.size() - 1);
                        for (String stop : run) {
                            int direction = directions.findDirection(stop, lastStop);
                            if (direction == -1) {
                                questions++;
                                linesWithQuestion.add(type + " " + line);
                                // Only when two directions go through the stop and then to the same last stop
                                int possible = 0;
                                for (List<String> tab : numbersInTabs) {
                                    possible += tab.contains(stop) && tab.lastIndexOf(lastStop) >= tab.indexOf(stop) ? 1 : 0;
                                }
                                if (possible < 2) {
                                    errors.append(type).append(' ').append(line).append(" asks at ").append(stop)
                                            .append(" to ").append(lastStop).append('\n');
                                }
                            } else if (!isPartOf(run, numbersInTabs.get(direction))
                                    && !isSameDirection(run, numbersInTabs.get(direction))) {
                                errors.append(type).append(' ').append(line).append(" at ").append(stop)
                                        .append(" to ").append(lastStop).append('\n');
                            } else if (directions.findDirection(stop, null) != -1) {
                                sureByStop++;
                            } else {
                                sureByLastStop++;
                            }
                        }
                    }
                }
            }
        } finally {
            droidTrans.close();
        }
        System.out.printf("MEASURE line and stop: one direction %d, more %d; stops of the routes: by the stop %d,"
                        + " by the last stop %d, question %d %s%n", oneDirection, moreDirections, sureByStop,
                sureByLastStop, questions, linesWithQuestion);

        assertEquals("", errors.toString());
        assertTrue(sureByStop > 0 && sureByLastStop > 0);
    }

    @Test
    public void shortRun_theLastStopIsInTheMiddleOfOneDirection() {
        DirectionsEntity directions = createDirections(new String[]{"0001", "0002", "0003", "0004"},
                new String[]{"0004", "0002", "0005", "0001"});

        assertEquals(0, directions.findDirection("0002", "0003"));
        assertEquals(1, directions.findDirection("0002", "0005"));
        assertEquals(1, directions.findDirection("0002", "0001"));
        assertEquals(0, directions.findDirection("0003", null));
        // Not sure: an unknown last stop, a stop that is not in the line
        assertEquals(-1, directions.findDirection("0002", null));
        assertEquals(-1, directions.findDirection("0002", "0009"));
        assertEquals(-1, directions.findDirection("0009", "0004"));
    }

    @Test
    public void tap_opensTheDirectionAtTheStop() {
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.TRAM, VehicleTypeEnum.METRO3}) {
            List<String> lines = getLines(type);
            // The first line, and the last one: for the buses it is a night line
            for (String number : Arrays.asList(lines.get(0), lines.get(lines.size() - 1))) {
                List<ArrayList<StationEntity>> tabs = getTabs(type, number);
                for (int tab = 0; tab < tabs.size(); tab++) {
                    ArrayList<StationEntity> stops = tabs.get(tab);
                    StationEntity stop = getOwnStop(tabs, tab);
                    open(stop, createVehicle(number, type, stops.get(stops.size() - 1).getNumber()));

                    tap(0);

                    Intent intent = shadowOf(controller.get()).getNextStartedActivity();
                    assertNotNull(type + " " + number, intent);
                    assertEquals(PublicTransport.class.getName(), intent.getComponent().getClassName());
                    DirectionsEntity directions = getDirections(intent);
                    assertEquals(type + " " + number, tab, directions.getActiveDirection());
                    assertEquals(stop.getNumber(), directions.getCurrentStation());
                    assertNull(ShadowToast.getLatestToast());
                }
            }
        }
    }

    /**
     * The direction of an arrival is only the last stop, and the history needs the name of the line
     */
    @Test
    public void tap_theLineHasItsOwnDirection() {
        openLine204();
        tap(0);

        VehicleEntity vehicle = getDirections(shadowOf(controller.get()).getNextStartedActivity()).getVehicle();
        assertEquals("Ж.К. ГОЦЕ ДЕЛЧЕВ - Ж.К. ДРУЖБА-2", vehicle.getDirection());
        assertEquals("204", vehicle.getNumber());
        assertNotNull(vehicle.getSkgtExtId());
    }

    @Test
    public void tapOnTablet_opensTheWindow() {
        application.setPhoneDevice(false);
        openLine204();
        tap(0);

        assertEquals(PublicTransportDialog.class.getName(),
                shadowOf(controller.get()).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void notSure_theQuestionForTheDirection() {
        openQuestion();
        assertNull(shadowOf(controller.get()).getNextStartedActivity());
        AlertDialog question = (AlertDialog) ShadowDialog.getLatestDialog();
        assertEquals("Автобус 204: Изберете посока", shadowOf(question).getTitle().toString());
        assertEquals(2, question.getListView().getCount());

        shadowOf(question).clickOnItem(1);
        DirectionsEntity directions = getDirections(shadowOf(controller.get()).getNextStartedActivity());
        assertEquals(1, directions.getActiveDirection());
        assertEquals("9998", directions.getCurrentStation());
    }

    @Test
    public void missingLine_onlyAMessage() {
        open(getStops().get(3), createVehicle("9999", VehicleTypeEnum.BUS, null));
        tap(0);

        assertNull(shadowOf(controller.get()).getNextStartedActivity());
        assertEquals("Автобус 9999 не е в текущия списък с линии.", ShadowToast.getTextOfLatestToast());

        // The next tap works
        tap(0);
        assertEquals(2, ShadowToast.shownToastCount());
    }

    @Test
    public void doubleTap_opensOneScreen() {
        openLine204();
        ListView list = getList();
        click(list, 0);
        click(list, 0);
        runTasks();
        // The new screen is still not shown
        click(list, 0);
        runTasks();

        assertNotNull(shadowOf(controller.get()).getNextStartedActivity());
        assertNull(shadowOf(controller.get()).getNextStartedActivity());

        // Back from the stops, a new tap opens the line again
        controller.pause().stop().restart().start().resume();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        tap(0);
        assertNotNull(shadowOf(controller.get()).getNextStartedActivity());
    }

    @Test
    public void screenBehindAnotherApplication_nothingIsOpened() {
        openLine204();
        click(getList(), 0);
        controller.pause().stop();
        runTasks();

        assertNull(shadowOf(controller.get()).getNextStartedActivity());
        assertFalse(ShadowDialog.getLatestDialog().isShowing());
    }

    @Test
    public void afterRotationAndRefresh_theTapUsesTheNewArrivals() {
        openLine204();
        controller.recreate();
        shadowOf(Looper.getMainLooper()).idle();
        StationEntity stop = getStops().get(3);
        controller.get().refreshVirtualBoardsTimeFragment(createStation(stop,
                createVehicle("9999", VehicleTypeEnum.TRAM, null)), "");
        shadowOf(Looper.getMainLooper()).idle();
        tap(0);

        assertEquals("Трамвай 9999 не е в текущия списък с линии.", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void rowOfALine_canBeOpenedAndHasATouchColor() {
        // As with TalkBack
        shadowOf(application.getSystemService(AccessibilityManager.class)).setEnabled(true);
        for (String size : new String[]{"small-port", "normal-port", "normal-land"}) {
            RuntimeEnvironment.setQualifiers("bg-" + size + "-xhdpi");
            openLine204();
            ListView list = getList();
            Drawable selector = list.getSelector();
            assertFalse(size, selector instanceof ColorDrawable
                    && ((ColorDrawable) selector).getColor() == Color.TRANSPARENT);

            AccessibilityNodeInfo row = list.getChildAt(0).createAccessibilityNodeInfo();
            assertTrue(size, row.isClickable() && row.isEnabled());
            assertTrue(size, row.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK));
        }
    }

    /**
     * The touch color is under the row, so the row must not cover it
     */
    @Test
    public void touchedRow_changesItsColorInAllThemes() throws Exception {
        for (String theme : new String[]{"Light", "Dark", "Amoled"}) {
            PreferenceManager.getDefaultSharedPreferences(application).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_THEME, "sofbusTheme" + theme).commit();
            openLine204();
            // Android draws the touch color only in the window with the focus
            controller.windowFocusChanged(true);
            ListView list = getList();
            View row = list.getChildAt(0);
            int x = row.getWidth() * 3 / 4;
            int y = row.getTop() + 3;
            int before = draw(list).getPixel(x, y);

            long time = SystemClock.uptimeMillis();
            list.dispatchTouchEvent(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, row.getTop() + 10, 0));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
            Bitmap touched = draw(list);

            assertTrue(theme, row.isPressed());
            assertNotEquals(theme, before, touched.getPixel(x, y));
        }
    }

    @Test
    public void screenOfTheLine_startsAtTheMarkedStop() {
        for (String language : new String[]{"bg", "en"}) {
            PreferenceManager.getDefaultSharedPreferences(application).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            openLine204();
            tap(0);
            Intent intent = shadowOf(controller.get()).getNextStartedActivity();
            DirectionsEntity directions = getDirections(intent);
            int position = getNumbers(directions.getDirectionsList().get(0)).indexOf(directions.getCurrentStation());
            assertTrue(position > 5);

            ActivityController<PublicTransport> line = Robolectric.buildActivity(PublicTransport.class, intent).setup();
            runTasks();
            ListView list = findList(line.get(), directions.getCurrentStation());
            assertEquals(position - 2, list.getFirstVisiblePosition());
            int marked = 0;
            for (int i = 0; i < list.getChildCount(); i++) {
                View row = list.getChildAt(i);
                String text = ((TextView) row.findViewById(R.id.pt_item_station_number)).getText().toString();
                boolean isCurrent = i == 2;
                assertEquals(text, isCurrent, row.isActivated());
                assertEquals(text, isCurrent, text.endsWith(
                        "bg".equals(language) ? " · текуща спирка" : " · current stop"));
                marked += isCurrent ? 1 : 0;
            }
            assertEquals(1, marked);

            // The place, to which the user scrolled, stays after a rotation
            list.setSelection(0);
            runTasks();
            Bundle state = new Bundle();
            line.pause().stop().saveInstanceState(state).destroy();
            line = Robolectric.buildActivity(PublicTransport.class, intent).setup(state);
            runTasks();
            assertEquals(0, findList(line.get(), directions.getCurrentStation()).getFirstVisiblePosition());
        }
    }

    private static Bitmap draw(View view) {
        View window = view.getRootView();
        Bitmap picture = Bitmap.createBitmap(window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
        window.draw(new Canvas(picture));
        Rect place = new Rect(0, 0, view.getWidth(), view.getHeight());
        ((ViewGroup) window).offsetDescendantRectToMyCoords(view, place);
        return Bitmap.createBitmap(picture, place.left, place.top, place.width(), place.height());
    }

    private void openLine204() {
        ArrayList<StationEntity> stops = getStops();
        open(stops.get(stops.size() / 2), createVehicle("204", VehicleTypeEnum.BUS,
                stops.get(stops.size() - 1).getNumber()));
    }

    /**
     * The line does not go through this stop, for example because of a repair
     */
    private void openQuestion() {
        StationEntity stop = new StationEntity("1", "9998", "ТЕСТ", "42.62", "23.297", VehicleTypeEnum.BTT, "");
        open(stop, createVehicle("204", VehicleTypeEnum.BUS, null));
        tap(0);
    }

    private void open(StationEntity stop, VehicleEntity vehicle) {
        Intent intent = new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION,
                createStation(stop, vehicle));
        controller = Robolectric.buildActivity(VirtualBoardsTime.class, intent).setup();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void tap(int position) {
        click(getList(), position);
        runTasks();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private static void click(ListView list, int position) {
        list.performItemClick(list.getChildAt(position), position, position);
    }

    private ListView getList() {
        return controller.get().findViewById(android.R.id.list);
    }

    private void runTasks() {
        for (Runnable task : new ArrayList<>(tasks)) {
            task.run();
        }
        tasks.clear();
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * Each direction has its own list in the pager
     */
    private static ListView findList(Activity activity, String station) {
        ViewGroup pager = activity.findViewById(R.id.pt_pager);
        for (int i = 0; i < pager.getChildCount(); i++) {
            ListView list = pager.getChildAt(i).findViewById(android.R.id.list);
            for (int j = 0; j < list.getCount(); j++) {
                if (((StationEntity) list.getItemAtPosition(j)).getNumber().equals(station)) {
                    return list;
                }
            }
        }
        throw new AssertionError("No list with " + station);
    }

    /**
     * The stops of the first direction of bus 204
     */
    private ArrayList<StationEntity> getStops() {
        return getTabs(VehicleTypeEnum.BUS, "204").get(0);
    }

    private List<ArrayList<StationEntity>> getTabs(VehicleTypeEnum type, String line) {
        DroidTransDataSource droidTrans = new DroidTransDataSource(TestSupport.createActivityWithStationsDb());
        droidTrans.open();
        List<ArrayList<StationEntity>> tabs = new ArrayList<>();
        for (Integer route : droidTrans.getVehicleRoutes(type, line)) {
            tabs.add(droidTrans.getVehicleStations(type, line, route));
        }
        droidTrans.close();
        return tabs;
    }

    private List<String> getLines(VehicleTypeEnum type) {
        DroidTransDataSource droidTrans = new DroidTransDataSource(TestSupport.createActivityWithStationsDb());
        droidTrans.open();
        try {
            return droidTrans.getVehicleNumbers(type);
        } finally {
            droidTrans.close();
        }
    }

    /**
     * Get a stop that is only in this direction
     */
    private static StationEntity getOwnStop(List<ArrayList<StationEntity>> tabs, int tab) {
        for (StationEntity stop : tabs.get(tab)) {
            int count = 0;
            for (ArrayList<StationEntity> otherTab : tabs) {
                count += getNumbers(otherTab).contains(stop.getNumber()) ? 1 : 0;
            }
            if (count == 1) {
                return stop;
            }
        }
        throw new AssertionError("No stop that is only in the direction " + tab);
    }

    private static DirectionsEntity getDirections(Intent intent) {
        return (DirectionsEntity) intent.getSerializableExtra(Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE);
    }

    private static VehicleEntity createVehicle(String number, VehicleTypeEnum type, String lastStop) {
        VehicleEntity vehicle = new VehicleEntity(number, type, "⮕ ТЕСТ");
        vehicle.setArrivalTimes(new ArrayList<>(Collections.singletonList("10:05")));
        vehicle.setLastStation(lastStop);
        return vehicle;
    }

    private static VirtualBoardsStationEntity createStation(StationEntity stop, VehicleEntity vehicle) {
        return new VirtualBoardsStationEntity(stop, new Date(), new Date(),
                new ArrayList<>(Collections.singletonList(vehicle)));
    }

    private static DirectionsEntity createDirections(String[]... tabs) {
        ArrayList<ArrayList<StationEntity>> directions = new ArrayList<>();
        for (String[] tab : tabs) {
            ArrayList<StationEntity> stations = new ArrayList<>();
            for (String number : tab) {
                StationEntity station = new StationEntity();
                station.setNumber(number);
                stations.add(station);
            }
            directions.add(stations);
        }
        return new DirectionsEntity(null, 0, new ArrayList<>(Arrays.asList("А - Б", "Б - А")), directions);
    }

    private static List<String> getNumbers(List<StationEntity> stations) {
        List<String> numbers = new ArrayList<>();
        for (StationEntity station : stations) {
            numbers.add(station.getNumber());
        }
        return numbers;
    }

    /**
     * The city gives bus 63 twice to one end, only with the places of two stops changed. It is shown in one tab
     */
    private static boolean isSameDirection(List<String> run, List<String> tab) {
        return run.size() == tab.size() && run.get(0).equals(tab.get(0))
                && run.get(run.size() - 1).equals(tab.get(tab.size() - 1))
                && new HashSet<>(run).equals(new HashSet<>(tab));
    }

    private static boolean isPartOf(List<String> run, List<String> tab) {
        int position = 0;
        for (String number : tab) {
            if (position < run.size() && run.get(position).equals(number)) {
                position++;
            }
        }
        return position == run.size();
    }
}
