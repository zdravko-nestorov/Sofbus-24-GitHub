package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.location.LocationManager;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckedTextView;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.time.Duration;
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

    /**
     * The icons of the lines are black images, so on the black theme they have to be light
     */
    @Test
    public void iconsOfTheRouteChanges_areAsBrightAsInTheHistory() {
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        for (String density : TestSupport.DENSITIES) {
            double change = getContrastOfIcon("route-changes", density, R.id.route_changes_item_image);
            double history = getContrastOfIcon("history", density, R.id.history_item_favourite);
            System.out.printf("MEASURE icon %s route changes %.2f history %.2f%n", density, change, history);
            assertSeen(density, change);
            assertTrue(density + ": " + change + " is less than " + history, change > 0.9 * history);
        }
    }

    private double getContrastOfIcon(String screen, String density, int iconId) {
        View window = open(screen, density);
        // The rows are drawn a frame after they are loaded
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        return getContrast(window, window.findViewById(iconId));
    }

    /**
     * The action-bar favourite star has no bright white outline on black, both filled and empty
     */
    @Test
    public void favouriteStarInArrivals_hasNoWhiteOutlineOnBlack() {
        for (String density : TestSupport.DENSITIES) {
            View window = open("arrivals", density);
            View star = window.findViewById(R.id.action_vb_time_favourites);
            assertStarHasNoWhiteOutline(density + " full", window, star);

            star.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertStarHasNoWhiteOutline(density + " empty", window, star);
        }
    }

    /**
     * The bottom-right drop shadow behind the gold star in the empty favourites image disappears on
     * black while still darkening white
     */
    @Test
    public void emptyFavouritesPicture_hasNoLightShadowOnBlack() {
        for (String density : TestSupport.DENSITIES) {
            RuntimeEnvironment.setQualifiers("bg-w420dp-h800dp-normal-port-" + density);
            Drawable picture = application.getDrawable(R.drawable.ic_empty_fav_list);
            int width = picture.getIntrinsicWidth();
            int height = picture.getIntrinsicHeight();
            int left = (int) (width * 0.80);
            int right = (int) (width * 0.94);
            int top = (int) (height * 0.72);
            int bottom = (int) (height * 0.88);

            Bitmap onBlack = drawDrawable(picture, width, height, Color.BLACK);
            Bitmap onWhite = drawDrawable(picture, width, height, Color.WHITE);
            int maxGrayOnBlack = 0;
            int minGrayOnWhite = 255;
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) {
                    int pb = onBlack.getPixel(x, y);
                    int pw = onWhite.getPixel(x, y);
                    int rb = Color.red(pb), gb = Color.green(pb), bb = Color.blue(pb);
                    int rw = Color.red(pw), gw = Color.green(pw), bw = Color.blue(pw);
                    // Skip the gold star arm and inspect only neutral shadow pixels
                    if (Math.abs(rb - bb) <= 5 && Math.abs(rw - bw) <= 5 && rw < 250) {
                        maxGrayOnBlack = Math.max(maxGrayOnBlack, Math.max(rb, Math.max(gb, bb)));
                        minGrayOnWhite = Math.min(minGrayOnWhite, Math.min(rw, Math.min(gw, bw)));
                    }
                }
            }
            onBlack.recycle();
            onWhite.recycle();

            assertTrue(density + " gray smudge on black: " + maxGrayOnBlack, maxGrayOnBlack <= 10);
            assertTrue(density + " shadow lost on white: " + minGrayOnWhite, minGrayOnWhite <= 220);
        }
    }

    private static Bitmap drawDrawable(Drawable drawable, int width, int height, int background) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(background);
        drawable.setBounds(0, 0, width, height);
        drawable.draw(canvas);
        return bitmap;
    }

    private static void assertStarHasNoWhiteOutline(String label, View window, View star) {
        assertSeen(label, getContrast(window, star));
        Bitmap picture = Bitmap.createBitmap(window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
        window.draw(new Canvas(picture));
        Rect area = new Rect(0, 0, star.getWidth(), star.getHeight());
        ((ViewGroup) window).offsetDescendantRectToMyCoords(star, area);
        int whitePixels = 0;
        for (int y = area.top; y < area.bottom; y++) {
            for (int x = area.left; x < area.right; x++) {
                int pixel = picture.getPixel(x, y);
                if (Color.red(pixel) > 220 && Color.green(pixel) > 220 && Color.blue(pixel) > 220) {
                    whitePixels++;
                }
            }
        }
        picture.recycle();
        assertEquals(label + " white outline pixels", 0, whitePixels);
    }

    /**
     * A bright red is hard to read on black, so it is a softer one, and white is not at its brightest
     */
    @Test
    public void texts_areSoft() {
        // The history is loaded in the background, and nothing here asks the network
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        for (String screen : new String[]{"arrivals", "history", "about"}) {
            List<TextView> texts = new ArrayList<>();
            View window = open(screen, "xhdpi");
            // The rows of the history are drawn a frame after they are loaded
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            findTexts(window, texts);
            int reds = 0;
            for (TextView text : texts) {
                CharSequence content = text.getText();
                if (content instanceof Spanned) {
                    for (ForegroundColorSpan span : ((Spanned) content).getSpans(0, content.length(), ForegroundColorSpan.class)) {
                        int color = span.getForegroundColor();
                        if (Color.red(color) == 255) {
                            reds++;
                            double contrast = ColorUtils.calculateContrast(color, Color.BLACK);
                            assertTrue(screen + ": " + contrast, contrast >= 7);
                        }
                    }
                }
            }
            assertTrue(screen + " has no red text", reds > 0);
        }

        TextView name = open("main-schedule", "xhdpi").findViewById(R.id.schedule_item_vehicle_caption);
        assertEquals("#e6e6e6", String.format("#%06x", name.getCurrentTextColor() & 0xFFFFFF));
    }

    /**
     * On a tablet some screens are smaller windows over the home screen, that is black too
     */
    @Test
    public void windowsOnTablet_haveABorder() {
        RuntimeEnvironment.setQualifiers("bg-sw800dp-w800dp-h1280dp-xlarge-port-mdpi");
        application.setPhoneDevice(false);
        for (String theme : new String[]{"Amoled", "Dark"}) {
            ThemeScreens.prepare(TestSupport.createActivity(), theme);
            View window = Robolectric.buildActivity(PreferencesDialog.class).setup().get().getWindow().getDecorView();
            Bitmap picture = Bitmap.createBitmap(window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
            window.draw(new Canvas(picture));
            int middle = window.getHeight() / 2;
            boolean hasBorder = ColorUtils.calculateContrast(picture.getPixel(0, middle), picture.getPixel(3, middle)) > 1.5;
            assertEquals(theme, theme.equals("Amoled"), hasBorder);
            picture.recycle();
        }
    }

    private static void findTexts(View view, List<TextView> texts) {
        if (view instanceof TextView) {
            texts.add((TextView) view);
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                findTexts(((ViewGroup) view).getChildAt(i), texts);
            }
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
