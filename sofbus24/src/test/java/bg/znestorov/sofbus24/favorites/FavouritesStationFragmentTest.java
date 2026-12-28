package bg.znestorov.sofbus24.favorites;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;

import com.nostra13.universalimageloader.core.ImageLoader;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.Favourites;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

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

    /**
     * Save one favourite and open the list
     */
    private Favourites open(String name) {
        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        favourites.deleteAllStations();
        assertNotNull(favourites.createStation(createStation(NUMBER, name)));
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

    /**
     * Choose a row from the menu of the favourite
     */
    private static void clickMenu(Favourites screen, int menuId) {
        FavouritesStationAdapter adapter = getAdapter(screen);
        ReflectionHelpers.callInstanceMethod(adapter, "menuItemClicks", ClassParameter.from(int.class, menuId),
                ClassParameter.from(StationEntity.class, adapter.getItem(0)));
        shadowOf(Looper.getMainLooper()).idle();
    }
}
