package bg.znestorov.sofbus24.favorites;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.nostra13.universalimageloader.core.ImageLoader;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Date;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.HtmlRequestCodesEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.Favourites;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.virtualboards.RetrieveVirtualBoardsApi;

/**
 * Tests with the list of the favourites
 */
@RunWith(RobolectricTestRunner.class)
public class FavouritesStationFragmentTest {

    private static final String NUMBER = "1287";
    private static final String NAME = "Вкъщи <до парка>";
    private static final String DATE = "10.05.2026, 10:00";

    private Activity activity;
    private GlobalEntity application;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setPhoneDevice(true);
        application.setServicesAvailable(true);
        application.setGoogleStreetViewAvailable(true);

        // Do not download the pictures and the arrivals
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
    }

    @Test
    public void streetView_noApplicationForIt() {
        Favourites screen = open(NAME);

        shadowOf(application).checkActivities(true);
        clickMenu(screen, R.id.menu_favourites_google_street_view);

        assertNull(shadowOf((Activity) screen).getNextStartedActivity());
        assertNotNull(screen.getSupportFragmentManager().findFragmentByTag("GoogleStreetViewErrorDialog"));
    }

    @Test
    public void tagInTheName_isShownInTheList() {
        assertEquals(NAME, getShownName(open(NAME)));
    }

    /**
     * The first versions of the application saved the names with such codes
     */
    @Test
    public void oldNameWithACode_isShownAsBefore() {
        assertEquals("У-ще \"Васил Левски\"", getShownName(open("У-ще &quot;Васил Левски&quot;")));
    }

    @Test
    public void tagInTheName_isShownInTheRenameWindow() {
        AlertDialog window = openRenameWindow(open(NAME));

        assertEquals("Променете името на спирка " + NAME + " (1287) на:", shadowOf(window).getMessage().toString());
        assertEquals(NAME, getInput(window).getText().toString());
    }

    @Test
    public void tagInTheName_isShownInTheRenameToast() {
        AlertDialog window = openRenameWindow(open(NAME));
        getInput(window).setText("Работа <до парка>");
        window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals("Спирката " + NAME + " (1287) беше преименувана на Работа <до парка> (1287).",
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void tagInTheName_isShownInTheRemoveWindowAndToast() {
        clickMenu(open(NAME), R.id.menu_favourites_remove);
        AlertDialog window = (AlertDialog) ShadowDialog.getLatestDialog();
        String message = shadowOf(window).getMessage().toString();
        assertTrue(message, message.contains("спирка " + NAME + " (1287) от"));

        window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Спирката " + NAME + " (1287) беше успешно премахната от Любими.",
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void tagInTheName_isShownInTheToastsOfTheOtherScreens() {
        FavouritesDataSource favourites = new FavouritesDataSource(activity);

        ActivityUtils.addToFavourites(activity, favourites, createStation(NUMBER, NAME));
        assertEquals("Спирката " + NAME + " (1287) беше успешно добавена в Любими.",
                ShadowToast.getTextOfLatestToast());

        ActivityUtils.removeFromFavourites(activity, favourites, createStation(NUMBER, NAME));
        assertEquals("Спирката " + NAME + " (1287) беше успешно премахната от Любими.",
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void tagInTheName_isShownWhileTheArrivalsAreLoading() {
        new RetrieveVirtualBoardsApi(activity, null, createStation(NUMBER, NAME), null,
                HtmlRequestCodesEnum.FAVOURITES).getSumcInformation();

        String message = shadowOf((ProgressDialog) ShadowDialog.getLatestDialog()).getMessage().toString();
        assertTrue(message, message.contains(NAME + " (1287)"));
    }

    @Test
    public void tagInTheName_isShownAboveTheArrivals() {
        Intent intent = new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION,
                new VirtualBoardsStationEntity(createStation("9999", NAME), new Date(0), new Date(0),
                        new ArrayList<>()));
        Activity screen = Robolectric.buildActivity(VirtualBoardsTime.class, intent).setup().get();

        assertEquals(NAME + " (9999)",
                ((TextView) screen.findViewById(R.id.vb_time_station_caption)).getText().toString());
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void rename_theWholeLongNameIsVisible() {
        EditText input = getInput(openRenameWindow(open("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ")));
        input.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));

        assertEquals(2, input.getLineCount());
        assertTrue(input.getMeasuredHeight() >= input.getLayout().getHeight());

        // The button of the keyboard is for the end of the text, not for a new line
        assertEquals(0, input.getInputType() & InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    }

    @Test
    public void rename_emptyNameIsNotAccepted() {
        for (String emptyName : new String[]{"", "   "}) {
            AlertDialog window = openRenameWindow(open("Работа"));
            EditText input = getInput(window);
            input.setText(emptyName);

            assertFalse(window.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled());
            input.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            shadowOf(Looper.getMainLooper()).idle();

            assertTrue(window.isShowing());
            assertEquals("Работа", getSavedName());
        }
    }

    @Test
    public void rename_theSpacesAroundTheNameAreNotSaved() {
        AlertDialog window = openRenameWindow(open("Работа"));
        getInput(window).setText("  Вкъщи  ");
        window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Вкъщи", getSavedName());

        window = openRenameWindow(open("Работа"));
        getInput(window).setText("  Вкъщи  ");
        getInput(window).dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Вкъщи", getSavedName());
    }

    /**
     * The old versions accepted a name with spaces only, so the user has to be able to change it
     */
    @Test
    public void rename_ofAFavouriteWithAnEmptyName() {
        AlertDialog window = openRenameWindow(open("   "));
        Button okButton = window.getButton(DialogInterface.BUTTON_POSITIVE);
        assertFalse(okButton.isEnabled());

        getInput(window).setText("ПЛ. ОРЛОВ МОСТ");
        assertTrue(okButton.isEnabled());
        okButton.performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals("ПЛ. ОРЛОВ МОСТ", getSavedName());
    }

    @Test
    public void englishApplication_theNameInTheDatabaseIsNotConverted() {
        Favourites screen = open("При Кръстьо");
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        screen.finish();

        // OK without a change
        screen = Robolectric.buildActivity(Favourites.class).setup().get();
        assertEquals("Pri Krystjo", getShownName(screen));
        AlertDialog window = openRenameWindow(screen);
        assertEquals("Pri Krystjo", getInput(window).getText().toString());
        window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("При Кръстьо", readNameFromTheDatabase());

        // A new name
        window = openRenameWindow(screen);
        getInput(window).setText("My job");
        window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("My job", readNameFromTheDatabase());
        assertEquals("My job", getShownName(Robolectric.buildActivity(Favourites.class).setup().get()));
    }

    /**
     * The list shows the name without the ending, the window has the whole saved name
     */
    @Test
    public void onRequestStop_theRenameWindowKeepsTheSavedName() {
        String name = "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ";
        for (String[] texts : new String[][]{
                {"bg", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР", name},
                {"en", "RAZKLONA ZA DRAGALEVSKI MANASTIR", "RAZKLONA ZA DRAGALEVSKI MANASTIR - PO ZHELANIE"}}) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, texts[0]).commit();
            Favourites screen = open("2696", name);
            assertEquals(texts[1], getShownName(screen));

            AlertDialog window = openRenameWindow(screen);
            assertEquals(texts[2], getInput(window).getText().toString());
            window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();

            assertEquals(name, readNameFromTheDatabase("2696"));
            assertEquals(texts[1], getShownName(screen));
            screen.finish();
        }
    }

    @Test
    public void remove_theStationsDatabaseIsClosed() {
        Favourites screen = open(NAME);
        int openCount = ReflectionHelpers.getStaticField(Sofbus24DatabaseUtils.class, "dbCounter");

        clickMenu(screen, R.id.menu_favourites_remove);
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(0, getAdapter(screen).getCount());
        assertEquals(openCount, (int) ReflectionHelpers.getStaticField(Sofbus24DatabaseUtils.class, "dbCounter"));
    }

    @Test
    public void tap_loadsTheArrivalsAtOnce() {
        getRow(open(NAME)).findViewById(R.id.favourites_item_bar).performClick();

        assertTrue(ShadowDialog.getLatestDialog() instanceof ProgressDialog);
    }

    @Test
    public void expandedFavourites_havePictures() {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putBoolean(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED, true).commit();

        assertEquals(View.VISIBLE, getRow(open(NAME)).findViewById(R.id.favourites_item_bg_image).getVisibility());
    }

    /**
     * Each tap on the button does the opposite of what is on the screen, also when the favourite is open
     * from the start
     */
    @Test
    public void expandButton_opensAndClosesTheFavourite() {
        for (boolean isOpen : new boolean[]{false, true}) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putBoolean(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED, isOpen).commit();
            View row = getRow(open(NAME));
            View picture = row.findViewById(R.id.favourites_item_bg_image);

            assertEquals(isOpen ? View.VISIBLE : View.GONE, picture.getVisibility());
            row.findViewById(R.id.favourites_item_expand).performClick();
            assertEquals(isOpen ? View.GONE : View.VISIBLE, picture.getVisibility());
            row.findViewById(R.id.favourites_item_expand).performClick();
            assertEquals(isOpen ? View.VISIBLE : View.GONE, picture.getVisibility());
        }
    }

    @Test
    public void expandedFavourites_haveNoPicturesInBlindView() {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putBoolean(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED, true)
                .putBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW, true).commit();
        View row = getRow(open(NAME));

        assertEquals(View.GONE, row.findViewById(R.id.favourites_item_bg_image).getVisibility());
        assertEquals(View.GONE, row.findViewById(R.id.favourites_item_progress_bar).getVisibility());
        assertEquals(View.GONE, row.findViewById(R.id.favourites_item_expand).getVisibility());
        assertEquals(NAME, ((TextView) row.findViewById(R.id.favourites_item_station_name)).getText().toString());
    }

    /**
     * Save one favourite and open the list
     */
    private Favourites open(String name) {
        return open(NUMBER, name);
    }

    private Favourites open(String number, String name) {
        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        favourites.deleteAllStations();
        assertNotNull(favourites.createStation(createStation(number, name)));
        favourites.close();

        Favourites screen = Robolectric.buildActivity(Favourites.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        return screen;
    }

    private static StationEntity createStation(String number, String name) {
        StationEntity station = new StationEntity("1", number, name, "42.7", "23.3", VehicleTypeEnum.BTT, "");
        station.setDateAdded(DATE);
        station.setDateLastAccess(DATE);
        return station;
    }

    private static FavouritesStationAdapter getAdapter(Favourites screen) {
        FavouritesStationFragment fragment = (FavouritesStationFragment) screen.getSupportFragmentManager()
                .findFragmentByTag("FAVOURITES_FRAGMENT");
        return (FavouritesStationAdapter) fragment.getListAdapter();
    }

    private static View getRow(Favourites screen) {
        return getAdapter(screen).getView(0, null, null);
    }

    private static String getShownName(Favourites screen) {
        return ((TextView) getRow(screen).findViewById(R.id.favourites_item_station_name)).getText().toString();
    }

    /**
     * Choose a row from the menu of the favourite
     */
    private static void clickMenu(Favourites screen, int menuId) {
        FavouritesStationAdapter adapter = getAdapter(screen);
        ReflectionHelpers.callInstanceMethod(adapter, "menuItemClicks", ClassParameter.from(int.class, menuId),
                ClassParameter.from(StationEntity.class, adapter.getItem(0)));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static AlertDialog openRenameWindow(Favourites screen) {
        clickMenu(screen, R.id.menu_favourites_rename);
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    private static EditText getInput(AlertDialog window) {
        return (EditText) shadowOf(window).getView();
    }

    private String readNameFromTheDatabase() {
        return readNameFromTheDatabase(NUMBER);
    }

    private String readNameFromTheDatabase(String number) {
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(
                activity.getDatabasePath("favourites.db").getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = database.rawQuery("SELECT name FROM favourites WHERE id = " + number, null)) {
            assertTrue(cursor.moveToFirst());
            return cursor.getString(0);
        }
    }

    private String getSavedName() {
        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        String name = favourites.getStation(NUMBER).getName();
        favourites.close();
        return name;
    }
}
