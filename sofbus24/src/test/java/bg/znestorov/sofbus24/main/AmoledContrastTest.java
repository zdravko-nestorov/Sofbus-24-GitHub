package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.location.LocationManager;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckedTextView;
import android.widget.CompoundButton;

import androidx.core.graphics.ColorUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.permissions.AppPermissions;

/**
 * The small things on the black screens have to be seen. The contrast is measured on the drawn pixels
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AmoledContrastTest {

    private static final int[] LOCKED = {android.R.attr.state_window_focused};
    private static final int[] FREE = {android.R.attr.state_window_focused, android.R.attr.state_enabled};
    private static final int[][] TOUCHED = {
            {android.R.attr.state_window_focused, android.R.attr.state_enabled, android.R.attr.state_pressed},
            {android.R.attr.state_window_focused, android.R.attr.state_enabled, android.R.attr.state_focused}};
    private static final double MIN_CONTRAST = 3;

    private GlobalEntity application;

    @Before
    public void setUp() {
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setPhoneDevice(true);
        application.setServicesAvailable(true);
        shadowOf((Application) application).grantPermissions(AppPermissions.MAP.getPermissions());
        LocationManager locationManager = application.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);
        // The background tasks are not needed here, some of them ask the network
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
    }

    @Test
    public void checkBoxes_areSeenInEveryState() {
        checkChoices("tabs");
        checkChoices("settings");
    }

    @Test
    public void radioButtons_areSeenInEveryState() {
        checkChoices("settings-theme");
        checkChoices("start-choice");
    }

    @Test
    public void iconOfTheVehicles_isAsBrightAsTheNextOne() {
        for (String density : TestSupport.DENSITIES) {
            View window = open("main-favourites", density);
            double vehicles = getContrast(window, window.findViewById(R.id.action_droidtrans));
            double map = getContrast(window, window.findViewById(R.id.action_closest_stations_map));
            System.out.printf("MEASURE icon %s vehicles %.2f map %.2f%n", density, vehicles, map);
            assertTrue(density + ": " + vehicles + " is less than " + map, vehicles > 0.9 * map);
        }
    }

    private void checkChoices(String screen) {
        for (String density : TestSupport.DENSITIES) {
            View window = open(screen, density);
            List<View> choices = new ArrayList<>();
            findChoices(window, choices);
            assertFalse(screen, choices.isEmpty());

            // As they are on the screen
            for (View choice : choices) {
                assertSeen(screen + " " + density, getContrast(window, choice));
            }

            View choice = choices.get(0);
            for (boolean isChecked : new boolean[]{true, false}) {
                String name = screen + " " + density + (isChecked ? " checked" : " empty");
                double free = getContrast(window, choice, FREE, isChecked);
                double locked = getContrast(window, choice, LOCKED, isChecked);
                System.out.printf("MEASURE %s free %.2f locked %.2f%n", name, free, locked);
                assertSeen(name, free);
                assertSeen(name + " locked", locked);
                assertTrue(name + ": the locked one looks as the free one", free > 1.5 * locked);
                for (int[] state : TOUCHED) {
                    assertSeen(name + " touched", getContrast(window, choice, state, isChecked));
                }
            }
        }
    }

    private static void assertSeen(String name, double contrast) {
        assertTrue(name + ": " + contrast, contrast >= MIN_CONTRAST);
    }

    /**
     * Open a screen in the AMOLED theme and get its window, or the window of the dialog over it
     */
    private View open(String name, String density) {
        RuntimeEnvironment.setQualifiers("bg-w420dp-h800dp-normal-port-" + density);
        ThemeScreens.prepare(TestSupport.createActivity(), "Amoled");
        for (ThemeScreens.Screen screen : ThemeScreens.create(true)) {
            if (screen.name.equals(name)) {
                Activity activity = Robolectric.buildActivity(screen.activity, screen.open(application)).setup().get();
                for (Consumer<Activity> step : screen.steps) {
                    step.accept(activity);
                }
                shadowOf(Looper.getMainLooper()).idle();
                List<View> windows = ThemeScreens.getWindows();
                return windows.get(windows.size() - 1);
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static void findChoices(View view, List<View> choices) {
        if (view.isShown() && (view instanceof CompoundButton || view instanceof CheckedTextView)) {
            choices.add(view);
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                findChoices(((ViewGroup) view).getChildAt(i), choices);
            }
        }
    }

    private static Drawable getButton(View view) {
        return view instanceof CompoundButton ? ((CompoundButton) view).getButtonDrawable()
                : view instanceof CheckedTextView ? ((CheckedTextView) view).getCheckMarkDrawable() : null;
    }

    private static double getContrast(View window, View choice, int[] state, boolean isChecked) {
        int[] states = Arrays.copyOf(state, state.length + (isChecked ? 1 : 0));
        if (isChecked) {
            states[state.length] = android.R.attr.state_checked;
        }
        getButton(choice).setState(states);
        getButton(choice).jumpToCurrentState();
        return getContrast(window, choice);
    }

    /**
     * Get the contrast that at least a quarter of the drawn pixels have
     */
    private static double getContrast(View window, View view) {
        Bitmap picture = Bitmap.createBitmap(window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
        window.draw(new Canvas(picture));

        // A button gets its place when it is drawn
        Drawable button = getButton(view);
        Rect area = button == null ? new Rect(0, 0, view.getWidth(), view.getHeight()) : button.copyBounds();
        ((ViewGroup) window).offsetDescendantRectToMyCoords(view, area);
        int[] pixels = new int[area.width() * area.height()];
        picture.getPixels(pixels, 0, area.width(), area.left, area.top, area.width(), area.height());
        picture.recycle();

        int background = pixels[0];
        double[] contrasts = Arrays.stream(pixels).filter(pixel -> pixel != background)
                .mapToDouble(pixel -> ColorUtils.calculateContrast(pixel, background)).sorted().toArray();
        return contrasts.length == 0 ? 1 : contrasts[contrasts.length * 3 / 4];
    }
}
