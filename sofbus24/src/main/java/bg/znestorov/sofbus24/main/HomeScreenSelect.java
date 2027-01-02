package bg.znestorov.sofbus24.main;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.res.Resources;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.ImageButton;
import android.widget.RadioGroup;
import android.widget.RadioGroup.OnCheckedChangeListener;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;

import java.util.List;

import bg.znestorov.sofbus24.about.Configuration;
import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.droidtrans.DroidTransLoadInfo;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.home.screen.Sofbus24DatabaseErrorDialog;
import bg.znestorov.sofbus24.home.screen.Sofbus24DatabaseErrorDialog.OnRecreateDatabaseListener;
import bg.znestorov.sofbus24.navigation.NavDrawerHomeScreenPreferences;
import bg.znestorov.sofbus24.schedule.ScheduleLoadVehicles;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.utils.activity.GooglePlayServicesErrorDialog;
import bg.znestorov.sofbus24.widget.ArrivalsWidget;

/**
 * The application startup activity. It is used to fill the DB with information,
 * to load some data and to check for an update periodically.
 * <p/>
 * A strange error occurs sometimes - {java.lang.NullPointerException in
 * android.app.LoadedApk.initializeJavaContextClassLoader}. This is a verbose
 * error message raised by underlying framework when dalvik re-install .apk file
 * and trying to reuse or recycle the previous opened activity/view from the
 * same package (if you haven't closed the previous installed app yet). It has
 * nothing to do with your app, moreover, it is very unlikely that your app will
 * get freezed or crashed cause by this verbose error message on end user's
 * device.
 * <p/>
 * For more information, StackOverflow post:<br/>
 * {<a href="http://stackoverflow.com/questions/10150899/runtimeexception-unable-to-instantiate-application/10158241#10158241">StackOverflow</a>}
 *
 * @author Zdravko Nestorov
 */
