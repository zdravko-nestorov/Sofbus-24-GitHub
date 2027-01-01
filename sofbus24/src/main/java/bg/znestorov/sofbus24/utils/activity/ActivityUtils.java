package bg.znestorov.sofbus24.utils.activity;

import static bg.znestorov.sofbus24.utils.ImageContent.IMAGE_CONTENT_DESCRIPTION;
import static bg.znestorov.sofbus24.utils.ImageContent.IMAGE_SRC;

import android.annotation.SuppressLint;
import android.app.ActionBar;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ComponentName;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.Html;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.RequiresApi;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.google.android.gms.maps.model.LatLng;
import com.nostra13.universalimageloader.cache.disc.impl.UnlimitedDiskCache;
import com.nostra13.universalimageloader.cache.disc.naming.HashCodeFileNameGenerator;
import com.nostra13.universalimageloader.cache.memory.impl.UsingFreqLimitedMemoryCache;
import com.nostra13.universalimageloader.core.DisplayImageOptions;
import com.nostra13.universalimageloader.core.ImageLoaderConfiguration;
import com.nostra13.universalimageloader.core.assist.QueueProcessingType;
import com.nostra13.universalimageloader.core.download.BaseImageDownloader;
import com.nostra13.universalimageloader.utils.StorageUtils;

import java.io.File;
import java.lang.reflect.Method;
import java.util.function.IntConsumer;

import bg.znestorov.sofbus24.closest.stations.map.RetrieveCurrentLocation;
import bg.znestorov.sofbus24.closest.stations.map.RetrieveCurrentLocationTimeout;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.RetrieveCurrentLocationTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.ClosestStationsMap;
import bg.znestorov.sofbus24.main.DroidTrans;
import bg.znestorov.sofbus24.main.DroidTransDialog;
import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.WebPage;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.HmsUtils;
import bg.znestorov.sofbus24.utils.ImageContent;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.MapUtils;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * The class contains only a static methods, helping with Activity interactions
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
@SuppressLint("InlinedApi")
public class ActivityUtils {

    static final String TAG_GOOGLE_PLAY_DIALOG = "GooglePlayServicesErrorDialog";

    // Used when the application object is not a GlobalEntity
    private static GlobalEntity restrictedGlobalContext;

    /**
     * Get the application object. During a backup or a restore the system starts the process with its
     * own application class. Then all screens use one GlobalEntity, which is created here.
     *
     * @param context the current context
     * @return the global information of the application
     */
    public static synchronized GlobalEntity getGlobalContext(Context context) {
        Context applicationContext = context.getApplicationContext();
        if (applicationContext instanceof GlobalEntity) {
            return (GlobalEntity) applicationContext;
        }

        if (restrictedGlobalContext == null) {
            restrictedGlobalContext = new RestrictedGlobalEntity(applicationContext);
        }
        return restrictedGlobalContext;
    }

    /**
     * Get a launcher for a previously-{@link ActivityResultCaller#registerForActivityResult}
     * prepared call to start the process of executing an {@link ActivityResultContracts},
     * associated with the main screen.
     *
     * @return {@link ActivityResultLauncher}, associated with the main screen
     */
    public static ActivityResultLauncher<Intent> getHomeScreenLauncher(Activity context) {
        HomeScreenSelect hssContext = getGlobalContext(context)
                .getHssContext();
        return hssContext.getHomeScreenLauncher();
    }

    /**
     * Cause this Activity to be recreated with a new instance. This results in essentially
     * the same flow as when the Activity is created due to a configuration change - the
     * current instance will go through its lifecycle.
     *
     * @param context      Context of the current activity
     * @param isHomeScreen if the current activity is a home screen
     */
    public static void recreateActivity(Activity context, boolean isHomeScreen) {
        if (isHomeScreen) {
            HomeScreenSelect hssContext = getGlobalContext(context)
                    .getHssContext();

            // The start screen is missing after the system has stopped the application, so it
            // can't open a new home screen
            if (hssContext == null || hssContext.isDestroyed()) {
                context.recreate();
                return;
            }
        }

        context.finish();
        context.overridePendingTransition(0, 0);
        if (isHomeScreen) {
            try {
                getHomeScreenLauncher(context).launch(context.getIntent());
            } catch (Exception e) {
                // Do nothing, it should not happen, as the HomeScreenSelect is checked above
            }
        } else {
            context.startActivity(context.getIntent());
        }
        context.overridePendingTransition(0, 0);
    }

