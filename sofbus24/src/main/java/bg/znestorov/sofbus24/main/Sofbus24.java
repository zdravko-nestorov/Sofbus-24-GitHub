package bg.znestorov.sofbus24.main;

import android.app.ActionBar;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.widget.ListView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.FragmentActivity;

import java.util.ArrayList;

import bg.znestorov.sofbus24.entity.UpdateTypeEnum;
import bg.znestorov.sofbus24.home.screen.Sofbus24Fragment;
import bg.znestorov.sofbus24.navigation.NavDrawerArrayAdapter;
import bg.znestorov.sofbus24.navigation.NavDrawerHelper;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.SkgtCookiesCacheUtils;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

@SuppressWarnings("deprecation")
public class Sofbus24 extends FragmentActivity {

    private static final String TAG_SOFBUS_24_FRAGMENT = "SOFBUS_24_FRAGMENT";

    // The height of the screen in dp for a font of 1.0. Measured with the highest keyboard of Google and a font of 2.0:
    // on 360x640 dp (320, before Android 15 it is 284) the search field of the schedule has no place, on 411x731 dp (365)
    // it has. The limit is so near to 320, because before Android 15 the height is without the bars of the system,
    // so the second phone has only 329 there and has to keep the usual way
    private static final int MIN_HEIGHT_ABOVE_KEYBOARD = 325;

    private FragmentActivity context;
    private DrawerLayout mDrawerLayout;
    private ListView mDrawerList;
    private ActionBarDrawerToggle mDrawerToggle;
    private NavDrawerArrayAdapter mMenuAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        if (HomeScreenSelect.closeHomeScreenOverAnother(this)) {
            return;
        }

        LanguageChange.selectLocale(this);
        makePlaceForKeyboard();
        setContentView(R.layout.activity_sofbus24);

        // Get the application and current context;
        context = Sofbus24.this;
        ActivityUtils.showHomeActivityChangedToast(context,
                getString(R.string.navigation_drawer_home_standard));

        // Create the Sofbus24 fragment (should be created before the NavigationDrawer,
        // so can be used for showing some DialogFragments from the NavigationPanel,
        // which won't be recreated on orientation changes).
        // For example - all backup dialogs, information dialogs and so on
        Sofbus24Fragment sofbus24Fragment = getSofbus24Fragment(savedInstanceState);

        // Initialize the ActionBar and the NavigationDrawer
        initNavigationDrawer(sofbus24Fragment);

        // Start the Sofbus24 fragment
        startSofbus24Fragment(sofbus24Fragment);

        // Check for updates (once for each start of the application)
        if (savedInstanceState == null) {
            Utils.checkForUpdate(context, UpdateTypeEnum.APP);
            Utils.checkForUpdate(context, UpdateTypeEnum.DB);

            // The user will most likely open some arrivals
            SkgtCookiesCacheUtils.prepareCookies();
        }

        // Resolve the issue of the action bar overlapping on Android 16+
        EdgeToEdgeUtils.fixActionBar(context);

        // Note that you shouldn't override the onBackPressed() as that will make the
        // "onBackPressedDispatcher" callback not to fire
        // https://stackoverflow.com/a/72634975/7794942
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // Close only the side menu, if it is open
                if (mDrawerLayout != null && mDrawerLayout.isDrawerVisible(mDrawerList)) {
                    mDrawerLayout.closeDrawer(mDrawerList);
                    return;
                }

