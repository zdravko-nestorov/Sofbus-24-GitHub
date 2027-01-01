package bg.znestorov.sofbus24.utils;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Menu;
import android.view.View;
import android.widget.ImageButton;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MapColorScheme;
import com.google.android.gms.maps.model.MapStyleOptions;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import bg.znestorov.sofbus24.closest.stations.map.LocationSourceDialog;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.main.R;

/**
 * Utils method containing functions concerning GoogleMaps stuff
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressWarnings("ConstantConditions")
public class MapUtils {

    /**
     * The first location from the device may be an old one, that is only saved
     */
    private static final long JUST_FOUND_LOCATION_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long OLD_LOCATION_NANOS = TimeUnit.MINUTES.toNanos(10);
    /**
     * The closest stations may be wrong, if the location is less accurate (in meters)
     */
    private static final float GOOD_ACCURACY = 500;

    /**
     * Check if any of the location services is available.
     *
     * @param context the current activity context
     * @return if any of the location services is available
     */
    public static boolean areLocationServicesAvailable(Context context) {
        LocationManager locationManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        return locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                || locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
    }

    /**
     * Show a location source error dialog
     */
    public static void showLocationSourceDialog(FragmentManager fragmentManager) {
        try {
            DialogFragment dialogFragment = new LocationSourceDialog();
            dialogFragment.show(fragmentManager, "dialogFragment");
        } catch (Exception e) {
            /**
             * Fixing a strange error that is happening sometimes when the
             * dialog is created. I guess sometimes the activity gets destroyed
             * before the dialog successfully be shown.
             *
             * java.lang.IllegalStateException: Activity has been destroyed
             */
        }
    }

    /**
     * Check if the location is allowed (the approximate one is enough).
     *
     * @param context the current activity context
     * @return if the location is allowed
     */
    public static boolean isLocationAllowed(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Check if the accurate location is allowed, and not only the approximate one
     *
     * @param context the current activity context
     * @return if the accurate location is allowed
     */
    public static boolean isAccurateLocationAllowed(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Get the newest location that is already known to the device
     *
     * @param context the current activity context
     * @return the last known location or null if there isn't one
     */
    @SuppressLint("MissingPermission")
    public static Location getLastKnownLocation(Context context) {
        Location lastLocation = null;
        if (isLocationAllowed(context)) {
            LocationManager locationManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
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

    /**
     * Check if the device has found the location now. It may also give an old one, that is only saved
     *
     * @param location the location
     * @return if the location is found now
     */
    public static boolean isJustFound(Location location) {
        return getAge(location) < JUST_FOUND_LOCATION_NANOS;
    }

    /**
     * Check if the user can be far away from a location already
     *
     * @param location the location
     * @return if the location is found more than 10 minutes ago
     */
    public static boolean isOld(Location location) {
        return getAge(location) > OLD_LOCATION_NANOS;
    }

    /**
     * Get the time when a location was found. It is counted from the age of the location, because the clock of
     * the GPS can differ from the clock of the phone
     *
     * @param location the location
     * @param now      the time now in milliseconds
     * @return the hour, and the day before it, if it is not today
     */
    public static String getTimeOfLocation(Location location, long now) {
        Date time = new Date(now - TimeUnit.NANOSECONDS.toMillis(getAge(location)));
        SimpleDateFormat day = new SimpleDateFormat("dd.MM.yyyy", Locale.ENGLISH);
        boolean isToday = day.format(time).equals(day.format(new Date(now)));
        return new SimpleDateFormat(isToday ? "HH:mm" : "dd.MM., HH:mm", Locale.ENGLISH).format(time);
    }

    public static boolean isAccurate(Location location) {
        return location.getAccuracy() <= GOOD_ACCURACY;
    }

    /**
     * Get the age of a location
     *
     * @param location the location
     * @return the age in nanoseconds
     */
    public static long getAge(Location location) {
        return SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos();
    }

    /**
     * Create a current location provider client.
     *
     * @param context the current activity context
     * @return current location provider client or null (if the location is not allowed)
     */
    public static FusedLocationProviderClient getLocationProviderClient(Context context) {
        return isLocationAllowed(context) ? LocationServices.getFusedLocationProviderClient(context) : null;
    }

    /**
     * Create a location request for the updates.
     *
     * @return location request
     */
    public static LocationRequest getLocationRequest() {
        return LocationRequest.create()
                .setInterval(10_000)
                .setFastestInterval(5_000)
                .setPriority(LocationRequest.PRIORITY_BALANCED_POWER_ACCURACY);
    }

    /**
     * Create a callback for the location updates.
     *
     * @param action action to execute after the location is changed
     * @return a callback for the location updates
     */
    public static LocationCallback getLocationCallback(Function<Location, Void> action) {
        return new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult locationResult) {
                // Check if any location result is present
                if (locationResult == null) {
                    return;
                }

                // Execute the action after a new location is found
                action.apply(locationResult.getLastLocation());
            }
        };
    }

    /**
     * Requests location updates with a callback on the specified Looper thread.
     *
     * @param providerClient   current location provider client
     * @param locationCallback callback for the location updates
     */
    @SuppressLint("MissingPermission")
    public static void requestLocationUpdates(FusedLocationProviderClient providerClient,
                                              LocationCallback locationCallback) {
        if (providerClient == null || locationCallback == null) {
            return;
        }
        providerClient.requestLocationUpdates(
                getLocationRequest(), locationCallback, Looper.myLooper());
    }

    /**
     * Removes all location updates for the given location result listener.
     *
     * @param locationProviderClient current location provider client
     * @param locationCallback       callback for the location updates
     */
    public static void removeLocationUpdates(FusedLocationProviderClient locationProviderClient,
                                             LocationCallback locationCallback) {
        if (locationProviderClient == null || locationCallback == null) {
            return;
        }
        locationProviderClient.removeLocationUpdates(locationCallback);
    }

    /**
     * Get the distance between Location and Station object
     *
     * @param location1 Location object
     * @param station   Station object
     * @return distance between the input objects (in case of an error - return
     * empty string)
     */
    public static String getMapDistance(Location location1,
                                        StationEntity station) {
        try {
            return getDistance(location1, getLocation(station)).toString();
        } catch (Exception e) {
            return "∞";
        }
    }

    /**
     * Get the distance between Location and Station object
     *
     * @param context   the current activity context
     * @param location1 Location object
     * @param station   Station object
     * @return distance between the input objects (in case of an error - return
     * empty string)
     */
    public static String getMapDistance(Activity context, Location location1,
                                        StationEntity station) {
        try {
            return formatDistance(context,
                    getDistance(location1, getLocation(station)));
        } catch (Exception e) {
            return "∞";
        }
    }

    /**
     * Get the distance between LatLng and Station object
     *
     * @param context the current activity context
     * @param latLng1 LatLng object
     * @param station Station object
     * @return distance between the input objects (in case of an error - return
     * empty string)
     */
    public static String getMapDistance(Activity context, LatLng latLng1,
                                        StationEntity station) {
        try {
            return formatDistance(context,
                    getDistance(getLocation(latLng1), getLocation(station)));
        } catch (Exception e) {
            return "∞";
        }
    }

    /**
     * Get the distance between LatLng and Station object
     *
     * @param latLng1 LatLng object
     * @param station Station object
     * @return distance between the input objects (in case of an error - return
     * empty string)
     */
    public static String getMapDistance(LatLng latLng1, StationEntity station) {
        try {
            return getDistance(getLocation(latLng1), getLocation(station))
                    .toString();
        } catch (Exception e) {
            return "∞";
        }
    }

    /**
     * Get the distance between two LatLng objects
     *
     * @param latLng1 LatLng object
     * @param latLng2 LatLng object
     * @return distance between the input objects (in case of an error - return
     * empty string)
     */
    public static String getMapDistance(LatLng latLng1, LatLng latLng2) {
        try {
            return getDistance(getLocation(latLng1), getLocation(latLng2))
                    .toString();
        } catch (Exception e) {
            return "∞";
        }
    }

    /**
     * Get the distance between two LatLng objects
     *
     * @param context the current activity context
     * @param latLng1 LatLng object
     * @param latLng2 LatLng object
     * @return distance between the input objects (in case of an error - return
     * empty string)
     */
    public static String getMapDistance(Activity context, LatLng latLng1,
                                        LatLng latLng2) {
        try {
            return formatDistance(context,
                    getDistance(getLocation(latLng1), getLocation(latLng2)));
        } catch (Exception e) {
            return "∞";
        }
    }

    /**
     * Check if the provided {@code lat} and {@code lon} are NOT the default Map location
     * (no location is currently found).
     *
     * @param lat current latitude
     * @param lon current longitude
     * @return if the provided coordinates are NOT the default Map location.
     */
    public static boolean isNotDefaultMapLocation(double lat, double lon) {
        return lat != 0.0 && lat != Constants.GLOBAL_PARAM_SOFIA_CENTER_LATITUDE
                && lon != 0.0 && lon != Constants.GLOBAL_PARAM_SOFIA_CENTER_LONGITUDE;
    }

    /**
     * Create Location object via LatLng one
     *
     * @param latLng the input LatLng object
     * @return a location object base on the input LatLng one
     */
    private static Location getLocation(LatLng latLng) {
        Location location = new Location("");
        location.setLatitude(latLng.latitude);
        location.setLongitude(latLng.longitude);

        return location;
    }

    /**
     * Create Location object via Station one
     *
     * @param station the input Station object
     * @return a location object base on the input Station one
     */
    private static Location getLocation(StationEntity station) {
        Location location = new Location("");
        location.setLatitude(Double.parseDouble(station.getLat()));
        location.setLongitude(Double.parseDouble(station.getLon()));

        return location;
    }

    /**
     * Get the distance between two locations and convert it to long with two
     * decimal digits
     *
     * @param location1 first location
     * @param location2 second location
     * @return the distance between the locations
     */
    private static Float getDistance(Location location1, Location location2) {
        float distanceTo = location1.distanceTo(location2);
        BigDecimal bd = new BigDecimal(distanceTo);
        BigDecimal rounded = bd.setScale(2, BigDecimal.ROUND_HALF_UP);
        distanceTo = rounded.floatValue();

        return distanceTo;
    }

    /**
     * Format the distance in kilometers and meters
     *
     * @param context the current activity context
     * @param meters  the distance in meters
     * @return the formatted distance
     */
    private static String formatDistance(Activity context, Float meters) {
        long km = (long) (meters / 1000);
        long m = (long) (meters - km * 1000);

        String distanceTo;
        if (km > 0) {
            distanceTo = km
                    + context.getString(R.string.app_distance_kilometers) + m
                    + context.getString(R.string.app_distance_meters);
        } else {
            distanceTo = m + context.getString(R.string.app_distance_meters);
        }

        return distanceTo;
    }

    /**
     * Initial map setup.
     *
     * @param context the current activity context
     * @param bundle  activity saved instance state
     * @return the {@link SupportMapFragment} associated with the current activity
     */
    public static SupportMapFragment initializeMap(FragmentActivity context, int mapId, Bundle bundle) {
        SupportMapFragment mapFragment = (SupportMapFragment) context.getSupportFragmentManager().findFragmentById(mapId);

        // Retrieve the saved instance state
        Bundle mapFragmentBundle = null;
        if (bundle != null) {
            mapFragmentBundle = bundle.getBundle(Constants.BUNDLE_MAP_FRAGMENT);
        }

        // Set the map API key
        mapFragment.onCreate(mapFragmentBundle);

        return mapFragment;
    }

    /**
     * Hide the HMS unsupported map modes (satellite and hybrid).
     *
     * @param menu        the options menu as last shown
     * @param menuItemIds menu item identifiers
     */
    public static void hideGmsUnsupportedMapTypes(Menu menu, Integer... menuItemIds) {
        if (HmsUtils.isGms() || menu == null || Utils.isEmpty(menuItemIds)) {
            return;
        }

        // Get the menu item with a particular identifier and hide it
        for (Integer menuItemId : menuItemIds) {
            menu.findItem(menuItemId).setVisible(false);
        }
    }

    /**
     * Show the dark map of Google in the dark theme and a black one in the AMOLED theme (the satellite
     * images are not affected). The style of the black map works only on the normal map.
     *
     * @param context the current activity context
     * @param map     the map to style
     */
    public static void applyTheme(Activity context, GoogleMap map) {
        if (!ThemeChange.isLightTheme(context)) {
            map.setMapColorScheme(MapColorScheme.DARK);
        }
        if (ThemeChange.isAmoledTheme(context)) {
            map.setMapStyle(MapStyleOptions.loadRawResourceStyle(context, R.raw.map_black));
        }
    }

    /**
     * Hide the HMS unsupported GoogleStreetView.
     *
     * @param menu        the options menu as last shown
     * @param menuItemIds menu item identifiers
     */
    public static void hideGoogleStreetView(Menu menu, Integer... menuItemIds) {
        if (HmsUtils.isGms() || menu == null || Utils.isEmpty(menuItemIds)) {
            return;
        }

        // Get the menu item with a particular identifier and hide it
        for (Integer menuItemId : menuItemIds) {
            menu.findItem(menuItemId).setVisible(false);
        }
    }

    /**
     * Hide the HMS unsupported GoogleStreetView.
     *
     * @param streetViewButton GoogleStreetView button
     */
    public static void hideGoogleStreetView(ImageButton streetViewButton) {
        if (HmsUtils.isGms() || streetViewButton == null) {
            return;
        }

        // Hide the GoogleStreetView button
        streetViewButton.setVisibility(View.INVISIBLE);
    }
}
