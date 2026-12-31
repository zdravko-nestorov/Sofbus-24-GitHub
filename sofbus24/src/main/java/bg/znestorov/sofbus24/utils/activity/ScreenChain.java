package bg.znestorov.sofbus24.utils.activity;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import bg.znestorov.sofbus24.main.PublicTransport;
import bg.znestorov.sofbus24.main.StationMap;
import bg.znestorov.sofbus24.main.StationRouteMap;
import bg.znestorov.sofbus24.main.VirtualBoardsTime;
import bg.znestorov.sofbus24.main.WebPage;
import bg.znestorov.sofbus24.widget.ArrivalsWidgetStationActivity;

/**
 * The arrivals open a line, the line opens the arrivals of its stops, and so on without an end. Only the
 * last of these screens stay open, so a few steps back lead to the screen where the user started. That
 * screen is never closed here.
 */
public class ScreenChain implements Application.ActivityLifecycleCallbacks {

    // So many screens stay open over the first one. CHAIN in the emulator checks (lines.py) is the same number
    static final int MAX_SCREENS = 5;
    private static final String SCREEN_ID = "SCREEN CHAIN ID";

    // The open screens by their id, the oldest one is first
    private final Map<String, Activity> screens = new LinkedHashMap<>();

    /**
     * A new screen closes the oldest one. After a rotation the screen takes its old place. After Android has
     * stopped the application, the screens that it creates again are not counted: the ones under them are
     * not known here, and a longer way back is better than a wrong one
     */
    @Override
    public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
        if (!isInChain(activity)) {
            return;
        }

        if (savedInstanceState == null) {
            screens.put(UUID.randomUUID().toString(), activity);
            closeOldest(activity.getTaskId());
        } else if (screens.containsKey(savedInstanceState.getString(SCREEN_ID))) {
            screens.put(savedInstanceState.getString(SCREEN_ID), activity);
        }
    }

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
        for (Map.Entry<String, Activity> screen : screens.entrySet()) {
            if (screen.getValue() == activity) {
                outState.putString(SCREEN_ID, screen.getKey());
            }
        }
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
        if (activity.isFinishing() || !activity.isChangingConfigurations()) {
            screens.values().remove(activity);
        }
    }

    @Override
    public void onActivityStarted(Activity activity) {
    }

    @Override
    public void onActivityResumed(Activity activity) {
    }

    @Override
    public void onActivityPaused(Activity activity) {
    }

    @Override
    public void onActivityStopped(Activity activity) {
    }

    /**
     * The arrivals from the widget are a first screen
     */
    private static boolean isInChain(Activity activity) {
        return activity instanceof VirtualBoardsTime && !(activity instanceof ArrivalsWidgetStationActivity)
                || activity instanceof PublicTransport || activity instanceof StationRouteMap
                || activity instanceof StationMap || activity instanceof WebPage;
    }

    /**
     * Close the oldest screen when there are too many. The application can be open in two windows, and each
     * of them has its own screens
     */
    private void closeOldest(int taskId) {
        Activity oldest = null;
        int count = 0;
        for (Activity screen : screens.values()) {
            if (!screen.isFinishing() && screen.getTaskId() == taskId) {
                oldest = oldest == null ? screen : oldest;
                count++;
            }
        }
        if (count > MAX_SCREENS) {
            oldest.finish();
        }
    }
}
