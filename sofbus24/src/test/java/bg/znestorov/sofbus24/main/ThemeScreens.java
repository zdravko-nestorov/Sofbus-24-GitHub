package bg.znestorov.sofbus24.main;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager.widget.ViewPager;

import com.google.android.gms.maps.model.LatLng;
import com.nostra13.universalimageloader.core.ImageLoader;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import bg.znestorov.sofbus24.about.UpdateApplicationDialog;
import bg.znestorov.sofbus24.about.UpdateDatabaseDialog;
import bg.znestorov.sofbus24.about.UpdateInformationDialog;
import bg.znestorov.sofbus24.backup.ChooseBackupDialog;
import bg.znestorov.sofbus24.closest.stations.map.LocationSourceDialog;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.edit.tabs.EditTabsNotSavedDialog;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.PositionTypeEnum;
import bg.znestorov.sofbus24.entity.PublicTransportStationEntity;
import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.entity.SortTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.favorites.FavouritesDeleteAllDialog;
import bg.znestorov.sofbus24.favorites.FavouritesInfoDialog;
import bg.znestorov.sofbus24.favorites.FavouritesOrderDialog;
import bg.znestorov.sofbus24.favorites.FavouritesRemoveDialog;
import bg.znestorov.sofbus24.favorites.FavouritesRenameDialog;
import bg.znestorov.sofbus24.favorites.FavouritesSortDialog;
import bg.znestorov.sofbus24.favorites.FavouritesSortTypeDialog;
import bg.znestorov.sofbus24.gcm.GcmInfoDialog;
import bg.znestorov.sofbus24.gcm.GcmRateDialog;
import bg.znestorov.sofbus24.history.HistoryDeleteAllDialog;
import bg.znestorov.sofbus24.history.HistoryEntity;
import bg.znestorov.sofbus24.history.HistoryOfSearches;
import bg.znestorov.sofbus24.home.screen.Sofbus24DatabaseErrorDialog;
import bg.znestorov.sofbus24.preferences.PreferencesFragment;
import bg.znestorov.sofbus24.preferences.ResetSettingsDialog;
import bg.znestorov.sofbus24.publictransport.ChooseDirectionDialog;
import bg.znestorov.sofbus24.updates.check.ChooseUpdateDialog;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.utils.activity.GooglePlayServicesErrorDialog;
import bg.znestorov.sofbus24.utils.activity.GoogleStreetViewErrorDialog;
import bg.znestorov.sofbus24.virtualboards.VirtualBoardsFragment;
import bg.znestorov.sofbus24.widget.ArrivalsWidgetActivity;
import bg.znestorov.sofbus24.widget.ArrivalsWidgetStationActivity;

/**
 * All screens and dialogs of the application, always with the same data. It uses nothing from the
 * unit tests, so the same screens can be opened on a device too.
 */
public final class ThemeScreens {

    private static final String NOT_FOUND = "няма такава";
    private static final LatLng LOCATION = new LatLng(42.69, 23.34);

    /**
     * One screen: how to open it and what to do after that, step by step
     */
    public static final class Screen {

        public final String name;
        public final Class<? extends Activity> activity;
        public final List<Consumer<Activity>> steps;
        private final Intent extras;

        private Screen(String name, Class<? extends Activity> activity, Intent extras, List<Consumer<Activity>> steps) {
            this.name = name;
            this.activity = activity;
            this.extras = extras;
            this.steps = steps;
        }

        /**
         * Get the intent and set the state that the screen needs
         */
        public Intent open(Context context) {
            // The start screen asks for the home screen only if it is not chosen yet
            context.getSharedPreferences("home_screen", Context.MODE_PRIVATE).edit()
                    .putInt("user_choice", activity == HomeScreenSelect.class ? -1 : 0).commit();
            String tabs = extras.getStringExtra(Constants.PREFERENCE_KEY_TABS_TYPE);
            PreferenceManager.getDefaultSharedPreferences(context).edit().putString(Constants.PREFERENCE_KEY_TABS_TYPE,
                    tabs == null ? Constants.PREFERENCE_DEFAULT_VALUE_TABS_TYPE : tabs).commit();
            return new Intent(extras).setClass(context, activity);
        }
    }

