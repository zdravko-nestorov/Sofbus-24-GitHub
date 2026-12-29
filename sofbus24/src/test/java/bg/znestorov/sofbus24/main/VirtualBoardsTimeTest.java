package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.os.Parcel;
import android.os.Parcelable;
import android.text.Layout;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import com.nostra13.universalimageloader.core.ImageLoader;

import static org.junit.Assert.assertNull;
import android.app.AlertDialog;
import android.preference.PreferenceManager;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Tests with the name of the stop and the time of the data on the screen with the arrivals
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VirtualBoardsTimeTest {

    private static final String PORTRAIT = "bg-w360dp-h640dp-port-xhdpi";
    private static final String LANDSCAPE = "bg-w640dp-h360dp-land-xhdpi";
    private static final String SHORT_NAME = "ПЛ. ОРЛОВ МОСТ";
    // The longest name in the database with the stops
    private static final String LONG_NAME = "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ";
    // A favourite can have a name that the user wrote, and it is shown as it is
    private static final String LONG_NAME_OF_THE_USER = "МОЯТА " + LONG_NAME;

    // The intent as the system has it
    private static Intent savedIntent;

    @Before
    public void setUp() {
        Activity activity = TestSupport.createActivityWithStationsDb();

        // Do not download the picture of the stop
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    public void portrait_theNumberAfterALongNameIsVisible() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME));
    }

    @Test
    @Config(qualifiers = PORTRAIT, fontScale = 2f)
    public void portraitWithTheLargestFont_theNumberAfterALongNameIsVisible() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME));
    }

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 2f)
    public void landscapeWithTheLargestFont_theNumberAfterALongNameIsVisible() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME));
    }

    @Test
    public void onRequest_theEndingIsAfterTheTime() throws Exception {
        ActivityController<VirtualBoardsTime> controller = start(LONG_NAME);
        assertEquals("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР (2696)", getCaption(controller.get()));
        assertEquals("Информация към 28.12.2026, 09:00 · по желание", getTimeLine(controller.get()));

        controller.get().refreshVirtualBoardsTimeFragment(createStation(LONG_NAME, 10, "183"), "");
        assertEquals("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР (2696)", getCaption(controller.get()));
        assertEquals("Информация към 28.12.2026, 10:00 · по желание", getTimeLine(controller.get()));

        // The same after the process is stopped
        controller = startAgain(controller);
        assertEquals("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР (2696)", getCaption(controller.get()));
        assertEquals("Информация към 28.12.2026, 10:00 · по желание", getTimeLine(controller.get()));
    }

    @Test
    public void withoutTheEnding_theTimeIsAlone() throws Exception {
        Activity activity = open(SHORT_NAME);

        assertEquals(SHORT_NAME + " (2696)", getCaption(activity));
        assertEquals("Информация към 28.12.2026, 09:00", getTimeLine(activity));
    }

    @Test
    public void nameOfTheUser_isShownAsItIsWritten() throws Exception {
        Activity activity = open("МОЯТА - ПО ЖЕЛАНИЕ");

        assertEquals("МОЯТА - ПО ЖЕЛАНИЕ (2696)", getCaption(activity));
        assertEquals("Информация към 28.12.2026, 09:00", getTimeLine(activity));
    }

    @Test
    public void onRequest_englishApplication() throws Exception {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        VirtualBoardsStationEntity station = createStation("RAZKLONA ZA DRAGALEVSKI MANASTIR - PO ZHELANIE", 9);
        station.setOriginalName(LONG_NAME);

        Activity activity = start(station).get();

        assertEquals("RAZKLONA ZA DRAGALEVSKI MANASTIR (2696)", getCaption(activity));
        assertEquals("Information at 28.12.2026, 09:00 · on request", getTimeLine(activity));
    }

    /**
     * Only the shown name is short
     */
    @Test
    public void onRequest_theFavouriteKeepsTheWholeName() throws Exception {
        Activity activity = open(LONG_NAME);

        shadowOf(activity).clickMenuItem(R.id.action_vb_time_favourites);

        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        String name = favourites.getStation(createStation(LONG_NAME, 9)).getName();
        favourites.close();
        assertEquals(LONG_NAME, name);
    }

    @Test
    @Config(qualifiers = PORTRAIT, fontScale = 2f)
    public void portraitWithTheLargestFont_theNameOfTheUserIsWhole() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME_OF_THE_USER));
    }

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 2f)
    public void landscapeWithTheLargestFont_theNameOfTheUserIsWhole() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME_OF_THE_USER));
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    public void normalFont_thePictureHasTheSameHeight() throws Exception {
        for (String name : new String[]{SHORT_NAME, LONG_NAME}) {
            Activity activity = open(name);

            int height = activity.getResources().getDimensionPixelSize(R.dimen.vb_time_image_street_view_height);
            assertEquals(height, activity.findViewById(R.id.vb_time_street_view_image).getHeight());
            assertEquals(height, activity.findViewById(R.id.vb_time_street_view).getHeight());
        }
    }

    /**
     * Google Maps can be switched off. The stop has coordinates, so the message is not about them
     */
    @Test
    public void streetView_noApplicationForIt() throws Exception {
        GlobalEntity application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setServicesAvailable(true);
        application.setGoogleStreetViewAvailable(true);
        Activity activity = open(SHORT_NAME);
        shadowOf(application).checkActivities(true);

        activity.findViewById(R.id.vb_time_street_view_button).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertNull(ShadowToast.getLatestToast());
        assertEquals(activity.getString(R.string.app_google_street_view_msg),
                shadowOf((AlertDialog) ShadowDialog.getLatestDialog()).getMessage().toString());
    }

    @Test
    public void percentInTheName() throws Exception {
        TextView caption = open("100% ПАРК").findViewById(R.id.vb_time_station_caption);

        assertEquals("100% ПАРК (2696)", caption.getText().toString());
    }

    @Test
    public void stoppedProcess_keepsTheTimeOfTheData() throws Exception {
        ActivityController<VirtualBoardsTime> controller = start(SHORT_NAME);
        controller.get().refreshVirtualBoardsTimeFragment(createStation(SHORT_NAME, 10, "183"), "");
        assertEquals("28.12.2026, 10:00", getShownTime(controller.get()));

        controller = startAgain(controller);
        assertEquals("28.12.2026, 10:00", getShownTime(controller.get()));
        assertEquals(Collections.singletonList("183"), getShownLines(controller.get()));

        // The next refresh changes the time and the lines together
        controller.get().refreshVirtualBoardsTimeFragment(createStation(SHORT_NAME, 11, "204"), "");
        assertEquals("28.12.2026, 11:00", getShownTime(controller.get()));
        assertEquals(Collections.singletonList("204"), getShownLines(controller.get()));

        controller = startAgain(controller);
        assertEquals("28.12.2026, 11:00", getShownTime(controller.get()));
        assertEquals(Collections.singletonList("204"), getShownLines(controller.get()));
    }

    @Test
    public void stoppedProcess_failedRefreshKeepsTheTimeOfTheLastData() throws Exception {
        ActivityController<VirtualBoardsTime> controller = start(SHORT_NAME);
        controller.get().refreshVirtualBoardsTimeFragment(createStation(SHORT_NAME, 10, "183"), "");
        controller.get().refreshVirtualBoardsTimeFragment(null, "");
        assertEquals("28.12.2026, 10:00", getShownTime(controller.get()));

        assertEquals("28.12.2026, 10:00", getShownTime(startAgain(controller).get()));
    }

    @Test
    public void stoppedProcess_withoutARefresh() throws Exception {
        ActivityController<VirtualBoardsTime> controller = start(SHORT_NAME);
        String time = getShownTime(controller.get());

        controller = startAgain(controller);
        assertEquals(time, getShownTime(controller.get()));
        assertEquals(SHORT_NAME + " (2696)",
                ((TextView) controller.get().findViewById(R.id.vb_time_station_caption)).getText().toString());
    }

    @Test
    public void rotation_keepsTheTimeOfTheData() throws Exception {
        ActivityController<VirtualBoardsTime> controller = start(SHORT_NAME);
        controller.get().refreshVirtualBoardsTimeFragment(createStation(SHORT_NAME, 10, "183"), "");

        controller.recreate();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("28.12.2026, 10:00", getShownTime(controller.get()));
        assertEquals(Collections.singletonList("183"), getShownLines(controller.get()));
    }

    /**
     * Stop the process and open the screen again. The system has only a copy of the state and of the
     * first intent
     */
    private static ActivityController<VirtualBoardsTime> startAgain(
            ActivityController<VirtualBoardsTime> controller) {
        Bundle state = new Bundle();
        controller.pause().stop().saveInstanceState(state).destroy();

        ActivityController<VirtualBoardsTime> newController = Robolectric
                .buildActivity(VirtualBoardsTime.class, copy(savedIntent)).setup(copy(state));
        shadowOf(Looper.getMainLooper()).idle();
        return newController;
    }

    private static <T extends Parcelable> T copy(T object) {
        Parcel parcel = Parcel.obtain();
        parcel.writeParcelable(object, 0);
        parcel.setDataPosition(0);
        T copy = parcel.readParcelable(VirtualBoardsTime.class.getClassLoader());
        parcel.recycle();
        return copy;
    }

    private static String getShownTime(Activity activity) {
        String text = ((TextView) activity.findViewById(R.id.vb_time_current_time)).getText().toString();
        return text.substring(text.length() - "28.12.2026, 10:00".length());
    }

    private static List<String> getShownLines(Activity activity) {
        ListView list = activity.findViewById(android.R.id.list);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < list.getCount(); i++) {
            lines.add(((VehicleEntity) list.getItemAtPosition(i)).getNumber());
        }
        return lines;
    }

    private static void assertWholeCaptionIsVisible(Activity activity) {
        View picture = activity.findViewById(R.id.vb_time_street_view);
        TextView caption = activity.findViewById(R.id.vb_time_station_caption);
        assertTrue(caption.getText().toString().endsWith("(2696)"));

        // The text is not wider than its view and has no dots at the end
        Layout layout = caption.getLayout();
        for (int line = 0; line < layout.getLineCount(); line++) {
            assertEquals(0, layout.getEllipsisCount(line));
            assertTrue("line " + line, layout.getLineRight(line) <= caption.getWidth());
        }

        // The date, the time of the information and "on request" are not cut too
        TextView timeView = activity.findViewById(R.id.vb_time_current_time);
        Layout currentTime = timeView.getLayout();
        for (int line = 0; line < currentTime.getLineCount(); line++) {
            assertEquals("the time, line " + line, 0, currentTime.getEllipsisCount(line));
            assertTrue("the time, line " + line, currentTime.getLineRight(line) <= timeView.getWidth());
        }
        assertEquals(timeView.length(), currentTime.getLineEnd(currentTime.getLineCount() - 1));
        Rect visibleTime = new Rect();
        assertTrue(timeView.getLocalVisibleRect(visibleTime));
        assertEquals(new Rect(0, 0, timeView.getWidth(), timeView.getHeight()), visibleTime);
        Rect timeBounds = TestSupport.getBounds(picture, R.id.vb_time_current_time);
        assertFalse(timeBounds + " is over the name", Rect.intersects(timeBounds,
                TestSupport.getBounds(picture, R.id.vb_time_station_caption)));
        assertFalse(timeBounds + " is next to the button", Rect.intersects(timeBounds,
                TestSupport.getBounds(picture, R.id.vb_time_street_view_button)));

        // The whole view is inside the picture and does not go under the button
        Rect visible = new Rect();
        assertTrue(caption.getLocalVisibleRect(visible));
        assertEquals(new Rect(0, 0, caption.getWidth(), caption.getHeight()), visible);
        Rect captionBounds = TestSupport.getBounds(picture, R.id.vb_time_station_caption);
        Rect button = TestSupport.getBounds(picture, R.id.vb_time_street_view_button);
        assertFalse(captionBounds + " is next to " + button, Rect.intersects(captionBounds, button));
    }

    private static Activity open(String name) throws Exception {
        return start(name).get();
    }

    private static String getCaption(Activity activity) {
        return ((TextView) activity.findViewById(R.id.vb_time_station_caption)).getText().toString();
    }

    private static String getTimeLine(Activity activity) {
        return ((TextView) activity.findViewById(R.id.vb_time_current_time)).getText().toString();
    }

    private static ActivityController<VirtualBoardsTime> start(String name) throws Exception {
        return start(createStation(name, 9));
    }

    private static ActivityController<VirtualBoardsTime> start(VirtualBoardsStationEntity station)
            throws Exception {
        Intent intent = new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION, station);
        savedIntent = copy(intent);
        ActivityController<VirtualBoardsTime> controller = Robolectric.buildActivity(VirtualBoardsTime.class,
                intent).setup();

        // The name is shown after the end of the download of the picture
        View bar = controller.get().findViewById(R.id.vb_time_bar);
        for (int i = 0; i < 100 && bar.getVisibility() != View.VISIBLE; i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(View.VISIBLE, bar.getVisibility());
        return controller;
    }

    /**
     * Create a stop with data from 28.12.2026 at the given hour
     */
    private static VirtualBoardsStationEntity createStation(String name, int hour, String... lines) {
        StationEntity station = new StationEntity("2220", "2696", name, "42.6199401895",
                "23.2973613422", VehicleTypeEnum.BTT, "");
        ArrayList<VehicleEntity> vehicles = new ArrayList<>();
        for (String line : lines) {
            VehicleEntity vehicle = new VehicleEntity(line, VehicleTypeEnum.BUS, "");
            vehicle.setArrivalTimes(new ArrayList<>(Collections.singletonList(hour + ":05")));
            vehicles.add(vehicle);
        }

        Date time = new GregorianCalendar(2026, Calendar.DECEMBER, 28, hour, 0).getTime();
        return new VirtualBoardsStationEntity(station, time, time, vehicles);
    }
}
