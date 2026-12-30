package bg.znestorov.sofbus24.main;

import android.annotation.SuppressLint;
import android.app.ActionBar;
import android.app.Activity;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.text.Html;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ListView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GooglePlayServicesUtil;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.GoogleMap.OnInfoWindowClickListener;
import com.google.android.gms.maps.GoogleMap.OnMapClickListener;
import com.google.android.gms.maps.GoogleMap.OnMapLongClickListener;
import com.google.android.gms.maps.GoogleMap.OnMarkerClickListener;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.HtmlRequestCodesEnum;
import bg.znestorov.sofbus24.entity.SortTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.UpdateTypeEnum;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.gcm.GcmUtils;
import bg.znestorov.sofbus24.navigation.NavDrawerArrayAdapter;
import bg.znestorov.sofbus24.navigation.NavDrawerHelper;
import bg.znestorov.sofbus24.permissions.AppPermissions;
import bg.znestorov.sofbus24.permissions.PermissionsUtils;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.HmsUtils;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.MapUtils;
import bg.znestorov.sofbus24.utils.StopName;
import bg.znestorov.sofbus24.utils.StopWindow;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.virtualboards.RetrieveVirtualBoardsApi;

/**
 * Activity visualizing the map with all stations
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressWarnings("deprecation")
public class ClosestStationsMap extends FragmentActivity implements OnMapReadyCallback {

    public static final String BUNDLE_IS_CS_MAP_HOME_SCREEN = "IS CLOSEST STATIONS MAP HOME SCREEN";
    private static final String BUNDLE_IS_UPDATE_CHECKED = "IS UPDATE CHECKED";
    /**
     * The user is still close to a location that is found in this time
     */
    private static final long NEW_LOCATION_NANOS = TimeUnit.MINUTES.toNanos(5);
    /**
     * The first location from the device may be an old one, that is only saved
     */
    private static final long JUST_FOUND_LOCATION_NANOS = TimeUnit.SECONDS.toNanos(30);
    /**
     * The closest stations may be wrong, if the location is less accurate (in meters)
     */
    private static final float GOOD_ACCURACY = 500;
    /**
     * Connect each point over the map with the appropriate station
     */
    private final HashMap<String, StationEntity> markersAndStations = new HashMap<String, StationEntity>();
    private FragmentActivity context;
    private Bundle bundle;
    /**
     * Listener used to check which marker snippet is pressed
     */
    private final OnInfoWindowClickListener onInfoWindowClickListener = new OnInfoWindowClickListener() {
        @Override
        public void onInfoWindowClick(Marker marker) {
            // Get the station associated to this marker
            StationEntity station = markersAndStations.get(marker.getId());
            processWithStationResult(station);
        }
    };
    private GlobalEntity globalContext;
    private boolean isCSMapHomeScreen;
    private StationsDataSource stationsDatasource;
    private VehiclesDataSource vehiclesDatasource;
    private FavouritesDataSource favouritesDatasource;
    private ActionBar actionBar;
    private String markerType;
    private String markerOptions;
    private boolean positionFocus;
    private BigDecimal stationsRadius;
    private SupportMapFragment mapFragment;
    private GoogleMap csMap;
    private FusedLocationProviderClient locationProviderClient;
    private LocationCallback locationCallback;
    private Location previousLocation;
    private DrawerLayout mDrawerLayout;
    private ListView mDrawerList;
    private ActionBarDrawerToggle mDrawerToggle;
    private NavDrawerArrayAdapter mMenuAdapter;
    /**
     * Indicates if my location has been already focused
     */
    private boolean isMyLocationAlreadyFocused = false;
    /**
     * Indicates which marker is selected on the map (in case no selection -
     * null)
     */
    private LatLng selectedMarkerLatLng;
    /**
     * Listener used to check when the map is pressed
     */
    private final OnMapClickListener onMapClickListener = new OnMapClickListener() {
        @Override
        public void onMapClick(LatLng point) {
            onMapTouchEvent(point);
        }
    };
    /**
     * Listener used to check when the map is longed pressed
     */
    private final OnMapLongClickListener onMapLongClickListener = new OnMapLongClickListener() {
        @Override
        public void onMapLongClick(LatLng point) {
            onMapTouchEvent(point);
        }
    };
    /**
     * Listener used to check which marker is clicked
     */
    private final OnMarkerClickListener onMarkerClickListener = new OnMarkerClickListener() {
        @Override
        public boolean onMarkerClick(Marker marker) {

            boolean showSnippetOfInformation = !markerOptions
                    .equals(Constants.PREFERENCE_DEFAULT_VALUE_MARKER_OPTIONS_SCHEDULE_NO_SNIPPET);

            // Check if the snippet of information should be shown
            if (showSnippetOfInformation) {

                if (!marker.isInfoWindowShown()) {
                    StationEntity station = markersAndStations.get(marker
                            .getId());
                    selectedMarkerLatLng = new LatLng(
                            Double.parseDouble(station.getLat()),
                            Double.parseDouble(station.getLon()));
                } else {
                    selectedMarkerLatLng = null;
                }

                // Check if we should open the virtual boards activity directly
                if (markerOptions
                        .equals(Constants.PREFERENCE_DEFAULT_VALUE_MARKER_OPTIONS_SCHEDULE)) {
                    // Get the station associated to this marker
                    StationEntity station = markersAndStations.get(marker
                            .getId());
                    processWithStationResult(station);
                }

                return false;
            } else {
                // Get the station associated to this marker
                StationEntity station = markersAndStations.get(marker.getId());
                processWithStationResult(station);

                return true;
            }
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        LanguageChange.selectLocale(this);
        setContentView(R.layout.activity_closest_stations_map);

        // Get the current activity context and get an instance of the
        // StationsDatasource
        context = ClosestStationsMap.this;
        bundle = savedInstanceState;
        globalContext = ActivityUtils.getGlobalContext(this);
        isCSMapHomeScreen = getIntent().getExtras() != null && getIntent()
                .getExtras().getBoolean(BUNDLE_IS_CS_MAP_HOME_SCREEN, false);
        stationsDatasource = new StationsDataSource(context);
        vehiclesDatasource = new VehiclesDataSource(context);
        favouritesDatasource = new FavouritesDataSource(context);

        ActivityUtils.showHomeActivityChangedToast(context,
                getString(R.string.navigation_drawer_home_map));

        getSharedPreferencesFields();
        initActionBar();

        if (isCSMapHomeScreen) {
            if (savedInstanceState == null) {
                // Check for updates (once for each start of the application). "Clear" opens the map
                // again with the same intent, so the check is marked there
                if (!getIntent().getBooleanExtra(BUNDLE_IS_UPDATE_CHECKED, false)) {
                    getIntent().putExtra(BUNDLE_IS_UPDATE_CHECKED, true);
                    Utils.checkForUpdate(context, UpdateTypeEnum.APP);
                    Utils.checkForUpdate(context, UpdateTypeEnum.DB);
                }
                GcmUtils.processGcmNotification(context,
                        getSupportFragmentManager());
            }

            initNavigationDrawer();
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

        // Create and launch a permission launcher to request permissions
        // N.B. Prevent strange errors where the permissions are not granted on startup
        PermissionsUtils.createAndLaunchPermissionLauncher(this,
                AppPermissions.MAP, this::initializeMap);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mapFragment != null) {
            mapFragment.onStart();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mapFragment != null) {
            mapFragment.onStop();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mapFragment != null) {
            mapFragment.onResume();
        }

        MapUtils.requestLocationUpdates(locationProviderClient, locationCallback);

        if (globalContext.isHasToRestart()) {
            context.setResult(HomeScreenSelect.RESULT_CODE_ACTIVITY_RESTART);
            context.finish();
        }
    }

    @Override
    public void onPause() {
        if (mapFragment != null) {
            mapFragment.onPause();
        }
        super.onPause();

        MapUtils.removeLocationUpdates(locationProviderClient, locationCallback);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mapFragment != null) {
            mapFragment.onDestroy();
        }

        MapUtils.removeLocationUpdates(locationProviderClient, locationCallback);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (mapFragment != null) {
            mapFragment.onLowMemory();
        }
    }

    /**
     * Permission is handled via <code>ActivityResultLauncher</code>.
     */
    @SuppressLint("MissingPermission")
    @Override
    public void onMapReady(GoogleMap map) {
        csMap = map;
        MapUtils.applyTheme(this, csMap);
        StopWindow.setWindow(this, csMap);

        // Enabling MyLocation Layer of the map and the corresponding
        // buttons
        csMap.setMyLocationEnabled(MapUtils.isLocationAllowed(context));
        csMap.getUiSettings().setMyLocationButtonEnabled(true);
        csMap.getUiSettings().setCompassEnabled(true);
        csMap.getUiSettings().setZoomControlsEnabled(true);

        // Enable the map listeners
        csMap.setOnMapClickListener(onMapClickListener);
        csMap.setOnMapLongClickListener(onMapLongClickListener);

        // Register for location updates
        locationProviderClient = MapUtils.getLocationProviderClient(context);
        locationCallback = MapUtils.getLocationCallback((currentLocation) -> {
            // Check if there is any found location and if the
            // distance between it and previous one (if exists)
            // is more than 20 meters
            if (currentLocation != null
                    && (previousLocation == null || previousLocation
                    .distanceTo(currentLocation) > 20f)) {

                // If the distance is more than 50km, mark that my location is not focused yet
                if (previousLocation != null && previousLocation.distanceTo(currentLocation) > 50_000f) {
                    isMyLocationAlreadyFocused = false;
                }

                // Get the current location as previous now
                previousLocation = currentLocation;

                // Proceed with all needed actions when a new
                // location is found
                onLocationChanged(currentLocation);
            } else if (currentLocation != null && isJustFound(currentLocation)) {
                // The map is already over my location
                isMyLocationAlreadyFocused = true;
            }
            return null;
        });

        // The user may be away already. Then the updates are started in "onResume"
        if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            MapUtils.requestLocationUpdates(locationProviderClient, locationCallback);
        }

        // Display the last known location at once, if it is new and accurate.
        // Otherwise - wait 3 sec and display it only if no other location is found
        Handler handler = new Handler();

        try {
            Runnable myRunnable = new Runnable() {
                public void run() {
                    try {
                        if (previousLocation == null && !isFinishing() && !isDestroyed()) {
                            Location location = getLastKnownLocation();

                            // Check if any location is found. If no - just
                            // center the map over the center of Sofia
                            if (location != null) {
                                // Assign a value to the previous location
                                previousLocation = location;

                                // Showing the current location and zoom it
                                // in the map
                                animateMapFocus(location, 16);

                                // Visualize the closest stations to the new
                                // location
                                new LoadStationsFromDb(context,
                                        vehiclesDatasource, location, null)
                                        .execute();
                            } else {
                                // There is already a dialog, if the location is off
                                if (!isCSMapHomeScreen && bundle == null
                                        && MapUtils.isLocationAllowed(context)
                                        && MapUtils.areLocationServicesAvailable(context)
                                        && getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                                    ActivityUtils.showLongToast(context,
                                            getString(R.string.app_location_timeout_map_error));
                                }

                                // Sofia center location
                                Location centerStationLocation = new Location(
                                        "no_location");
                                centerStationLocation
                                        .setLatitude(Constants.GLOBAL_PARAM_SOFIA_CENTER_LATITUDE);
                                centerStationLocation
                                        .setLongitude(Constants.GLOBAL_PARAM_SOFIA_CENTER_LONGITUDE);

                                // Assign a value to the previous location
                                previousLocation = centerStationLocation;

                                // Showing the Sofia center location and
                                // zoom it in the map
                                animateMapFocus(centerStationLocation, 14);

                                // Visualize the closest stations to the
                                // Sofia center location
                                new LoadStationsFromDb(context,
                                        vehiclesDatasource,
                                        centerStationLocation, null)
                                        .execute();
                            }
                        }
                    } catch (Exception e) {
                    }
                }
            };

            handler.postDelayed(myRunnable, isNewAndAccurate(getLastKnownLocation())
                    ? 0 : isCSMapHomeScreen ? 1000 : 3000);
        } catch (Exception e) {
            /*
             * Strange bug from GooglePlayConsole (Last reported: 9 Jan
             * 15:57):
             *
             * java.lang.NullPointerException at
             * bg.znestorov.sofbus24.main.ClosestStationsMap
             * .onOptionsItemSelected(ClosestStationsMap.java:352)
             */
        }

        // Visualize the favorites stations on the map
        new LoadStationsFromDb(context, vehiclesDatasource, null, null)
                .execute();
    }

    /**
     * Get the newest location that is already known to the device
     *
     * @return the last known location or null if there isn't one
     */
    @SuppressLint("MissingPermission")
    private Location getLastKnownLocation() {
        Location lastLocation = null;
        if (MapUtils.isLocationAllowed(context)) {
            LocationManager locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
            for (String provider : locationManager.getProviders(false)) {
                Location location = null;
                try {
                    location = locationManager.getLastKnownLocation(provider);
                } catch (SecurityException e) {
                    // Some devices do not give the approximate location of all providers
                }

                if (location != null && (lastLocation == null
                        || location.getElapsedRealtimeNanos() > lastLocation.getElapsedRealtimeNanos())) {
                    lastLocation = location;
                }
            }
        }

        return lastLocation;
    }

    private static boolean isNewAndAccurate(Location location) {
        return location != null && location.getAccuracy() <= GOOD_ACCURACY
                && getAge(location) < NEW_LOCATION_NANOS;
    }

    private static boolean isJustFound(Location location) {
        return getAge(location) < JUST_FOUND_LOCATION_NANOS;
    }

    private static long getAge(Location location) {
        return SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos();
    }

    /**
     * Get the values from the SharedPreferences file (positionFocus and
     * stationsRadius)
     */
    private void getSharedPreferencesFields() {
        // Get SharedPreferences from option menu
        SharedPreferences sharedPreferences = PreferenceManager
                .getDefaultSharedPreferences(context);

        // Get "markerOptions" value from the SharedPreferences file
        markerType = sharedPreferences.getString(
                Constants.PREFERENCE_KEY_MARKER_TYPE,
                Constants.PREFERENCE_DEFAULT_VALUE_MARKER_TYPE);

        // Get "markerOptions" value from the SharedPreferences file
        markerOptions = sharedPreferences.getString(
                Constants.PREFERENCE_KEY_MARKER_OPTIONS,
                Constants.PREFERENCE_DEFAULT_VALUE_MARKER_OPTIONS);

        // Get "positionFocus" value from the SharedPreferences file
        positionFocus = sharedPreferences.getBoolean(
                Constants.PREFERENCE_KEY_POSITION_FOCUS,
                Constants.PREFERENCE_DEFAULT_VALUE_POSITION_FOCUS);

        // Get "stationsFocus" value from the SharedPreferences file
        stationsRadius = new BigDecimal(sharedPreferences.getString(
                Constants.PREFERENCE_KEY_STATIONS_RADIUS,
                Constants.PREFERENCE_DEFAULT_VALUE_STATIONS_RADIUS));
    }

    /**
     * Set up the action bar
     */
    private void initActionBar() {
        actionBar = getActionBar();
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setTitle(getString(R.string.cs_map_title));
    }

    /**
     * Set the ActionBar subtitle - it depends on the stations nearby
     *
     * @param closestStationsCount the count of the nearby stations
     */
    private void setActionBarSubTitle(int closestStationsCount) {
        actionBar.setSubtitle(getString(R.string.cs_map_subtitle,
                stationsRadius, closestStationsCount + ""));
    }

    /**
     * Initialize the map UI.
     */
    private void initializeMap() {
        mapFragment = MapUtils.initializeMap(this, R.id.closest_stations_map, bundle);
        initClosestStationMap();
    }

    /**
     * Initialize the Map and show the current location to the user
     */
    private void initClosestStationMap() {
        // Check if any of the location services is available
        checkForLocationServicesAvailable();

        // Verify that the Google Play services APK is available and up-to-date
        // on this device
        int status = GooglePlayServicesUtil
                .isGooglePlayServicesAvailable(context);

        // Check if Google Play Services are available or not
        if (status != ConnectionResult.SUCCESS) {
            int requestCode = 10;
            Dialog dialog = GooglePlayServicesUtil.getErrorDialog(status, this,
                    requestCode);
            dialog.show();
        } else {
            getMapAsync();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present
        getMenuInflater().inflate(R.menu.activity_closest_stations_maps_actions, menu);

        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {

        // Hide home screen menu items in case of main screen
        MenuItem favoritesItem = menu.findItem(R.id.action_gm_map_favorites);
        MenuItem droidtransItem = menu.findItem(R.id.action_gm_map_droidtrans);

        if (isCSMapHomeScreen) {
            favoritesItem.setVisible(true);
            droidtransItem.setVisible(true);
        } else {
            favoritesItem.setVisible(false);
            droidtransItem.setVisible(false);
        }

        // Hide the HMS unsupported map modes (satellite and hybrid)
        MapUtils.hideGmsUnsupportedMapTypes(menu, R.id.action_gm_map_mode_satellite,
                R.id.action_gm_map_mode_hybrid);

        // Hide the HMS unsupported GoogleStreetView
        MapUtils.hideGoogleStreetView(menu, R.id.action_gm_map_gsv);

        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        if (mDrawerLayout != null && mDrawerList != null
                && item.getItemId() != android.R.id.home) {
            mDrawerLayout.closeDrawer(mDrawerList);
        }

        switch (item.getItemId()) {
            case android.R.id.home:
                if (isCSMapHomeScreen) {
                    if (mDrawerLayout.isDrawerOpen(mDrawerList)) {
                        mDrawerLayout.closeDrawer(mDrawerList);
                    } else {
                        mDrawerLayout.openDrawer(mDrawerList);
                    }
                } else {
                    finish();
                }

                return true;
            case R.id.action_gm_map_favorites:
                Intent favouritesIntent;
                if (globalContext.isPhoneDevice()) {
                    favouritesIntent = new Intent(context, Favourites.class);
                } else {
                    favouritesIntent = new Intent(context, FavouritesDialog.class);
                }

                startActivity(favouritesIntent);

                return true;
            case R.id.action_gm_map_droidtrans:
                ActivityUtils.startDroidTrans(context, getSupportFragmentManager(),
                        false);

                return true;
            case R.id.action_gm_map_clear:
                ActivityUtils.recreateActivity(context, isCSMapHomeScreen);
                ActivityUtils.showToast(context, getString(R.string.cs_map_clear_info),
                        Toast.LENGTH_SHORT);

                return true;
            case R.id.action_gm_map_route:
                if (previousLocation != null
                        && MapUtils.isNotDefaultMapLocation(previousLocation.getLatitude(), previousLocation.getLongitude())) {
                    if (selectedMarkerLatLng != null) {
                        openDirections();
                    } else {
                        ActivityUtils.showToast(context,
                                getString(R.string.cs_map_route_error),
                                Toast.LENGTH_SHORT);
                    }
                } else {
                    ActivityUtils.showToast(context,
                            getString(R.string.cs_map_location_error),
                            Toast.LENGTH_SHORT);
                }

                return true;
            case R.id.action_gm_map_gsv:
                if (globalContext.isGoogleStreetViewAvailable()) {
                    if (selectedMarkerLatLng != null) {
                        Uri streetViewUri = Uri.parse("google.streetview:cbll="
                                + selectedMarkerLatLng.latitude + ","
                                + selectedMarkerLatLng.longitude);
                        Intent streetViewIntent = new Intent(Intent.ACTION_VIEW,
                                streetViewUri);
                        streetViewIntent.setPackage("com.google.android.apps.maps");
                        try {
                            startActivity(streetViewIntent);
                        } catch (ActivityNotFoundException e) {
                            // The maps application is installed, but it is disabled
                            ActivityUtils
                                    .showGoogleStreetViewErrorDialog(ClosestStationsMap.this);
                        }
                    } else {
                        ActivityUtils.showToast(context,
                                getString(R.string.app_no_station_selected_error),
                                Toast.LENGTH_SHORT);
                    }
                } else {
                    ActivityUtils
                            .showGoogleStreetViewErrorDialog(ClosestStationsMap.this);
                }

                return true;
            case R.id.action_gm_map_traffic:
                if (csMap == null) {
                    ActivityUtils.recreateActivity(context, isCSMapHomeScreen);
                    return true;
                }

                if (csMap.isTrafficEnabled()) {
                    csMap.setTrafficEnabled(false);
                    ActivityUtils.showToast(context,
                            getString(R.string.cs_map_traffic_off_info),
                            Toast.LENGTH_SHORT);
                } else {
                    csMap.setTrafficEnabled(true);
                    ActivityUtils.showToast(context,
                            getString(R.string.cs_map_traffic_on_info),
                            Toast.LENGTH_SHORT);
                }

                return true;

            case R.id.action_gm_map_mode_normal:
                if (csMap == null) {
                    ActivityUtils.recreateActivity(context, isCSMapHomeScreen);
                    return true;
                }

                csMap.setMapType(GoogleMap.MAP_TYPE_NORMAL);
                ActivityUtils.showToast(context,
                        Html.fromHtml(getString(R.string.cs_map_normal)),
                        Toast.LENGTH_SHORT);
                return true;

            case R.id.action_gm_map_mode_terrain:
                if (csMap == null) {
                    ActivityUtils.recreateActivity(context, isCSMapHomeScreen);
                    return true;
                }

                csMap.setMapType(GoogleMap.MAP_TYPE_TERRAIN);
                ActivityUtils.showToast(context,
                        Html.fromHtml(getString(R.string.cs_map_terrain)),
                        Toast.LENGTH_SHORT);
                return true;

            case R.id.action_gm_map_mode_satellite:
                if (csMap == null) {
                    ActivityUtils.recreateActivity(context, isCSMapHomeScreen);
                    return true;
                }

                csMap.setMapType(GoogleMap.MAP_TYPE_SATELLITE);
                ActivityUtils.showToast(context,
                        Html.fromHtml(getString(R.string.cs_map_satellite)),
                        Toast.LENGTH_SHORT);
                return true;

            case R.id.action_gm_map_mode_hybrid:
                if (csMap == null) {
                    ActivityUtils.recreateActivity(context, isCSMapHomeScreen);
                    return true;
                }

                csMap.setMapType(GoogleMap.MAP_TYPE_HYBRID);
                ActivityUtils.showToast(context,
                        Html.fromHtml(getString(R.string.cs_map_hybrid)),
                        Toast.LENGTH_SHORT);
                return true;

            default:
                return super.onOptionsItemSelected(item);
        }
    }

    private void getMapAsync() {
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }

    /**
     * Actions on location changes
     *
     * @param location the new location
     */
    private void onLocationChanged(Location location) {
        // Showing the current location and zoom it in the map
        animateMapFocus(location, false);

        // Visualize the closest stations to the new location
        new LoadStationsFromDb(context, vehiclesDatasource, location, null)
                .execute();
    }

    /**
     * Trigger the events that happens on onMapClick and onMapLongClick
     *
     * @param point the tapped point
     */
    private void onMapTouchEvent(LatLng point) {
        // Indicates that no marker is selected
        selectedMarkerLatLng = null;

        // Create a location object according to the tapped position
        Location tapLocation = new Location("");
        tapLocation.setLatitude(point.latitude);
        tapLocation.setLongitude(point.longitude);

        // Showing the current location and zoom it in the map
        animateMapFocus(tapLocation, true);

        // Visualize the closest station to the new location
        new LoadStationsFromDb(context, vehiclesDatasource, tapLocation,
                getString(R.string.cs_map_closest_stations)).execute();
    }

    /**
     * Construct a CameraPosition focusing on Mountain View and animate the
     * camera to that position
     *
     * @param location  the location of the station over the map (using Location
     *                  object)
     * @param isPressed indicates if the location is retrieved by tap over the map
     */
    private void animateMapFocus(Location location, boolean isPressed) {
        // Check if the map should be focused over the new location
        if (positionFocus || isPressed || !isMyLocationAlreadyFocused) {

            // Check if the current location was already focused and not a map click. After an old
            // location the map still has to move to the real one
            if (!isMyLocationAlreadyFocused && !isPressed && isJustFound(location)) {
                isMyLocationAlreadyFocused = true;
            }

            // Focus the map over the new location
            CameraPosition cameraPosition;

            // If the this action is triggered because of Map click - do not
            // zoom to this location
            if (!isPressed) {
                cameraPosition = new CameraPosition.Builder()
                        .target(new LatLng(location.getLatitude(), location
                                .getLongitude())).zoom(16).build();
            } else {
                cameraPosition = new CameraPosition.Builder()
                        .target(new LatLng(location.getLatitude(), location
                                .getLongitude()))
                        .zoom(csMap.getCameraPosition().zoom).build();
            }

            csMap.animateCamera(CameraUpdateFactory
                    .newCameraPosition(cameraPosition));
        }
    }

    /**
     * Construct a CameraPosition focusing on Mountain View and animate the
     * camera to that position (used when the camera is focused on the
     * LastKnownLocation, because if a new one is found to be focused over it)
     *
     * @param location the location of the station over the map (using Location
     *                 object)
     * @param zoom     the requested zoom of the map
     */
    private void animateMapFocus(Location location, int zoom) {
        CameraPosition cameraPosition = new CameraPosition.Builder()
                .target(new LatLng(location.getLatitude(), location
                        .getLongitude())).zoom(zoom).build();

        csMap.animateCamera(CameraUpdateFactory
                .newCameraPosition(cameraPosition));
    }

    /**
     * Get the closest stations to the location according to the radius from
     * SharedPreferences file
     *
     * @param location the location of the station over the map (using Location
     *                 object)
     * @return an ArrayList containing all stations in the stations radius
     */
    private ArrayList<StationEntity> getClosestStations(Location location) {
        ArrayList<StationEntity> closestStations = new ArrayList<StationEntity>();

        stationsDatasource.open();
        closestStations.addAll(stationsDatasource.getClosestStations(context,
                new LatLng(location.getLatitude(), location.getLongitude()),
                stationsRadius));
        stationsDatasource.close();

        return closestStations;
    }

    /**
     * Get a list with all stations marked as favorites
     *
     * @return an ArrayList containing all favorites stations
     */
    private ArrayList<StationEntity> getFavouritesStations() {
        ArrayList<StationEntity> favouritesStations = new ArrayList<StationEntity>();

        favouritesDatasource.open();
        favouritesStations.addAll(favouritesDatasource
                .getAllStationsSorted(SortTypeEnum.CUSTOM));
        favouritesDatasource.close();

        return favouritesStations;
    }

    /**
     * Visualize the closest station over a map location on the map
     *
     * @param location        the location of the station over the map (using Location
     *                        object)
     * @param closestStations the closest stations to map location
     */
    private void visualizeClosestStations(Location location,
                                          List<StationEntity> closestStations) {

        // Process all stations of the public transport route
        for (int i = 0; i < closestStations.size(); i++) {
            StationEntity station = closestStations.get(i);

            // Create the marker over the map only if the station has
            // coordinates in the database
            if (station != null && station.hasCoordinates()) {
                LatLng stationLocation = new LatLng(Double.parseDouble(station
                        .getLat()), Double.parseDouble(station.getLon()));

                // Create a marker on the station location and set some options
                MarkerOptions stationMarkerOptions = new MarkerOptions()
                        .position(stationLocation)
                        .title(StopName.getName(context, station.getOriginalName(), station.getName()))
                        .snippet(StopName.getMarkerText(context, station, station.getOriginalName(),
                                getStationTypeText(station)));

                // Assign an icon to the marker (according to the user choice)
                if (Constants.PREFERENCE_DEFAULT_VALUE_MARKER_TYPE
                        .equals(markerType)) {
                    stationMarkerOptions = stationMarkerOptions
                            .icon(BitmapDescriptorFactory
                                    .fromResource(getMarkerIcon(station)));
                }

                Marker marker = csMap.addMarker(stationMarkerOptions);

                // Associate the marker and the station
                markersAndStations.put(marker.getId(), station);
            }
        }

        // Set a listeners over the markers
        csMap.setOnMarkerClickListener(onMarkerClickListener);
        csMap.setOnInfoWindowClickListener(onInfoWindowClickListener);

        // Set the ActionBar subtitle with the number of stations nearby
        setActionBarSubTitle(closestStations.size());
    }

    /**
     * Visualize the closest station over a map location on the map
     *
     * @param favouritesStations the favourites stations
     */
    private void visualizeFavouritesStations(
            List<StationEntity> favouritesStations) {
        // Process all stations of the public transport route
        for (int i = 0; i < favouritesStations.size(); i++) {
            StationEntity station = favouritesStations.get(i);

            // Create the marker over the map only if the station has
            // coordinates in the database
            if (station.hasCoordinates()) {
                LatLng stationLocation = new LatLng(Double.parseDouble(station
                        .getLat()), Double.parseDouble(station.getLon()));

                // A favourite can have a name that the user wrote
                String nameOfStop = StopName.getNameOfStop(context, station);

                // Create a marker on the station location and set some options
                MarkerOptions stationMarkerOptions = new MarkerOptions()
                        .position(stationLocation)
                        .title(StopName.getName(context, nameOfStop, station.getName()))
                        .snippet(StopName.getMarkerText(context, station, nameOfStop,
                                getStationTypeText(station)));

                // Assign an icon to the marker (according to the user choice)
                if (!Constants.PREFERENCE_DEFAULT_VALUE_MARKER_TYPE
                        .equals(markerType)) {
                    stationMarkerOptions = stationMarkerOptions
                            .icon(BitmapDescriptorFactory
                                    .fromResource(R.drawable.ic_fav_full));
                } else {
                    stationMarkerOptions = stationMarkerOptions
                            .icon(BitmapDescriptorFactory
                                    .fromResource(R.drawable.ic_favorites_map_marker));
                }

                Marker marker = csMap.addMarker(stationMarkerOptions);

                // Associate the marker and the station
                markersAndStations.put(marker.getId(), station);
            }
        }

        // Set a listeners over the markers
        csMap.setOnMarkerClickListener(onMarkerClickListener);
        csMap.setOnInfoWindowClickListener(onInfoWindowClickListener);
    }

    /**
     * Open the directions to the selected station in GoogleMaps, PetalMaps or a browser. Do not
     * check first if there is such an application, because Android 11+ hides them from this one
     */
    private void openDirections() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(createDirectionsUrl(selectedMarkerLatLng)));
        try {
            startActivity(intent);

            String distance = MapUtils.getMapDistance(context,
                    new LatLng(previousLocation.getLatitude(), previousLocation.getLongitude()),
                    selectedMarkerLatLng);
            ActivityUtils.showToast(context,
                    String.format(getString(R.string.app_distance), distance),
                    Toast.LENGTH_SHORT);
        } catch (ActivityNotFoundException e) {
            ActivityUtils.showToast(context,
                    getString(R.string.cs_map_fetch_route_error),
                    Toast.LENGTH_LONG);
        }
    }

    /**
     * Create the url with the directions to a station (the application that opens it finds the
     * current location by itself)
     *
     * @param latLng the location of the station
     * @return the url with the directions
     */
    private String createDirectionsUrl(LatLng latLng) {
        if (HmsUtils.isGms()) {
            // GoogleMaps Navigation:
            // https://developers.google.com/maps/documentation/urls/get-started#directions-action
            return "https://www.google.com/maps/dir/?api=1" +
                    "&destination=" + // to
                    latLng.latitude +
                    "," +
                    latLng.longitude +
                    "&travelmode=walking";
        } else {
            // MapKit Navigation:
            // https://developer.huawei.com/consumer/en/doc/development/HMSCore-Guides/petal-maps-application-navigation-0000001060038018
            return "mapapp://navigation" +
                    "?daddr=" + // to
                    latLng.latitude +
                    "," +
                    latLng.longitude +
                    "&type=walk";
        }
    }

    /**
     * Get the type of the the station associated with the selected marker
     *
     * @param station the station associated with the selected marker
     * @return the type of the station
     */
    private String getStationTypeText(StationEntity station) {

        String historyType;
        VehicleTypeEnum stationType = vehiclesDatasource
                .getVehicleTypesViaStation(station);

        switch (stationType) {
            case BUS:
                historyType = context.getString(R.string.cs_map_type_bus);
                break;
            case TROLLEY:
                historyType = context.getString(R.string.cs_map_type_trolley);
                break;
            case TRAM:
                historyType = context.getString(R.string.cs_map_type_tram);
                break;
            case BUS_TROLLEY:
                historyType = context.getString(R.string.cs_map_type_bus_trolley);
                break;
            case BUS_TRAM:
                historyType = context.getString(R.string.cs_map_type_bus_tram);
                break;
            case TRAM_TROLLEY:
                historyType = context.getString(R.string.cs_map_type_trolley_tram);
                break;
            case BUS_TRAM_TROLLEY:
                historyType = context
                        .getString(R.string.cs_map_type_bus_trolley_tram);
                break;
            case METRO:
            case METRO1:
            case METRO2:
            case METRO3:
            case METRO4:
                historyType = context.getString(R.string.cs_map_type_metro);
                break;
            default:
                historyType = context.getString(R.string.cs_map_type_btt);
                break;
        }

        return historyType;
    }

    /**
     * Get the appropriate marker icon according to the station type
     *
     * @param station the station under the current marker
     * @return the marker icon from the resources
     */
    private int getMarkerIcon(StationEntity station) {

        int markerIcon;
        VehicleTypeEnum stationType = vehiclesDatasource
                .getVehicleTypesViaStation(station);

        switch (stationType) {
            case BUS:
                markerIcon = R.drawable.ic_bus_map_marker;
                break;
            case TROLLEY:
                markerIcon = R.drawable.ic_trolley_map_marker;
                break;
            case TRAM:
                markerIcon = R.drawable.ic_tram_map_marker;
                break;
            case BUS_TROLLEY:
                markerIcon = R.drawable.ic_bus_trolley_map_marker;
                break;
            case BUS_TRAM:
                markerIcon = R.drawable.ic_bus_tram_map_marker;
                break;
            case TRAM_TROLLEY:
                markerIcon = R.drawable.ic_trolley_tram_map_marker;
                break;
            case METRO:
            case METRO1:
            case METRO2:
            case METRO3:
            case METRO4:
                markerIcon = R.drawable.ic_metro_map_marker;
                break;
            default:
                markerIcon = R.drawable.ic_bus_map_marker;
                break;
        }

        return markerIcon;
    }

    /**
     * Get the schedule for the station associated with the selected marker
     *
     * @param station the station associated with the selected marker
     */
    private void processWithStationResult(StationEntity station) {
        // Getting the time of arrival of the vehicles
        String stationCustomField = station.getCustomField();
        String metroCustomField = String.format(Constants.METRO_STATION_URL,
                station.getNumber());

        // Check if the type of the station - BTT or METRO
        if (!stationCustomField.equals(metroCustomField)) {
            RetrieveVirtualBoardsApi retrieveVirtualBoards = new RetrieveVirtualBoardsApi(
                    context, null, station, null, HtmlRequestCodesEnum.SINGLE_RESULT);
            retrieveVirtualBoards.getSumcInformation();
        } else {
            ProgressDialog progressDialog = new ProgressDialog(context);
            progressDialog.setMessage(Html.fromHtml(String.format(
                    context.getString(R.string.metro_loading_schedule),
                    station.getName(), station.getNumber())));

            RetrieveVirtualBoardsApi retrieveVirtualBoards = new RetrieveVirtualBoardsApi(
                    context, null, station, null, HtmlRequestCodesEnum.SINGLE_RESULT);
            retrieveVirtualBoards.getSumcInformation();
        }
    }

    /**
     * Initialize the navigation drawer
     */
    private void initNavigationDrawer() {

        actionBar = getActionBar();
        actionBar.setTitle(getString(R.string.app_sofbus24));
        actionBar.setSubtitle(getString(R.string.cs_map_title));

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
        mDrawerList.setOnItemClickListener(new NavDrawerHelper(context, null,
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
     * Check if the location is allowed and if any of the location services is available. The map
     * works also without them, so if it is not the home screen, the user is informed only once.
     */
    private void checkForLocationServicesAvailable() {
        if (!isCSMapHomeScreen && bundle != null) {
            return;
        }

        if (!isCSMapHomeScreen && !MapUtils.isLocationAllowed(context)) {
            ActivityUtils.showLongToast(context, getString(R.string.app_location_permission_error));
        } else if (HmsUtils.isGms() && !MapUtils.areLocationServicesAvailable(context)) {
            MapUtils.showLocationSourceDialog(context.getSupportFragmentManager());
        }
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);

        // Sync the toggle state after onRestoreInstanceState has occurred.
        if (mDrawerToggle != null) {
            mDrawerToggle.syncState();
        }
    }

    @Override
    public void onConfigurationChanged(
            android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Pass any configuration change to the drawer toggles
        if (mDrawerToggle != null) {
            mDrawerToggle.onConfigurationChanged(newConfig);
        }
    }

    /**
     * Class responsible for asynchronous load of the stations from the database
     *
     * @author Zdravko Nestorov
     * @version 1.0
     */
    @SuppressLint("StaticFieldLeak")
    public class LoadStationsFromDb extends
            AsyncTask<Void, Void, List<StationEntity>> {

        private final Activity context;
        private final VehiclesDataSource vehiclesDatasource;

        private final Location location;
        private final String progressDialogMsg;

        private ProgressDialog progressDialog;

        public LoadStationsFromDb(Activity context,
                                  VehiclesDataSource vehiclesDatasource, Location location,
                                  String progressDialogMsg) {

            this.context = context;
            this.vehiclesDatasource = vehiclesDatasource;

            this.location = location;
            this.progressDialogMsg = progressDialogMsg;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            createLoadingView();
        }

        @Override
        protected List<StationEntity> doInBackground(Void... params) {
            if (location != null) {
                return getClosestStations(location);
            } else {
                return getFavouritesStations();
            }
        }

        @Override
        protected void onPostExecute(List<StationEntity> stationsList) {
            super.onPostExecute(stationsList);

            vehiclesDatasource.open();

            if (location != null) {
                visualizeClosestStations(location, stationsList);
            } else {
                visualizeFavouritesStations(stationsList);
            }

            vehiclesDatasource.close();

            dismissLoadingView();
        }

        @Override
        protected void onCancelled() {
            super.onCancelled();
            dismissLoadingView();
        }

        /**
         * Create the loading view and lock the screen
         */
        private void createLoadingView() {
            ActivityUtils.lockScreenOrientation(context);

            if (progressDialogMsg != null && !"".equals(progressDialogMsg)) {
                progressDialog = new ProgressDialog(context);
                progressDialog.setMessage(progressDialogMsg);
                progressDialog.setIndeterminate(true);
                progressDialog.setCancelable(true);
                progressDialog
                        .setOnCancelListener(new DialogInterface.OnCancelListener() {
                            public void onCancel(DialogInterface dialog) {
                                cancel(true);
                            }
                        });
                progressDialog.show();
            }
        }

        /**
         * Dismiss the loading view and unlock the screen
         */
        private void dismissLoadingView() {
            try {
                if (progressDialog != null) {
                    progressDialog.dismiss();
                }
            } catch (Exception e) {
                /**
                 * Fixing a strange error that is happening sometimes when the
                 * dialog is dismissed. I guess sometimes activity gets finished
                 * before the dialog successfully dismisses.
                 *
                 * java.lang.IllegalArgumentException: View not attached to
                 * window manager
                 */
            }

            ActivityUtils.unlockScreenOrientation(context);
        }
    }

}