                setResult(HomeScreenSelect.RESULT_CODE_ACTIVITY_FINISH, new Intent());
                finish();
            }
        });
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        if (mDrawerLayout != null && mDrawerList != null
                && item.getItemId() != android.R.id.home) {
            mDrawerLayout.closeDrawer(mDrawerList);
        }

        switch (item.getItemId()) {
            case android.R.id.home:
                if (mDrawerLayout.isDrawerOpen(mDrawerList)) {
                    mDrawerLayout.closeDrawer(mDrawerList);
                } else {
                    mDrawerLayout.openDrawer(mDrawerList);
                }

                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);

        // Sync the toggle state after onRestoreInstanceState has occurred.
        mDrawerToggle.syncState();
    }

    @Override
    public void onConfigurationChanged(
            Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Pass any configuration change to the drawer toggles
        mDrawerToggle.onConfigurationChanged(newConfig);
    }

    /**
     * The keyboard makes the screen smaller, so the whole list can be seen above it. On a small phone with a
     * very large font nothing is left for the search field then, so there the keyboard only moves the screen up
     */
    private void makePlaceForKeyboard() {
        Configuration configuration = getResources().getConfiguration();
        if (configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                && configuration.screenHeightDp / configuration.fontScale < MIN_HEIGHT_ABOVE_KEYBOARD) {
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
    }

    /**
     * Get the Sofbus24 fragment (create a new one or get the one from the Bundle)
     *
     * @param savedInstanceState the current state of the activity
     */
    private Sofbus24Fragment getSofbus24Fragment(Bundle savedInstanceState) {
        Sofbus24Fragment sofbus24Fragment;

        if (savedInstanceState == null) {
            sofbus24Fragment = new Sofbus24Fragment();
        } else {
            sofbus24Fragment = (Sofbus24Fragment) getSupportFragmentManager()
                    .findFragmentByTag(TAG_SOFBUS_24_FRAGMENT);

            if (sofbus24Fragment == null) {
                sofbus24Fragment = new Sofbus24Fragment();
            }
        }

        return sofbus24Fragment;
    }

    /**
     * Initialize the navigation drawer
     *
     * @param sofbus24Fragment the fragment that will initialize all screens on the home screen dialog
     */
    private void initNavigationDrawer(Sofbus24Fragment sofbus24Fragment) {

        ActionBar actionBar = getActionBar();
        actionBar.setTitle(getString(R.string.app_sofbus24));

        // Enable ActionBar app icon to behave as action to toggle nav
        // drawerActionBar actionBar = getActionBar();
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setHomeButtonEnabled(true);

        // Generate the titles of each row
        ArrayList<String> navigationItems = Utils.initNavigationDrawerItems(context);

        // Locate the DrawerLayout in the layout
        mDrawerLayout = (DrawerLayout) findViewById(R.id.navigation_drawer_layout);
        mDrawerLayout.setDrawerShadow(R.drawable.ic_drawer_shadow,
                GravityCompat.START);

        // Locate ListView in the layout
        mDrawerList = (ListView) findViewById(R.id.navigation_drawer_listview);
        mMenuAdapter = new NavDrawerArrayAdapter(context, navigationItems);
        mDrawerList.setAdapter(mMenuAdapter);
        mDrawerList.setOnItemClickListener(new NavDrawerHelper(context, sofbus24Fragment,
                mDrawerLayout, mDrawerList, navigationItems)
                .getDrawerItemClickListener());

        mDrawerList.setBackgroundColor(ThemeChange.getColor(context, R.attr.appThemeDrawerBackground));

        // ActionBarDrawerToggle ties together the the proper interactions
        // between the sliding drawer and the action bar app icon
        mDrawerToggle = new ActionBarDrawerToggle(context, mDrawerLayout,
                R.string.app_navigation_drawer_open, R.string.app_navigation_drawer_close) {

            @Override
            public void onDrawerClosed(View view) {
                super.onDrawerClosed(view);

                // Show informational toast for blind people
                Utils.navDrawerBlindToast(context, R.string.app_navigation_drawer_closed);
            }

            @Override
            public void onDrawerOpened(View drawerView) {
                super.onDrawerOpened(drawerView);
                mMenuAdapter.notifyDataSetChanged();

                // Show informational toast for blind people
                Utils.navDrawerBlindToast(context, R.string.app_navigation_drawer_opened);
            }
        };

        mDrawerLayout.setDrawerListener(mDrawerToggle);
    }

    /**
     * Start the Sofbus24 fragment
     *
     * @param sofbus24Fragment the fragment that will initialize all screens on the home screen dialog
     */
    private void startSofbus24Fragment(Sofbus24Fragment sofbus24Fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.sofbus24_fragment, sofbus24Fragment,
                        TAG_SOFBUS_24_FRAGMENT).addToBackStack(null).commit();
    }

}