    /**
     * Request the focus and show a keyboard on EditText field
     *
     * @param context  Context of the current activity
     * @param editText the EditText field
     */
    public static void showKeyboard(Context context, EditText editText) {
        // Focus the field
        editText.requestFocus();

        // Show soft keyboard for the user to enter the value
        InputMethodManager imm = (InputMethodManager) context
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT);
    }

    /**
     * Request the focus and hide the keyboard on EditText field
     *
     * @param context  Context of the current activity
     * @param editText the EditText field
     */
    public static void hideKeyboard(Context context, EditText editText) {
        // Hide soft keyboard
        InputMethodManager imm = (InputMethodManager) context
                .getSystemService(Context.INPUT_METHOD_SERVICE);

        if (editText != null) {
            imm.hideSoftInputFromWindow(editText.getWindowToken(), 0);
        }
    }

    /**
     * Request the focus and hide the keyboard. A tap on a result of a search has to do it before the next
     * screen opens, because otherwise Android shows the keyboard again when the user comes back
     *
     * @param context Context of the current activity
     */
    public static void hideKeyboard(Activity context) {
        InputMethodManager inputMethodManager = (InputMethodManager) context
                .getSystemService(Activity.INPUT_METHOD_SERVICE);

        View view = context.getCurrentFocus();
        if (view != null) {
            inputMethodManager
                    .hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    /**
     * Init the UIL image loader
     *
     * @param context the current activity context
     * @return current ImageLoaderConfiguration
     */
    @SuppressLint("NewApi")
    public static ImageLoaderConfiguration initImageLoader(Context context) {
        File cacheDir = StorageUtils.getCacheDirectory(context);

        ImageLoaderConfiguration config;
        config = new ImageLoaderConfiguration.Builder(context)
                .taskExecutor(AsyncTask.THREAD_POOL_EXECUTOR)
                .taskExecutorForCachedImages(AsyncTask.THREAD_POOL_EXECUTOR)
                .threadPoolSize(3)
                .threadPriority(Thread.NORM_PRIORITY - 1)
                .tasksProcessingOrder(QueueProcessingType.FIFO)
                .denyCacheImageMultipleSizesInMemory()
                .memoryCache(new UsingFreqLimitedMemoryCache(2 * 1024 * 1024))
                .memoryCacheSize(2 * 1024 * 1024)
                .discCache(new UnlimitedDiskCache(cacheDir))
                .discCacheSize(50 * 1024 * 1024)
                .discCacheFileCount(100)
                .discCacheFileNameGenerator(new HashCodeFileNameGenerator())
                .imageDownloader(new BaseImageDownloader(context))
                .defaultDisplayImageOptions(DisplayImageOptions.createSimple())
                .build();

        return config;
    }

    /**
     * Create the display image options according via the Universal Image Loader
     * options
     *
     * @return the configured display image options
     */
    public static DisplayImageOptions displayImageOptions() {
        DisplayImageOptions displayImageOptions = new DisplayImageOptions.Builder()
                .delayBeforeLoading(0).cacheInMemory(true).cacheOnDisc(true)
                .build();

        return displayImageOptions;
    }

    /**
     * Open the page of an application in the store, or on its site if there is no store
     *
     * @param context     current Activity context
     * @param packageName the package of the application
     */
    public static void openStorePage(Activity context, String packageName) {
        for (String address : new String[]{"market://details?id=", "https://play.google.com/store/apps/details?id="}) {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address + packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_WHEN_TASK_RESET));
                return;
            } catch (ActivityNotFoundException e) {
                // Try the next address
            }
        }

        // There is no store and no browser
        showToast(context, context.getString(R.string.app_store_error), Toast.LENGTH_LONG);
    }

    /**
     * Show a short message
     *
     * @param context  the current activity context
     * @param text     the text of the message
     * @param duration the duration from the class Toast
     */
    public static void showToast(Context context, CharSequence text, int duration) {
        createToast(context, text, duration).show();
    }

    /**
     * Since Android 12 the system cuts the text of a message after the second line, so a longer one has
     * an own view. Android shows it only while the application is on the screen
     */
    private static Toast createToast(Context context, CharSequence text, int duration) {
        Toast toast = Toast.makeText(context, text, duration);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context instanceof Activity) {
            View view = ((Activity) context).getLayoutInflater().inflate(R.layout.long_toast, null);
            TextView textView = view.findViewById(R.id.long_toast_text);
            textView.setText(text);

            // About the width of the text in the message of the system
            int width = dpToPx((Activity) context, 210);
            if (StaticLayout.Builder.obtain(text, 0, text.length(), textView.getPaint(), width)
                    .build().getLineCount() > 2) {
                toast.setView(view);
            }
        }
        return toast;
    }

    /**
     * Make a row of a grid as high as its highest item. The grid itself looks only at the last one
     *
     * @param rowView  the item that is filled
     * @param parent   the list or the grid with the items
     * @param position the position of the item
     * @param count    the number of all items
     * @param fill     fills "rowView" with the texts of another item
     */
    public static void setGridRowHeight(View rowView, ViewGroup parent, int position, int count, IntConsumer fill) {
        if (!(parent instanceof GridView) || ((GridView) parent).getColumnWidth() <= 0) {
            return;
        }

        int columns = Math.max(1, ((GridView) parent).getNumColumns());
        int first = position - position % columns;
        int width = View.MeasureSpec.makeMeasureSpec(((GridView) parent).getColumnWidth(), View.MeasureSpec.EXACTLY);
        int height = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int highest = 0;
        rowView.setMinimumHeight(0);
        for (int i = first; i < Math.min(first + columns, count); i++) {
            fill.accept(i);
            rowView.measure(width, height);
            highest = Math.max(highest, rowView.getMeasuredHeight());
        }
        rowView.setMinimumHeight(highest);
    }

    /**
     * Show no station coordinates alert dialog
     *
     * @param context current Activity context
     */
    public static void showNoCoordinatesToast(Activity context) {
        showToast(context,
                context.getString(R.string.app_coordinates_error),
                Toast.LENGTH_LONG);
    }

    /**
     * Show no Internet alert dialog
     *
     * @param context current Activity context
     */
    public static void showNoInternetToast(Activity context) {
        showToast(context, context.getString(R.string.app_internet_error),
                Toast.LENGTH_LONG);
    }

    /**
     * Show no Info alert dialog
     *
     * @param context current Activity context
     * @param msg     message to be shown on the alert dialog
     */
    public static void showNoInfoAlertToast(Activity context, Spanned msg) {
        showToast(context, msg, Toast.LENGTH_LONG);
    }

    /**
     * Show no Internet or Schedule alert dialog
     *
     * @param context current Activity context
     */
    public static void showNoInternetOrInfoToast(Activity context) {
        showToast(context,
                context.getString(R.string.app_internet_or_info_error),
                Toast.LENGTH_LONG);
    }

    /**
     * Close the application
     *
     * @param context the current Activity context
     */
    public static void closeApplication(Activity context) {
        context.finish();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    /**
     * Restart the application (open the start screen in a new task and stop
     * this process)
     *
     * @param context the current Activity context
     */
    public static void restartApplication(Activity context) {
        if (context != null) {
            // The system opens the start screen in a new process
            context.startActivity(Intent.makeRestartActivityTask(
                    new ComponentName(context, HomeScreenSelect.class)));

            // Stop the process at once, because it keeps the old settings and
            // can write them over the restored ones
            android.os.Process.killProcess(android.os.Process.myPid());
        }
    }

    /**
     * Check if the stations already exists in the favorites database and set its content.
     *
     * @param context              the current Activity context
     * @param favouritesDatasource the FavouritesDatasource
     * @param station              the current station
     * @param favouritesImageView  the imageView indicating the station status (if null - no
     *                             action is taken for it)
     */
    public static void setFavouritesStation(Activity context,
                                            FavouritesDataSource favouritesDatasource,
                                            StationEntity station,
                                            ImageView favouritesImageView) {
        favouritesImageView.setImageResource(
                getFavouritesStationContent(context, IMAGE_SRC, favouritesDatasource, station));
        favouritesImageView.setContentDescription(
                context.getString(getFavouritesStationContent(context, IMAGE_CONTENT_DESCRIPTION, favouritesDatasource, station)));
    }

    /**
     * Get the favorites image content according to this if exists in the Favorites
     * Database
     *
     * @param context the current Activity context
     * @param imageContent the desired image content to be set
     * @param favouritesDatasource the FavouritesDatasource
     * @param station the station on the current row
     * @return the station image content id
     */
    private static int getFavouritesStationContent(Activity context,
                                                   ImageContent imageContent,
                                                   FavouritesDataSource favouritesDatasource,
                                                   StationEntity station) {
        try {
            favouritesDatasource.open();
            switch (imageContent) {
                case IMAGE_SRC:
                    return favouritesDatasource.getStation(station) == null
                            ? ThemeChange.getResourceId(context, R.attr.appThemeStarEmpty)
                            : R.drawable.ic_fav_full;
                case IMAGE_CONTENT_DESCRIPTION:
                    return favouritesDatasource.getStation(station) == null
                            ? R.string.app_add_favourites
                            : R.string.app_remove_favourites;
                default:
                    return -1;
            }

        } finally {
            favouritesDatasource.close();
        }
    }

    /**
     * Check if the stations already exists in the favorites database and
     * add/remove it to/from there. If a favorites imageView is given as a
     * parameter, change it icon accordingly.
     *
     * @param context              the current Activity context
     * @param favouritesDatasource the FavouritesDatasource
     * @param station              the current station
     * @param favouritesImageView  the imageView indicating the station status (if null - no
     *                             action is taken for it)
     */
    public static void toggleFavouritesStation(Activity context,
                                               FavouritesDataSource favouritesDatasource, StationEntity station,
                                               ImageView favouritesImageView) {
        // Check if the station is added to the favorites database
        favouritesDatasource.open();
        boolean isStationFavourite = favouritesDatasource.getStation(station) != null;
        favouritesDatasource.close();

        if (!isStationFavourite) {
            addToFavourites(context, favouritesDatasource, station);

            if (favouritesImageView != null) {
                favouritesImageView.setImageResource(R.drawable.ic_fav_full);
                favouritesImageView.setContentDescription(
                        context.getString(R.string.app_remove_favourites));
            }
        } else {
            removeFromFavourites(context, favouritesDatasource, station);

            if (favouritesImageView != null) {
                favouritesImageView.setImageResource(
                        ThemeChange.getResourceId(context, R.attr.appThemeStarEmpty));
                favouritesImageView.setContentDescription(
                        context.getString(R.string.app_add_favourites));
            }
        }
    }

    /**
     * Add the station to the favorites database and indicates that the home
     * screen favorites section is changed.
     *
     * @param context              the current Activity context
     * @param favouritesDatasource the FavouritesDatasource
     * @param station              the current station
     */
    public static void addToFavourites(Activity context,
                                       FavouritesDataSource favouritesDatasource, StationEntity station) {
        // Get the application context
        GlobalEntity globalContext = getGlobalContext(context);

        // Declare that the home screen sections are changed
        globalContext.setFavouritesChanged(true);
        globalContext.setVbChanged(isVBStationChanged(station));

        // Add the station to the favorites section
        favouritesDatasource.open();
        favouritesDatasource.createStation(station);
        favouritesDatasource.close();

        // Show a toast message to inform the user that the station is added to
        // the favorites section
        showToast(context,
                Html.fromHtml(String.format(
                        context.getString(R.string.app_toast_add_favourites),
                        Utils.getHtmlStationName(station.getName()), station.getNumber())),
                Toast.LENGTH_LONG);
    }

    /**
     * Delete the station from the favorites database and indicates that the
     * home screen favorites section is changed.
     *
     * @param context              the current Activity context
     * @param favouritesDatasource the FavouritesDatasource
     * @param station              the current station
     */
    public static void removeFromFavourites(Activity context,
                                            FavouritesDataSource favouritesDatasource, StationEntity station) {
        // Get the application context
        GlobalEntity globalContext = getGlobalContext(context);

        // Declare that the home screen sections are changed
        globalContext.setFavouritesChanged(true);
        globalContext.setVbChanged(isVBStationChanged(station));

        // Delete the station from the favorites section
        favouritesDatasource.open();
        favouritesDatasource.deleteStation(station);
        favouritesDatasource.close();

        // Show a toast message to inform the user that the station is deleted
        // from the favorites section
        showToast(context,
                Html.fromHtml(String.format(
                        context.getString(R.string.app_toast_remove_favourites),
                        Utils.getHtmlStationName(station.getName()), station.getNumber())),
                Toast.LENGTH_LONG);
    }

    /**
     * Update the station info in the favourites DB
     *
     * @param context the current Activity context
     * @param station the current station
     */
    public static void updateFavouritesStationInfo(Activity context,
                                                   StationEntity station) {
        FavouritesDataSource favouritesDatasource = new FavouritesDataSource(
                context);
        favouritesDatasource.open();
        favouritesDatasource.updateStationInfo(station);
        favouritesDatasource.close();
    }

    /**
     * Check if the station changed is not METRO
     *
     * @param station the current station
     * @return if the station changed is not metro one
     */
    private static boolean isVBStationChanged(StationEntity station) {
        boolean isVBStationChanged = false;

        if (station != null && station.getType() != null) {
            switch (station.getType()) {
                case METRO:
                case METRO1:
                case METRO2:
                case METRO3:
                case METRO4:
                    isVBStationChanged = false;
                    break;
                default:
                    isVBStationChanged = true;
                    break;
            }
        }

        return isVBStationChanged;
    }

    /**
     * Create an input filter to limit characters in an EditText
     *
     * @return an input filter
     */
    public static InputFilter createInputFilter() {
        InputFilter inputFilter = new InputFilter() {
            @Override
            public CharSequence filter(CharSequence source, int start, int end,
                                       Spanned dest, int dstart, int dend) {

                // InputFilters are a little complicated in Android versions
                // that display dictionary suggestions. You sometimes get a
                // SpannableStringBuilder, sometimes a plain String in the
                // source parameter
                if (source instanceof SpannableStringBuilder) {
                    SpannableStringBuilder sourceAsSpannableBuilder = (SpannableStringBuilder) source;
                    for (int i = end - 1; i >= start; i--) {
                        char currentChar = source.charAt(i);
                        if (!isCharAllowed(currentChar)) {
                            sourceAsSpannableBuilder.delete(i, i + 1);
                        }
                    }
                    return source;
                } else {
                    StringBuilder filteredStringBuilder = new StringBuilder();
                    for (int i = start; i < end; i++) {
                        char currentChar = source.charAt(i);
                        if (isCharAllowed(currentChar)) {
                            filteredStringBuilder.append(currentChar);
                        }
                    }
                    return filteredStringBuilder.toString();
                }
            }
        };

        return inputFilter;
    }

    /**
     * Check if a character is allowed (if it is a valid input)
     *
     * @param currentChar the entered char
     * @return if it is allowed or not
     */
    public static boolean isCharAllowed(char currentChar) {
        boolean isCharAllowed = false;

        if (Character.isLetterOrDigit(currentChar)
                || Character.isSpaceChar(currentChar) || currentChar == '-'
                || currentChar == '.') {
            isCharAllowed = true;
        }

        return isCharAllowed;
    }

    /**
     * Lock the device in the current device orientation
     *
     * @param context the current Activity context
     */
    @SuppressLint("SourceLockedOrientationActivity")
    public static void lockScreenOrientation(Activity context) {
        int currentOrientation = context.getResources().getConfiguration().orientation;
        try {
            if (currentOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                context.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            } else {
                context.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
            }
        } catch (Exception ignored) {
            // Bug in Android code for Android API 26
            // https://stackoverflow.com/a/47309343/7794942
        }
    }

    /**
     * Unlock the orientation of the device
     *
     * @param context the current Activity context
     */
    public static void unlockScreenOrientation(Activity context) {
        context.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    /**
     * Check if there is an Internet connection or not
     *
     * @param context the current Activity context
     * @return if there is an Internet connection
     */
    public static boolean haveNetworkConnection(Activity context) {
        boolean haveConnectedWifi = false;
        boolean haveConnectedMobile = false;
        boolean haveConnected = false;

        ConnectivityManager connectivityManager = (ConnectivityManager) context
                .getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo[] allNetworkInfo = connectivityManager.getAllNetworkInfo();

        for (NetworkInfo networkInfo : allNetworkInfo) {
            if ("WIFI".equalsIgnoreCase(networkInfo.getTypeName())) {
                if (networkInfo.isConnected()) {
                    haveConnectedWifi = true;
                }
            }

            if ("MOBILE".equalsIgnoreCase(networkInfo.getTypeName())) {
                if (networkInfo.isConnected()) {
                    haveConnectedMobile = true;
                }
            }
        }

        if (!haveConnectedWifi && !haveConnectedMobile) {
            NetworkInfo networkInfo = connectivityManager
                    .getActiveNetworkInfo();
            haveConnected = networkInfo != null && networkInfo.isAvailable()
                    && networkInfo.isConnected();
        }

        return haveConnectedWifi || haveConnectedMobile || haveConnected;
    }

    /**
     * Convert dp to pixels
     *
     * @param context the current activity context
     * @param dp      the dip size
     * @return the pixel size
     */
    public static int dpToPx(Activity context, int dp) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round((float) dp * density);
    }

    /**
     * Show activity as a Dialog window (to show activity as dialog and dim the
     * background, you need to declare <b>android:theme="@style/PopupTheme"</b>
     * on for the chosen activity on the manifest)
     *
     * @param activity    the activity
     * @param isInvisible mark if the activity will be invisible or not
     */
    public static void showAsPopup(Activity activity, boolean isInvisible) {
        activity.requestWindowFeature(Window.FEATURE_ACTION_BAR);

        activity.getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,
                WindowManager.LayoutParams.FLAG_DIM_BEHIND);

        Display display = activity.getWindowManager().getDefaultDisplay();
        DisplayMetrics metrics = new DisplayMetrics();
        display.getMetrics(metrics);

        int pixelsHeight = metrics.heightPixels;
        int pixelsWidth = metrics.widthPixels;
        if (!isInvisible) {
            if (pixelsHeight > pixelsWidth) {
                // Portrait orientation
                pixelsWidth = (int) (pixelsHeight * 0.50);
                pixelsHeight = (int) (pixelsHeight * 0.88);
            } else {
                // Landscape orientation
                pixelsWidth = (int) (pixelsWidth * 0.50);
                pixelsHeight = (int) (pixelsHeight * 0.88);
            }
        } else {
            pixelsWidth = 0;
            pixelsHeight = 0;
        }

        LayoutParams params = activity.getWindow().getAttributes();
        params.height = pixelsHeight;
        params.width = pixelsWidth;
        params.alpha = 1.0f;
        params.dimAmount = 0.5f;

        activity.getWindow().setAttributes(
                params);

        // The screen under the popup is black too
        if (ThemeChange.isAmoledTheme(activity)) {
            activity.getWindow().setBackgroundDrawableResource(R.drawable.popup_amoled);
        }
    }

    /**
     * Set finish on touch outside to be activated only on pre Honeycomb devices
     *
     * @param context the current activity context
     * @param finish  if the activity has to be finished
     */
    @SuppressLint("NewApi")
    public static void setFinishOnTouchOutside(Activity context, boolean finish) {

        int sdkVersion = Build.VERSION.SDK_INT;
        if (sdkVersion >= Build.VERSION_CODES.HONEYCOMB) {
            context.setFinishOnTouchOutside(finish);
        }
    }

    /**
     * Check where the touch event is triggered
     *
     * @param context the current activity context
     * @param event   the motion event that was triggered
     * @return if the event was out of the window bounds
     */
    public static boolean isOutOfBounds(Activity context, MotionEvent event) {

        final int x = (int) event.getX();
        final int y = (int) event.getY();
        final int slop = ViewConfiguration.get(context)
                .getScaledWindowTouchSlop();
        final View decorView = context.getWindow().getDecorView();
        return (x < -slop) || (y < -slop)
                || (x > (decorView.getWidth() + slop))
                || (y > (decorView.getHeight() + slop));
    }

    /**
     * Force the tabs not to be embedded in the ActionBar
     *
     * @param context the current activity context
     */
    @RequiresApi(Build.VERSION_CODES.HONEYCOMB)
    public static void forceTabs(FragmentActivity context) {
        try {
            final android.app.ActionBar actionBar = context.getActionBar();
            final Method setHasEmbeddedTabsMethod = actionBar.getClass()
                    .getDeclaredMethod("setHasEmbeddedTabs", boolean.class);
            setHasEmbeddedTabsMethod.setAccessible(true);
            setHasEmbeddedTabsMethod.invoke(actionBar, false);
        } catch (final Exception e) {
            // This error is safe to ignore, standard tabs will appear.
        }
    }

    /**
     * Show a GooglePlayErrorDialog
     *
     * @param fragment the current fragment
     */
    public static void showGooglePlayServicesErrorDialog(Fragment fragment) {
        GooglePlayServicesErrorDialog googlePlayServicesErrorDialog = GooglePlayServicesErrorDialog
                .newInstance(fragment.getString(R.string.app_google_play_msg));
        googlePlayServicesErrorDialog.show(fragment.getFragmentManager(),
                "GooglePlayServicesErrorDialog");
    }

    /**
     * Show a GooglePlayErrorDialog
     *
     * @param fragmentActivity the current activity
     */
    public static void showGooglePlayServicesErrorDialog(
            FragmentActivity fragmentActivity) {
        GooglePlayServicesErrorDialog googlePlayServicesErrorDialog = GooglePlayServicesErrorDialog
                .newInstance(fragmentActivity
                        .getString(R.string.app_google_play_msg));
        googlePlayServicesErrorDialog.show(
                fragmentActivity.getSupportFragmentManager(),
                "GooglePlayServicesErrorDialog");
    }

    /**
     * Show a GoogleStreetViewErrorDialog
     *
     * @param fragment the current fragment
     */
    public static void showGoogleStreetViewErrorDialog(Fragment fragment) {
        GoogleStreetViewErrorDialog googleStreetViewErrorDialog = new GoogleStreetViewErrorDialog();
        googleStreetViewErrorDialog.show(fragment.getFragmentManager(),
                "GoogleStreetViewErrorDialog");
    }

    /**
     * Show a GoogleStreetViewErrorDialog
     *
     * @param fragmentActivity the current activity
     */
    public static void showGoogleStreetViewErrorDialog(
            FragmentActivity fragmentActivity) {
        GoogleStreetViewErrorDialog googleStreetViewErrorDialog = new GoogleStreetViewErrorDialog();
        googleStreetViewErrorDialog.show(
                fragmentActivity.getSupportFragmentManager(),
                "GooglePlayServicesErrorDialog");
    }

    /**
     * In case of API level 8-14, there is a problem with the background of the
     * AlertDialogs. If we want a LIGHT, we should inverse the current one. The
     * isInverseBackgroundForced is used to determine which theme
     * should be used:
     * <ul>
     * <li>TRUE - light background</li>
     * <li>FALSE - dark background</li>
     * </ul>
     *
     * @param context       the current activity context
     * @param dialogBuilder the dialog builder
     */
    public static void setInverseBackgroundForced(Activity context,
                                                  AlertDialog.Builder dialogBuilder) {
        int sdkVersion = Build.VERSION.SDK_INT;
        boolean isInverseBackgroundForced = true;

        if (sdkVersion < Build.VERSION_CODES.HONEYCOMB) {
            dialogBuilder.setInverseBackgroundForced(isInverseBackgroundForced);
        }
    }

    /**
     * Workaround to set the subtitle of the first started tab (in android
     * version lower than HONEYCOMB its in different language)
     *
     * @param context   the current activity context
     * @param actionBar the action bar
     */
    public static void setHomeScreenActionBarSubtitle(Activity context,
                                                      ActionBar actionBar, String subtitle, String subtitlePreHoneycomb) {
        int sdkVersion = Build.VERSION.SDK_INT;

        if (sdkVersion < Build.VERSION_CODES.HONEYCOMB
                && "bg".equals(LanguageChange.getUserLocale(context))) {
            actionBar.setSubtitle(subtitlePreHoneycomb);
        } else {
            actionBar.setSubtitle(subtitle);
        }
    }

    /**
     * Show a long toast
     *
     * @param context           the current activity context
     * @param message           the message
     * @param millisInFuture    the millis in future
     * @param countDownInterval the count down interval
     */
    private static void showLongToast(Activity context, String message,
                                      long millisInFuture, long countDownInterval) {

        showLongToast(context, Html.fromHtml(message), millisInFuture,
                countDownInterval);
    }

    /**
     * Show a long toast which is two times Toast.LENGTH_LONG
     *
     * @param context the current activity context
     * @param message the message
     */
    public static void showLongToast(Activity context, String message) {

        showLongToast(context, Html.fromHtml(message), 3000, 1000);
    }

    /**
     * Show a long toast which is 1.5 times Toast.LENGTH_LONG
     *
     * @param context the current activity context
     * @param message the message
     */
    public static void showMiddleToast(Activity context, String message) {

        showLongToast(context, Html.fromHtml(message), 2000, 1000);
    }

    /**
     * Show a long toast
     *
     * @param context           the current activity context
     * @param message           the message
     * @param millisInFuture    the millis in future
     * @param countDownInterval the count down interval
     */
    private static void showLongToast(Activity context, Spanned message,
                                      long millisInFuture, long countDownInterval) {

        final Toast registrationToast = createToast(context, message, Toast.LENGTH_LONG);
        registrationToast.show();

        new CountDownTimer(millisInFuture, countDownInterval) {
            public void onTick(long millisUntilFinished) {
                registrationToast.show();
            }

            public void onFinish() {
                registrationToast.show();
            }
        }.start();
    }

    /**
     * Start the ClosestStationsMap activity and checking if this is possible
     *
     * @param context         the current activity context
     * @param fragmentManager the fragment manager of the activity/fragment
     * @param isDirectStart   is the ClosestStationsMap should be started directly or to
     *                        found the current location firstly
     */
    public static void startClosestStationsMap(FragmentActivity context,
                                               FragmentManager fragmentManager, boolean isDirectStart) {

        GlobalEntity globalContext = getGlobalContext(context);

        if (!globalContext.areServicesAvailable()) {
            // The start screen tries again on every return, and the message may be still open
            if (fragmentManager.findFragmentByTag(TAG_GOOGLE_PLAY_DIALOG) != null) {
                return;
            }

            GooglePlayServicesErrorDialog googlePlayServicesErrorDialog = GooglePlayServicesErrorDialog
                    .newInstance(context
                            .getString(R.string.app_google_play_msg));
            googlePlayServicesErrorDialog.show(fragmentManager,
                    TAG_GOOGLE_PLAY_DIALOG);
        } else {
            if (isDirectStart) {
                // In case of a Huawei tablet, firstly check if the GPS is enabled
                // This is required because of a problem with these devices
                if (HmsUtils.isHms() && !globalContext.isPhoneDevice()
                        && !MapUtils.areLocationServicesAvailable(context)) {
                    if (fragmentManager.findFragmentByTag("dialogFragment") == null) {
                        MapUtils.showLocationSourceDialog(fragmentManager);
                    }
                    return;
                }

                Bundle bundle = new Bundle();
                bundle.putBoolean(
                        ClosestStationsMap.BUNDLE_IS_CS_MAP_HOME_SCREEN, true);

                Intent closestStationsMapIntent = new Intent(context,
                        ClosestStationsMap.class);
                closestStationsMapIntent.putExtras(bundle);
                getHomeScreenLauncher(context).launch(closestStationsMapIntent);
            } else if (MapUtils.isLocationAllowed(context)
                    && !MapUtils.areLocationServicesAvailable(context)) {
                MapUtils.showLocationSourceDialog(fragmentManager);
            } else {
                // The map itself asks for the location and finds it, so there is nothing to wait for
                context.startActivity(new Intent(context, ClosestStationsMap.class));
            }
        }
    }

    /**
     * Start the DroidTrans activity
     *
     * @param context         the current activity context
     * @param fragmentManager the fragment manager of the activity
     * @param isHomeScreen    is the DroidTrans home screen or not
     */
    public static void startDroidTrans(FragmentActivity context,
                                       FragmentManager fragmentManager, boolean isHomeScreen) {

        // DroidTrans itself asks for the location, so there is nothing to wait for
        if (!isHomeScreen && !MapUtils.isLocationAllowed(context)) {
            GlobalEntity globalContext = getGlobalContext(context);
            Intent droidTransIntent = new Intent(context, globalContext.isPhoneDevice()
                    ? DroidTrans.class : DroidTransDialog.class);
            droidTransIntent.putExtra(Constants.BUNDLE_DROID_TRANS, new LatLng(
                    Constants.GLOBAL_PARAM_SOFIA_CENTER_LATITUDE,
                    Constants.GLOBAL_PARAM_SOFIA_CENTER_LONGITUDE));
            context.startActivity(droidTransIntent);
            return;
        }

        int timeout;
        ProgressDialog progressDialog;
        RetrieveCurrentLocationTypeEnum retrieveCurrentLocationType;

        if (isHomeScreen) {
            timeout = RetrieveCurrentLocationTimeout.TIMEOUT_DT_HOME_SCREEN;
            retrieveCurrentLocationType = RetrieveCurrentLocationTypeEnum.DT_HOME_SCREEN;

            progressDialog = null;
        } else {
            timeout = RetrieveCurrentLocationTimeout.TIMEOUT_DT;
            retrieveCurrentLocationType = RetrieveCurrentLocationTypeEnum.DT_INIT;

            progressDialog = new ProgressDialog(context);
            progressDialog.setMessage(context
                    .getString(R.string.app_loading_closest_station));
        }

        RetrieveCurrentLocation retrieveCurrentLocation = new RetrieveCurrentLocation(
                context, fragmentManager, progressDialog,
                retrieveCurrentLocationType);
        retrieveCurrentLocation.execute();

        RetrieveCurrentLocationTimeout retrieveCurrentLocationTimeout = new RetrieveCurrentLocationTimeout(
                retrieveCurrentLocation, timeout);
        (new Thread(retrieveCurrentLocationTimeout)).start();
    }

    /**
     * Start the WebPage activity and check if there is an Internet connection
     *
     * @param context the current activity context
     * @param vehicle the select ed vehicle
     */
    public static void startWebPageActivity(Activity context,
                                            VehicleEntity vehicle) {

        if (Utils.haveNetworkConnection(context)) {
            Bundle bundle = new Bundle();
            bundle.putSerializable(WebPage.BUNDLE_VEHICLE, vehicle);

            Intent webPageIntent = new Intent(context, WebPage.class);
            webPageIntent.putExtras(bundle);
            context.startActivity(webPageIntent);
        } else {
            ActivityUtils.showNoInternetOrInfoToast(context);
        }
    }

    /**
     * Show a toast that the home screen has changed
     *
     * @param context        the activity context
     * @param homeScreenName the home screen name
     */
    public static void showHomeActivityChangedToast(Activity context,
                                                    String homeScreenName) {
        GlobalEntity globalContext;
        try {
            globalContext = getGlobalContext(context);
        } catch (Exception e) {
            return;
        }

        if (globalContext != null && globalContext.isHomeActivityChanged()) {
            globalContext.setHomeActivityChanged(false);
            ActivityUtils.showLongToast(context, String.format(context
                            .getString(R.string.navigation_drawer_home_screen_changed),
                    homeScreenName), 2000, 1000);
        }
    }

    private static void setMapTransparent(ViewGroup group) {
        int childCount = group.getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) {
                setMapTransparent((ViewGroup) child);
            } else if (child instanceof SurfaceView) {
                child.setBackgroundColor(Color.TRANSPARENT);
            }
        }
    }

    /**
     * Set a transparent background to a WebView
     *
     * @param webView the WebView with a default background
     */
    public static void setWebViewTransparentBackground(WebView webView) {
        webView.setBackgroundColor(Color.argb(1, 0, 0, 0));
    }

    /**
     * Create a vehicle title in format - [VehicleType] [VehicleNumber]
     *
     * @param context       the current activity context
     * @param vehicleType   the selected vehicle type
     * @param vehicleNumber the selected vehicle number
     * @return title in format - [VehicleType] [VehicleNumber]
     */
    public static String getVehicleTitle(Activity context,
                                         VehicleTypeEnum vehicleType, String vehicleNumber) {

        return getVehicleTitle(context, new VehicleEntity(vehicleNumber,
                vehicleType, null));
    }

    /**
     * Create a vehicle title in format - [VehicleType] [VehicleNumber]
     *
     * @param context the current activity context
     * @param vehicle the selected vehicle
     * @return title in format - [VehicleType] [VehicleNumber]
     */
    public static String getVehicleTitle(Activity context, VehicleEntity vehicle) {

        String vehicleTitle;

        switch (vehicle.getType()) {
            case BUS:
                vehicleTitle = String.format(context.getString(R.string.pt_bus),
                        vehicle.getNumber());
                break;
            case TROLLEY:
                vehicleTitle = String
                        .format(context.getString(R.string.pt_trolley),
                                vehicle.getNumber());
                break;
            case TRAM:
                vehicleTitle = String.format(context.getString(R.string.pt_tram),
                        vehicle.getNumber());
                break;
            default:
                vehicleTitle = String.format(context.getString(R.string.pt_metro),
                        vehicle.getNumber());
                break;
        }

        return vehicleTitle;
    }

    /**
     * Create a station title in format - [Station name] ([Station number])
     *
     * @param station the chosen station
     * @return title in format - [Station name] ([Station number])
     */
    public static String getStationTitle(StationEntity station) {

        String stationTitle = String.format("%s (%s)", station.getName(),
                station.getNumber());

        return stationTitle;
    }

    /**
     * A GlobalEntity that is not created by the system
     */
    private static class RestrictedGlobalEntity extends GlobalEntity {

        RestrictedGlobalEntity(Context applicationContext) {
            attachBaseContext(applicationContext);
            onCreate();
        }
    }
}