@SuppressLint("VisibleForTests")
public class HomeScreenSelect extends FragmentActivity implements
        OnRecreateDatabaseListener {

    public static final int REQUEST_CODE_HOME_SCREEN_SELECT = 0;
    public static final int RESULT_CODE_ACTIVITY_NEW = 1;
    public static final int RESULT_CODE_ACTIVITY_FINISH = 2;
    public static final int RESULT_CODE_ACTIVITY_RESTART = 3;
    private static final String BUNDLE_USER_CHOICE = "USER CHOICE";
    private static final String BUNDLE_IS_HOME_SCREEN_BOX_VIEW_VISIBLE = "IS HOME SCREEN BOX VIEW VISIBLE";
    private static final String BUNDLE_IS_START_DATA_LOADING = "IS START DATA LOADING";
    private static final Integer MAX_STARTUP_COUNT = 2;
    private FragmentActivity context;
    private GlobalEntity globalContext;
    private int userChoice = -1;
    private View homeScreenBoxView;
    private boolean isHomeScreenBoxViewVisible;
    private boolean shouldExecuteOnResume;
    // Indicates if the start data is loading (a recreated screen has to load it again)
    private boolean isStartDataLoading;
    // Indicates if the start data is loaded while the user is away, or the map can't be opened (the home
    // screen is opened in "onResume")
    private boolean isHomeScreenPostponed;
    // Indicates if a home screen is opened, and Android has not created it yet
    private boolean isHomeScreenNew;
    private boolean isAmoledTheme;

    /**
     * Make a launcher for a previously-{@link ActivityResultCaller#registerForActivityResult}
     * prepared call to start the process of executing an {@link ActivityResultContracts}, before
     * the activity is created to prevent orientation changes problems.
     */
    private final ActivityResultLauncher<Intent> homeScreenLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            new ActivityResultCallback<ActivityResult>() {
                @Override
                public void onActivityResult(ActivityResult result) {
                    shouldExecuteOnResume = false;

                    switch (result.getResultCode()) {
                        case RESULT_CODE_ACTIVITY_NEW:
                        case RESULT_CODE_ACTIVITY_RESTART:
                            // This screen has another look only in the AMOLED theme
                            if (isAmoledTheme != ThemeChange.isAmoledTheme(context)) {
                                ActivityUtils.recreateActivity(context, false);
                            } else {
                                processAppStartUp(null, false);
                            }
                            break;
                        case RESULT_CODE_ACTIVITY_FINISH:
                            finish();
                            break;
                        default:
                            // The home screen is closed or not opened by the system,
                            // so open it again (in "onResume")
                            shouldExecuteOnResume = true;
                            break;
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        isAmoledTheme = ThemeChange.isAmoledTheme(this);
        ThemeChange.selectAmoledTheme(this, R.style.AppThemeLauncherAmoled);
        super.onCreate(savedInstanceState);

        // Another launcher, or "Open" after an installation, can start this screen once more over the open
        // application. It would open a second home screen, and the arrivals from the widget can be under it
        if (!isTaskRoot() && getTaskInfo() != null) {
            finish();
            return;
        }
        initApplicationHssContext();

        LanguageChange.selectLocale(this);
        setContentView(R.layout.activity_home_screen_select);

        // Get the application and the current context
        context = HomeScreenSelect.this;
        userChoice = savedInstanceState == null ? -1 : savedInstanceState
                .getInt(BUNDLE_USER_CHOICE);
        isHomeScreenBoxViewVisible = savedInstanceState == null || savedInstanceState
                .getBoolean(BUNDLE_IS_HOME_SCREEN_BOX_VIEW_VISIBLE);
        shouldExecuteOnResume = false;
        isStartDataLoading = savedInstanceState != null && savedInstanceState
                .getBoolean(BUNDLE_IS_START_DATA_LOADING);

        // Init the layout fields
        initLayoutFields(savedInstanceState, true);
        ArrivalsWidget.onApplicationStarted(this);

        // Note that you shouldn't override the onBackPressed() as that will make the
        // "onBackPressedDispatcher" callback not to fire
        // https://stackoverflow.com/a/72634975/7794942
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                ActivityUtils.closeApplication(context);
            }
        });
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);

        // The start window is drawn before any code of the application, so Android 12+ keeps its theme
        // for the next starts. This can't be in "onCreate", because Android 12 ignores it there
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSplashScreen().setSplashScreenTheme(
                    isAmoledTheme ? R.style.AppThemeLauncherAmoled : Resources.ID_NULL);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        initApplicationHssContext();

        if (isHomeScreenPostponed) {
            // When another screen is still over this one, the home screen waits for the next return
            if (isOnlyScreen()) {
                startHomeScreen();
            }
        } else if (!shouldExecuteOnResume) {
            shouldExecuteOnResume = true;
        } else if (!isStartDataLoading
                && NavDrawerHomeScreenPreferences.isUserHomeScreenChosen(context)) {
            processAppStartUp(null, false);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {

        isHomeScreenBoxViewVisible = homeScreenBoxView
                .getVisibility() == View.VISIBLE;

        outState.putInt(BUNDLE_USER_CHOICE, userChoice);
        outState.putBoolean(BUNDLE_IS_HOME_SCREEN_BOX_VIEW_VISIBLE,
                isHomeScreenBoxViewVisible);
        outState.putBoolean(BUNDLE_IS_START_DATA_LOADING, isStartDataLoading);

        super.onSaveInstanceState(outState);
    }

    /**
     * Get a launcher for a previously-{@link ActivityResultCaller#registerForActivityResult}
     * prepared call to start the process of executing an {@link ActivityResultContracts},
     * associated with the main screen.
     *
     * @return {@link ActivityResultLauncher}, associated with the main screen
     */
    public ActivityResultLauncher<Intent> getHomeScreenLauncher() {
        // The start ends here. The vehicles first wait for the location, and this screen can be
        // recreated before that
        isStartDataLoading = false;
        isHomeScreenNew = true;
        return homeScreenLauncher;
    }

    /**
     * Check if a home screen may be opened now. The system may not open a screen while the user is away, and when
     * another screen is over this one (the arrivals from the widget), the home screen must not cover it
     *
     * @return if it may be opened now. If not, it is opened in "onResume"
     */
    public boolean isReadyForHomeScreen() {
        isHomeScreenPostponed = !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED) || !isOnlyScreen();
        return !isHomeScreenPostponed;
    }

    /**
     * Check if there is no other screen in the task. Android knows about a new screen before this one is paused
     */
    private boolean isOnlyScreen() {
        ActivityManager.RecentTaskInfo taskInfo = getTaskInfo();
        return taskInfo == null || taskInfo.numActivities <= 1;
    }

    /**
     * Close a new home screen, when it is over another one. The tap on the widget can bring the start screen to the front
     * for a moment, and Android creates the arrivals after the start screen has seen that it is alone, and before the home
     * screen. Only when the home screen is created, their order is sure
     *
     * @param homeScreen the home screen, which has not loaded anything yet
     * @return if it is closed. Then it is opened again in "onResume" of the start screen
     */
    static boolean closeHomeScreenOverAnother(Activity homeScreen) {
        HomeScreenSelect hssContext = ActivityUtils.getGlobalContext(homeScreen).getHssContext();
        if (hssContext == null || !hssContext.isHomeScreenNew) {
            return false;
        }
        hssContext.isHomeScreenNew = false;

        // The start screen and the home screen are two
        ActivityManager.RecentTaskInfo taskInfo = hssContext.getTaskInfo();
        if (taskInfo == null || taskInfo.numActivities <= 2) {
            return false;
        }
        hssContext.isHomeScreenPostponed = true;
        homeScreen.finish();
        return true;
    }

    /**
     * Get what Android knows about the task of this screen
     *
     * @return the information, or null if there is none, for example when another application has opened this
     * screen in its own task
     */
    private ActivityManager.RecentTaskInfo getTaskInfo() {
        List<ActivityManager.AppTask> tasks;
        try {
            tasks = getSystemService(ActivityManager.class).getAppTasks();
        } catch (RuntimeException e) {
            // Android gives no answer. The application has to start anyway
            return null;
        }

        for (ActivityManager.AppTask task : tasks) {
            try {
                ActivityManager.RecentTaskInfo taskInfo = task.getTaskInfo();
                if (taskInfo != null && taskInfo.id == getTaskId()) {
                    return taskInfo;
                }
            } catch (RuntimeException e) {
                // This task is closed meanwhile, the next one can be the right one
            }
        }
        return null;
    }

    /**
     * Initialize the layout fields and load the needed data
     *
     * @param savedInstanceState the state of the activity
     * @param isFirstTimeStart   check if the method has been already started
     */
    private void initLayoutFields(Bundle savedInstanceState,
                                  boolean isFirstTimeStart) {

        // Check if the home screen box view should be visible or not
        homeScreenBoxView = findViewById(R.id.sofbus24_home_screen_box_view);
        if (isHomeScreenBoxViewVisible) {
            showHomeScreenBoxView();
        } else {
            hideHomeScreenBoxView();
        }

        // Check what action to be taken on application startup
        View homeScreenView = findViewById(R.id.sofbus24_home_screen);
        View loadingView = findViewById(R.id.sofbus24_loading);

        boolean isHomeScreenSet = NavDrawerHomeScreenPreferences
                .isUserHomeScreenChosen(context);

        if (!isHomeScreenSet) {
            homeScreenView.setVisibility(View.VISIBLE);
            loadingView.setVisibility(View.GONE);

            processUserChoice(savedInstanceState);
        } else {
            homeScreenView.setVisibility(View.GONE);
            loadingView.setVisibility(View.VISIBLE);

            processAppStartUp(savedInstanceState, isFirstTimeStart);
        }
    }

    /**
     * Process the user choice and load the needed information
     *
     * @param savedInstanceState the state of the activity
     */
    private void processUserChoice(final Bundle savedInstanceState) {

        final RadioGroup homeScreenChoiceGroup = (RadioGroup) findViewById(R.id.sofbus24_home_screen_select);
        final ImageButton homeScreenChoiceBtn = (ImageButton) findViewById(R.id.sofbus24_home_screen_select_btn);

        // Check if there is any user choice
        if (userChoice >= 0) {
            homeScreenChoiceGroup.check(getCheckedViewId());
            homeScreenChoiceBtn.setVisibility(View.VISIBLE);
        }

        // Check if the device is a tablet and show only two possible home
        // screens
        if (globalContext != null && !globalContext.isPhoneDevice()) {
            findViewById(R.id.sofbus24_home_screen_droidtrans).setVisibility(
                    View.GONE);
        }

        // Show the next button in case of the first item selected
        homeScreenChoiceGroup
                .setOnCheckedChangeListener(new OnCheckedChangeListener() {

                    @Override
                    public void onCheckedChanged(RadioGroup group, int checkedId) {
                        userChoice = checkedId;

                        if (homeScreenChoiceBtn.getVisibility() == View.GONE) {
                            homeScreenChoiceBtn.setVisibility(View.VISIBLE);
                        }
                    }
                });

        // Set on click listener over the next button
        homeScreenChoiceBtn.setOnClickListener(new OnClickListener() {

            @Override
            public void onClick(View v) {
                int userChoice = getCheckedViewNumber(homeScreenChoiceGroup
                        .getCheckedRadioButtonId());

                // Check if the user selected GoogleMaps as a home screen and if
                // there are GooglePlayServices installed on its device
                if (userChoice == 1 && globalContext != null && !globalContext.areServicesAvailable()) {
                    GooglePlayServicesErrorDialog googlePlayServicesErrorDialog = GooglePlayServicesErrorDialog
                            .newInstance(getString(
                                    R.string.navigation_drawer_home_screen_error,
                                    getString(R.string.navigation_drawer_home_map)));
                    googlePlayServicesErrorDialog.show(
                            getSupportFragmentManager(),
                            "GooglePlayServicesHomeScreenErrorDialog");
                } else {
                    NavDrawerHomeScreenPreferences.setUserChoice(context,
                            userChoice);

                    initLayoutFields(savedInstanceState, false);
                }
            }
        });
    }

    /**
     * Get the id of the selected radio button
     *
     * @return the checked view id
     */
    private int getCheckedViewId() {

        int checkedViewId;

        switch (userChoice) {
            case 1:
                checkedViewId = R.id.sofbus24_home_screen_standard;
                break;
            case 2:
                checkedViewId = R.id.sofbus24_home_screen_map;
                break;
            case 3:
                checkedViewId = R.id.sofbus24_home_screen_droidtrans;
                break;
            default:
                checkedViewId = -1;
                break;
        }

        return checkedViewId;
    }

    /**
     * Check which radio button is checked by its id
     *
     * @param viewId the id of the checked radio button
     * @return the consequent number of the radio button
     */
    private int getCheckedViewNumber(int viewId) {

        int checkedViewNumber;

        switch (viewId) {
            case R.id.sofbus24_home_screen_standard:
                checkedViewNumber = 0;
                break;
            case R.id.sofbus24_home_screen_map:
                checkedViewNumber = 1;
                break;
            default:
                checkedViewNumber = 2;
                break;
        }

        return checkedViewNumber;

    }

    /**
     * Load the information into the database/objects and start the appropriate
     * screens
     *
     * @param savedInstanceState the state of the activity
     * @param isFirstTimeStart   check if the method has been already started
     */
    private void processAppStartUp(Bundle savedInstanceState,
                                   boolean isFirstTimeStart) {

        if (savedInstanceState == null || !isFirstTimeStart || isStartDataLoading) {

            // Creates the configuration file
            Configuration.createConfiguration(context);

            // Retrieve the information from the DB
            createDatabase();
        }
    }

    /**
     * Retrieve the information from the DB
     */
    private void createDatabase() {
        isStartDataLoading = true;

        CreateDatabases createDatabases = new CreateDatabases(context, 1);
        createDatabases.execute();
    }

    /**
     * Start the standard home screen fragment
     */
    private void startSofbus24() {
        Intent sofbus24Intent = new Intent(context, Sofbus24.class);
        getHomeScreenLauncher().launch(sofbus24Intent);
    }

    /**
     * The map is the chosen home screen, but it can't be opened on this device. The choice of the user
     * is not changed, because Google Play Services can be installed later
     */
    public void startWithoutMap() {
        isHomeScreenPostponed = false;
        shouldExecuteOnResume = false;
        startSofbus24();
    }

    /**
     * Actions after the AsyncTask is finished
     */
    private void startHomeScreen() {

        // The home screen is opened now, so do not open it once more in "onResume"
        isHomeScreenPostponed = false;
        shouldExecuteOnResume = false;

        int userHomeScreenChoice;
        if (NavDrawerHomeScreenPreferences.isUserHomeScreenChosen(context)) {
            userHomeScreenChoice = NavDrawerHomeScreenPreferences
                    .getUserHomeScreenChoice(context);
        } else {
            userHomeScreenChoice = 0;
            NavDrawerHomeScreenPreferences.setUserChoice(context,
                    userHomeScreenChoice);
        }

        switch (userHomeScreenChoice) {
            case 0:
                startSofbus24();
                break;
            case 1:
                ActivityUtils.startClosestStationsMap(context,
                        getSupportFragmentManager(), true);

                // The map can't be opened and there is only a message, so the start is not ready. The
                // loading view stays behind the message. Try again in "onResume"
                if (isStartDataLoading) {
                    isHomeScreenPostponed = true;
                }
                break;
            case 2:
                ActivityUtils.startDroidTrans(context, getSupportFragmentManager(),
                        true);
                break;
        }
    }

    @Override
    public void onRecreateDatabaseClicked() {
        showHomeScreenBoxView();
        createDatabase();
    }

    /**
     * Show the Sofbus 24 HomeScreenSelect the box view (this view contains the
     * choose home screen and loading parts)
     */
    private void showHomeScreenBoxView() {
        homeScreenBoxView.setVisibility(View.VISIBLE);
    }

    /**
     * Hide the Sofbus 24 HomeScreenSelect the box view (this view contains the
     * choose home screen and loading parts)
     */
    private void hideHomeScreenBoxView() {
        homeScreenBoxView.setVisibility(View.GONE);
    }

    /**
     * Check if this screen is closed or already replaced with a new one, so its
     * background tasks should not continue
     *
     * @return if the screen is closed
     */
    private boolean isClosed() {
        return isFinishing() || isDestroyed();
    }

    /**
     * Alert the user that the start data can't be loaded (the state may be
     * already saved, if the user has left the application)
     */
    private void showDatabaseErrorDialog() {
        isStartDataLoading = false;
        hideHomeScreenBoxView();

        getSupportFragmentManager().beginTransaction()
                .add(Sofbus24DatabaseErrorDialog.newInstance(), "dialog")
                .commitAllowingStateLoss();
    }

    /**
     * Class responsible for async creation of the databases
     *
     * @author Zdravko Nestorov
     * @version 1.0
     */
    @SuppressLint("StaticFieldLeak")
    public class CreateDatabases extends AsyncTask<Void, Void, Boolean> {

        private final FragmentActivity context;
        private final int startupCount;

        public CreateDatabases(FragmentActivity context, int startupCount) {
            this.context = context;
            this.startupCount = startupCount;
        }

        @Override
        protected Boolean doInBackground(Void... params) {

            // The old versions saved a copy of the directions of the lines in this file. Nothing
            // uses it now, because they are in the database with the stations
            context.deleteDatabase("schedule.db");

            // Create the database by copying it from the assets folder to the
            // internal memory
            Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(context);
            boolean isSofbus24DatabaseValid = Sofbus24DatabaseUtils
                    .isSofbus24DatabaseValid(context);

            return isSofbus24DatabaseValid;
        }

        @Override
        protected void onPostExecute(Boolean isSofbus24DatabaseValid) {
            super.onPostExecute(isSofbus24DatabaseValid);

            if (isClosed()) {
                return;
            }

            if (isSofbus24DatabaseValid) {
                new LoadStartingData(context, 1).execute();
            } else {

                // Delete the database (this way each time you restart the
                // application, it will automatically try to recreate the DB
                // copying the one placed in assets)
                Sofbus24DatabaseUtils.deleteSofbus24Database(context);

                // If there are more than @MAX_STARTUP_COUNT, alert the user
                // IMPORTANT: This case should not be reached anytime (very rare
                // case when the user can't copy the database correctly into the
                // memory)
                if (startupCount > MAX_STARTUP_COUNT) {
                    showDatabaseErrorDialog();
                } else {
                    new CreateDatabases(context, startupCount + 1).execute();
                }
            }
        }

        @Override
        protected void onCancelled() {
            super.onCancelled();

            if (isClosed()) {
                return;
            }

            if (startupCount > MAX_STARTUP_COUNT) {
                showDatabaseErrorDialog();
            } else {
                new CreateDatabases(context, startupCount + 1).execute();
            }
        }
    }

    /**
     * Class responsible for AsyncLoad of the DB information
     *
     * @author Zdravko Nestorov
     * @version 1.0
     */
    @SuppressLint("StaticFieldLeak")
    public class LoadStartingData extends AsyncTask<Void, Void, Void> {

        private final FragmentActivity context;
        private final int startupCount;

        public LoadStartingData(FragmentActivity context, int startupCount) {
            this.context = context;
            this.startupCount = startupCount;
        }

        @Override
        protected Void doInBackground(Void... params) {

            GlobalEntity globalContext = ActivityUtils.getGlobalContext(context);

            // The droidtrans info is loaded from the current database when its screen is opened
            DroidTransLoadInfo.clearInstance();

            if (globalContext.isHasToRestart()) {
                globalContext.setHasToRestart(false);

                // Reset all vehicles from the Database, so use them lately
                ScheduleLoadVehicles.resetInstance(context);

            } else {
                // Load all vehicles from the Database, so use them lately
                ScheduleLoadVehicles.getInstance(context);
            }

            // If DroidTrans is the home screen, it is opened next, so load its info
            // here and check it
            boolean isDroidTransReady = NavDrawerHomeScreenPreferences
                    .getUserHomeScreenChoice(context) != 2
                    || DroidTransLoadInfo.getInstance(context) != null;

            /*
             * Workaround used to prevent a GooglePlay exception to be thrown
             * (the problem is that the instance of the Singleton is not created
             * on first application startup)
             *
             * android.database.sqlite.SQLiteException: unable to close due to
             * unfinalised statements
             */
            if (!ScheduleLoadVehicles.isInstanceCreated() || !isDroidTransReady) {
                cancel(true);
            }

            return null;
        }

        @Override
        protected void onPostExecute(Void result) {

            if (isClosed()) {
                return;
            }

            if (isReadyForHomeScreen()) {
                startHomeScreen();
            }
        }

        @Override
        protected void onCancelled() {
            super.onCancelled();

            if (isClosed()) {
                return;
            }

            if (startupCount > MAX_STARTUP_COUNT) {
                showDatabaseErrorDialog();
            } else {
                new LoadStartingData(context, startupCount + 1).execute();
            }
        }
    }

    private void initApplicationHssContext() {
        try {
            if (globalContext == null) {
                globalContext = ActivityUtils.getGlobalContext(this);
            }
            globalContext.setHssContext(this);
        } catch (Exception e) {
            // nothing to be done here
        }
    }
}