    private final List<Screen> screens = new ArrayList<>();

    private ThemeScreens() {
    }

    /**
     * Save the theme, the favourites and the history
     *
     * @param theme "Light", "Dark" or "Amoled"
     */
    public static void prepare(Activity activity, String theme) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit().clear()
                .putString(Constants.PREFERENCE_KEY_APP_THEME, "sofbusTheme" + theme)
                .putBoolean(Constants.PREFERENCE_KEY_AUTOMATIC_UPDATE, false)
                .putBoolean(Constants.PREFERENCE_KEY_VEHICLE_EXTRAS, true).commit();
        Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(activity);

        // Do not download the pictures
        if (!ImageLoader.getInstance().isInited()) {
            ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        }
        ImageLoader.getInstance().denyNetworkDownloads(true);

        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        favourites.deleteAllStations();
        for (StationEntity station : createStations(VehicleTypeEnum.BTT, 3)) {
            station.setDateAdded("01.12.2026, 10:00");
            station.setDateLastAccess("28.12.2026, 11:30");
            station.setUsageCount(7);
            favourites.createStation(station);
        }
        favourites.close();

        clearHistory(activity);
        VehicleTypeEnum[] types = {VehicleTypeEnum.BTT, VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.TRAM, VehicleTypeEnum.METRO1};
        for (int i = 0; i < types.length; i++) {
            HistoryOfSearches.getInstance(activity).putHistoryEntityInPreferences(activity, i + 1,
                    new HistoryEntity("ПЛ. ОРЛОВ МОСТ (" + (i + 1) + ")", "28.12.2026, 12:00:0" + (9 - i), types[i]));
        }
    }

    private static void clearHistory(Activity activity) {
        try {
            Field instance = HistoryOfSearches.class.getDeclaredField("instance");
            instance.setAccessible(true);
            instance.set(null, null);
            HistoryOfSearches.getInstance(activity).clearHistoryOfSearches();
            instance.set(null, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @param isPhone if the screens are for a phone, on a tablet some of them are dialogs
     */
    public static List<Screen> create(boolean isPhone) {
        ThemeScreens list = new ThemeScreens();
        list.addHomeScreens();
        list.addLists(isPhone);
        list.addMaps();
        list.addSettings(isPhone);
        list.addDialogs(isPhone);
        // It deletes the history, so it is the last one
        list.add("history-empty", isPhone ? History.class : HistoryDialog.class, activity -> {
            clearHistory(activity);
            ((History) activity).setListAdapter(null);
        });
        return list.screens;
    }

    private void addHomeScreens() {
        add("start-choice", HomeScreenSelect.class,
                activity -> ((RadioButton) activity.findViewById(R.id.sofbus24_home_screen_standard)).setChecked(true));
        add("start-loading", HomeScreenSelect.class, activity -> {
            activity.findViewById(R.id.sofbus24_home_screen).setVisibility(View.GONE);
            activity.findViewById(R.id.sofbus24_loading).setVisibility(View.VISIBLE);
        });

        add("main-text-tabs", Sofbus24.class, new Intent().putExtra(Constants.PREFERENCE_KEY_TABS_TYPE,
                Constants.PREFERENCE_DEFAULT_VALUE_TABS_TYPE_TITLE));
        add("main-icon-and-text-tabs", Sofbus24.class,
                new Intent().putExtra(Constants.PREFERENCE_KEY_TABS_TYPE, "tabsTypeIconTitle"));
        add("main-favourites", Sofbus24.class, activity -> chooseTab(activity, 0));
        add("main-favourites-empty", Sofbus24.class, activity -> chooseTab(activity, 0),
                activity -> search(activity, R.id.favourites_search, NOT_FOUND));
        add("main-favourites-menu", Sofbus24.class,
                activity -> activity.findViewById(R.id.favourites_item_settings).performClick());
        add("main-search", Sofbus24.class, activity -> chooseTab(activity, 1));
        add("main-search-found", Sofbus24.class, activity -> chooseTab(activity, 1),
                activity -> showFound(activity, createStations(VehicleTypeEnum.BTT, 4)));
        add("main-search-empty", Sofbus24.class, activity -> chooseTab(activity, 1),
                activity -> showFound(activity, new ArrayList<>()));
        add("main-schedule", Sofbus24.class, activity -> chooseTab(activity, 2));
        add("main-schedule-trolley", Sofbus24.class, activity -> chooseTab(activity, 2),
                activity -> activity.findViewById(R.id.schedule_trolley_tab).performClick());
        add("main-schedule-tram", Sofbus24.class, activity -> chooseTab(activity, 2),
                activity -> activity.findViewById(R.id.schedule_tram_tab).performClick());
        add("main-schedule-metro", Sofbus24.class, activity -> chooseTab(activity, 2),
                activity -> activity.findViewById(R.id.schedule_metro_tab).performClick());
        add("main-schedule-empty", Sofbus24.class, activity -> chooseTab(activity, 2),
                activity -> search(activity, R.id.schedule_vehicle_search, NOT_FOUND));

        add("main-drawer", Sofbus24.class, ThemeScreens::openDrawer);
        add("main-more", Sofbus24.class, activity -> openMenu(activity, R.id.action_more));
    }

    private void addLists(boolean isPhone) {
        add("favourites", isPhone ? Favourites.class : FavouritesDialog.class);
        add("favourites-empty", isPhone ? Favourites.class : FavouritesDialog.class,
                activity -> search(activity, R.id.favourites_search, NOT_FOUND));
        // The arrivals below add the current time to the history
        add("history", isPhone ? History.class : HistoryDialog.class);
        addDialog("history-delete-all", isPhone ? History.class : HistoryDialog.class, HistoryDeleteAllDialog::newInstance);

        Intent location = new Intent().putExtra(Constants.BUNDLE_CLOSEST_STATIONS_LIST, LOCATION);
        Class<? extends Activity> closest = isPhone ? ClosestStationsList.class : ClosestStationsListDialog.class;
        add("closest-stations", closest, location);
        add("closest-stations-empty", closest, location,
                activity -> search(activity, R.id.cs_list_search, NOT_FOUND));

        Class<? extends Activity> arrivals = isPhone ? VirtualBoardsTime.class : VirtualBoardsTimeDialog.class;
        add("arrivals", arrivals, createArrivals("94", "280", "8"));
        add("arrivals-empty", arrivals, createArrivals());
        add("arrivals-widget", ArrivalsWidgetStationActivity.class, createArrivals("94", "280", "8"));

        Intent line = new Intent().putExtra(Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE,
                createDirections(VehicleTypeEnum.BUS));
        Class<? extends Activity> stops = isPhone ? PublicTransport.class : PublicTransportDialog.class;
        add("line-stops", stops, line);
        add("line-stops-empty", stops, line, activity -> search(activity, R.id.pt_search, NOT_FOUND));

        RouteChangesEntity change = new RouteChangesEntity("Автобус 94", "01.12.2026",
                "Автобусна линия <b>94</b> се движи по друг маршрут.", VehicleTypeEnum.BUS);
        Class<? extends Activity> changes = isPhone ? RouteChanges.class : RouteChangesDialog.class;
        add("route-changes", changes, new Intent().putExtra(RouteChanges.BUNDLE_ROUTE_CHANGES_NEWS_LIST,
                new ArrayList<>(Arrays.asList(change, change))), ThemeScreens::setTime);
        add("route-changes-empty", changes, new Intent().putExtra(RouteChanges.BUNDLE_ROUTE_CHANGES_NEWS_LIST,
                new ArrayList<RouteChangesEntity>()), ThemeScreens::setTime);
        add("route-change", RouteChangesNews.class,
                new Intent().putExtra(RouteChangesNews.BUNDLE_ROUTE_CHANGES_NEWS, change));

        Intent vehicle = new Intent().putExtra(DroidTrans.BUNDLE_IS_DROID_TRANS_HOME_SCREEN, true)
                .putExtra(Constants.BUNDLE_DROID_TRANS, LOCATION);
        add("vehicles", DroidTrans.class, vehicle);
        add("vehicles-drawer", DroidTrans.class, vehicle, ThemeScreens::openDrawer);
        // It is not the first screen, so there is nothing in the drawer, but it can be pulled out
        Intent otherVehicle = new Intent().putExtra(Constants.BUNDLE_DROID_TRANS, LOCATION);
        add("vehicles-empty-drawer", isPhone ? DroidTrans.class : DroidTransDialog.class, otherVehicle,
                ThemeScreens::openDrawer);
        if (!isPhone) {
            add("vehicles-dialog", DroidTransDialog.class, otherVehicle);
        }
    }

    /**
     * There is no map in the tests, only the views around it
     */
    private void addMaps() {
        Intent home = new Intent().putExtra(ClosestStationsMap.BUNDLE_IS_CS_MAP_HOME_SCREEN, true);
        add("map", ClosestStationsMap.class, home);
        add("map-drawer", ClosestStationsMap.class, home, ThemeScreens::openDrawer);
        add("map-empty-drawer", ClosestStationsMap.class, ThemeScreens::openDrawer);
        add("map-station", StationMap.class, new Intent().putExtra(Constants.BUNDLE_STATION_MAP,
                new PublicTransportStationEntity(createStations(VehicleTypeEnum.BUS, 1).get(0))));
        add("map-route", StationRouteMap.class, new Intent().putExtra(Constants.BUNDLE_STATION_ROUTE_MAP,
                createDirections(VehicleTypeEnum.BUS)));
        add("map-route-metro", StationRouteMap.class, new Intent().putExtra(Constants.BUNDLE_STATION_ROUTE_MAP,
                        createDirections(VehicleTypeEnum.METRO1)),
                activity -> activity.findViewById(R.id.station_route_lines).setVisibility(View.VISIBLE));
    }

    private void addSettings(boolean isPhone) {
        Class<? extends Activity> settings = isPhone ? Preferences.class : PreferencesDialog.class;
        add("settings", settings);
        add("settings-theme", settings, activity -> openSetting(activity, Constants.PREFERENCE_KEY_APP_THEME));
        add("tabs", isPhone ? EditTabs.class : EditTabsDialog.class);
        add("about", isPhone ? About.class : AboutDialog.class);
        add("web-page-error", WebPage.class, new Intent().putExtra(WebPage.BUNDLE_VEHICLE,
                new VehicleEntity("M1", VehicleTypeEnum.METRO1, "")), ThemeScreens::setTime, activity -> {
            activity.findViewById(R.id.web_page).setVisibility(View.GONE);
            activity.findViewById(R.id.web_page_loading).setVisibility(View.GONE);
            activity.findViewById(R.id.web_page_error).setVisibility(View.VISIBLE);
        });

        Intent widget = new Intent().putExtra("appWidgetId", 77);
        add("widget-settings", ArrivalsWidgetActivity.class, widget);
        add("widget-settings-station", ArrivalsWidgetActivity.class, widget, activity -> {
            AbsListView stations = activity.findViewById(R.id.arrivals_widget_setup_stations);
            stations.performItemClick(null, 0, 0);
        });
    }

    private void addDialogs(boolean isPhone) {
        StationEntity station = createStations(VehicleTypeEnum.BTT, 1).get(0);
        station.setDateAdded("01.12.2026, 10:00");
        station.setDateLastAccess("28.12.2026, 11:30");

        addDialog("location", LocationSourceDialog::new);
        addDialog("update-database", () -> UpdateDatabaseDialog.newInstance(new ConfigEntity()));
        addDialog("update-application", () -> UpdateApplicationDialog.newInstance("Има нова версия"));
        addDialog("update-information", () -> UpdateInformationDialog.newInstance("Няма нова версия"));
        addDialog("restart-after-update", bg.znestorov.sofbus24.about.RestartApplicationDialog::newInstance);
        addDialog("choose-update", ChooseUpdateDialog::newInstance);
        addDialog("choose-direction", () -> ChooseDirectionDialog.newInstance(createDirections(VehicleTypeEnum.BUS)));
        addDialog("tabs-not-saved", EditTabsNotSavedDialog::new);
        addDialog("favourites-delete-all", FavouritesDeleteAllDialog::newInstance);
        addDialog("favourites-remove", () -> FavouritesRemoveDialog.newInstance(station));
        addDialog("favourites-rename", () -> FavouritesRenameDialog.newInstance(station));
        addDialog("favourites-info", () -> FavouritesInfoDialog.newInstance(station));
        addDialog("favourites-order", () -> FavouritesOrderDialog.newInstance(station, PositionTypeEnum.MEDIUM));
        addDialog("favourites-sort", FavouritesSortDialog::newInstance);
        addDialog("favourites-sort-type", () -> FavouritesSortTypeDialog.newInstance(SortTypeEnum.ALPHABETICAL));
        addDialog("rate", GcmRateDialog::newInstance);
        addDialog("news", () -> GcmInfoDialog.newInstance("Съобщение"));
        addDialog("no-services", () -> GooglePlayServicesErrorDialog.newInstance("Няма карта"));
        addDialog("no-street-view", GoogleStreetViewErrorDialog::new);
        add("dialog-progress", Sofbus24.class, activity -> {
            ProgressDialog dialog = new ProgressDialog(activity);
            dialog.setMessage("Зареждане…");
            dialog.show();
        });

        // These need their own screen
        Class<? extends Activity> settings = isPhone ? Preferences.class : PreferencesDialog.class;
        addDialog("database-error", HomeScreenSelect.class, Sofbus24DatabaseErrorDialog::newInstance);
        addDialog("reset-settings", settings, ResetSettingsDialog::newInstance);
        addDialog("restart-after-settings", settings,
                () -> bg.znestorov.sofbus24.preferences.RestartApplicationDialog.newInstance(true));
        addDialog("choose-backup", Sofbus24.class, ChooseBackupDialog::newInstance);
    }

    @SafeVarargs
    private final void add(String name, Class<? extends Activity> screen, Consumer<Activity>... steps) {
        add(name, screen, new Intent(), steps);
    }

    @SafeVarargs
    private final void add(String name, Class<? extends Activity> screen, Intent extras, Consumer<Activity>... steps) {
        screens.add(new Screen(name, screen, extras, Arrays.asList(steps)));
    }

    private void addDialog(String name, Supplier<DialogFragment> dialog) {
        addDialog(name, Sofbus24.class, dialog);
    }

    private void addDialog(String name, Class<? extends Activity> screen, Supplier<DialogFragment> dialog) {
        add("dialog-" + name, screen, activity ->
                dialog.get().show(((FragmentActivity) activity).getSupportFragmentManager(), "dialog"));
    }

    private static void chooseTab(Activity activity, int position) {
        ((ViewPager) activity.findViewById(R.id.sofbus24_pager)).setCurrentItem(position, false);
    }

    /**
     * Show the results of a search, as the site has given them
     */
    private static void showFound(Activity activity, ArrayList<StationEntity> stations) {
        for (Fragment tab : ((FragmentActivity) activity).getSupportFragmentManager()
                .findFragmentById(R.id.sofbus24_fragment).getChildFragmentManager().getFragments()) {
            if (tab instanceof VirtualBoardsFragment) {
                ((VirtualBoardsFragment) tab).setAdapterViaSearch(stations, null);
            }
        }
    }

    /**
     * Some screens show the current time under the title
     */
    private static void setTime(Activity activity) {
        activity.getActionBar().setSubtitle("29.12.2026, 12:00");
    }

    private static void openDrawer(Activity activity) {
        ((DrawerLayout) activity.findViewById(R.id.navigation_drawer_layout)).openDrawer(GravityCompat.START, false);
    }

    private static void openMenu(Activity activity, int itemId) {
        activity.getWindow().performPanelIdentifierAction(Window.FEATURE_OPTIONS_PANEL, itemId, 0);
    }

    private static void search(Activity activity, int viewId, String text) {
        ((EditText) activity.findViewById(viewId)).setText(text);
    }

    private static void openSetting(Activity activity, String key) {
        PreferenceScreen settings = ((PreferencesFragment) activity.getFragmentManager()
                .findFragmentById(android.R.id.content)).getPreferenceScreen();
        for (int i = 0; i < settings.getRootAdapter().getCount(); i++) {
            if (settings.getRootAdapter().getItem(i) == settings.findPreference(key)) {
                settings.onItemClick(null, null, i, 0);
                return;
            }
        }
        throw new IllegalStateException("No setting " + key);
    }

    private static ArrayList<StationEntity> createStations(VehicleTypeEnum type, int count) {
        String[] names = {"ПЛ. ОРЛОВ МОСТ", "НАРОДНО СЪБРАНИЕ", "СУ СВ. КЛИМЕНТ ОХРИДСКИ", "СТАДИОН ВАСИЛ ЛЕВСКИ"};
        String[] numbers = {"1287", "0682", "1050", "0268"};
        ArrayList<StationEntity> stations = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            stations.add(new StationEntity(numbers[i], numbers[i], names[i], "42.69", "23.34", type, ""));
        }
        return stations;
    }

    private static DirectionsEntity createDirections(VehicleTypeEnum type) {
        ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
        stations.add(createStations(type, 4));
        stations.add(createStations(type, 2));
        return new DirectionsEntity(new VehicleEntity("94", type, ""), 0,
                new ArrayList<>(Arrays.asList("СТУДЕНТСКИ ГРАД - ЦЕНТЪР", "ЦЕНТЪР - СТУДЕНТСКИ ГРАД")), stations);
    }

    private static Intent createArrivals(String... lines) {
        ArrayList<VehicleEntity> vehicles = new ArrayList<>();
        VehicleTypeEnum[] types = {VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY, VehicleTypeEnum.TRAM};
        for (int i = 0; i < lines.length; i++) {
            VehicleEntity vehicle = new VehicleEntity(lines[i], types[i % types.length], "ЦЕНТЪР - СТУДЕНТСКИ ГРАД");
            vehicle.setArrivalTimes(new ArrayList<>(Collections.singletonList("12:15")));
            ArrayList<Boolean> yes = new ArrayList<>(Collections.singletonList(true));
            vehicle.setHasAirConditioning(yes);
            vehicle.setIsWheelchairAccessible(yes);
            vehicle.setHasBicycleMount(yes);
            vehicle.setHasWifi(yes);
            vehicle.setIsDoubledecker(new ArrayList<>(Collections.singletonList(false)));
            vehicles.add(vehicle);
        }
        Date time = new GregorianCalendar(2026, Calendar.DECEMBER, 28, 12, 0).getTime();
        return new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION, new VirtualBoardsStationEntity(
                createStations(VehicleTypeEnum.BTT, 1).get(0), time, time, vehicles));
    }

    /**
     * Get the views that are loading something now
     */
    public static List<ProgressBar> findLoading(View view) {
        List<ProgressBar> loading = new ArrayList<>();
        if (view instanceof ProgressBar && ((ProgressBar) view).isIndeterminate() && view.isShown()) {
            loading.add((ProgressBar) view);
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                loading.addAll(findLoading(((ViewGroup) view).getChildAt(i)));
            }
        }
        return loading;
    }

    /**
     * Get all windows of the application, for example a screen and a dialog over it
     */
    @SuppressWarnings("unchecked")
    public static List<View> getWindows() {
        try {
            Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
            Field views = manager.getDeclaredField("mViews");
            views.setAccessible(true);
            return new ArrayList<>((List<View>) views.get(manager.getMethod("getInstance").invoke(null)));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Hide the cursor, because it blinks
     */
    public static void hideCursors(View view) {
        if (view instanceof TextView) {
            ((TextView) view).setCursorVisible(false);
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                hideCursors(((ViewGroup) view).getChildAt(i));
            }
        }
    }
}
