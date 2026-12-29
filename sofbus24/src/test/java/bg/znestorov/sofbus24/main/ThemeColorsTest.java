package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.location.LocationManager;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.permissions.AppPermissions;

import kankan.wheel.widget.WheelView;

/**
 * Opens every screen, dialog and layout in all themes. Normally it only checks that
 * they can be opened, on a phone. It can also compare all colors and pictures of two versions of the
 * application, on phones and on tablets:
 * <pre>
 * rm -r sofbus24/src/main sofbus24/build/theme-colors; git checkout OLD -- sofbus24/src/main
 * THEME_COLORS=before ./gradlew :sofbus24:testDebugUnitTest --tests '*ThemeColorsTest' --rerun
 * rm -r sofbus24/src/main; git checkout NEW -- sofbus24/src/main
 * THEME_COLORS=after ./gradlew :sofbus24:testDebugUnitTest --tests '*ThemeColorsTest' --rerun
 * </pre>
 * The second run fails if there is a difference. The colors and the pictures are in "build/theme-colors".
 */
@RunWith(ParameterizedRobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ThemeColorsTest {

    private static final String RUN = System.getenv("THEME_COLORS");
    private static final String BEFORE = "before";
    private static final File ROOT = new File("build/theme-colors");

    // The names in the settings (without "sofbusTheme") and in the styles (without "AppTheme")
    private static final List<String> THEMES = Arrays.asList("Light", "Dark", "Amoled");

    private static final String PHONE = "phone";
    private static final Map<String, String> DEVICES = new LinkedHashMap<>();

    static {
        DEVICES.put(PHONE, "bg-w420dp-h800dp-normal-port-xhdpi");
        DEVICES.put("phone-land", "bg-w800dp-h420dp-normal-land-xhdpi");
        DEVICES.put("small-phone", "bg-w320dp-h426dp-small-port-mdpi");
        DEVICES.put("tablet-7", "bg-sw600dp-w600dp-h960dp-large-port-mdpi");
        DEVICES.put("tablet-7-land", "bg-sw600dp-w960dp-h600dp-large-land-mdpi");
        DEVICES.put("tablet-10", "bg-sw800dp-w800dp-h1280dp-xlarge-port-mdpi");
        DEVICES.put("tablet-10-land", "bg-sw800dp-w1280dp-h800dp-xlarge-land-mdpi");
    }

    private static final int[][] STATES = {
            {}, {android.R.attr.state_enabled}, {android.R.attr.state_enabled, android.R.attr.state_pressed},
            {android.R.attr.state_enabled, android.R.attr.state_selected},
            {android.R.attr.state_enabled, android.R.attr.state_focused},
            {android.R.attr.state_enabled, android.R.attr.state_checked},
            {android.R.attr.state_enabled, android.R.attr.state_activated}};
    private static final String[] PROXY = {"http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort"};
    private static final int PICTURE_SIZE = 32;
    // A vector keeps its biggest picture and makes the smaller ones from it, so this is the biggest one
    private static final int VECTOR_SIZE = 256;
    private static final int COLORS_COUNT = 24;
    private static final int LOAD_LIMIT_MS = 2000;

    private final String theme;
    private final String device;
    private final Map<String, String> results = new TreeMap<>();
    private final Map<String, String> oldProxy = new LinkedHashMap<>();

    private GlobalEntity application;
    private boolean isPhone;

    public ThemeColorsTest(String theme, String device) {
        this.theme = theme;
        this.device = device;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, {1}")
    public static Collection<Object[]> parameters() {
        List<Object[]> parameters = new ArrayList<>();
        String chosenDevices = System.getenv("THEME_COLORS_DEVICES");
        String chosenThemes = System.getenv("THEME_COLORS_THEMES");
        Collection<String> devices = RUN == null ? Collections.singleton(PHONE)
                : chosenDevices == null ? DEVICES.keySet() : Arrays.asList(chosenDevices.split(" "));
        for (String device : devices) {
            for (String theme : chosenThemes == null ? THEMES : Arrays.asList(chosenThemes.split(" "))) {
                parameters.add(new Object[]{theme, device});
            }
        }
        return parameters;
    }

    @Before
    public void setUp() {
        RuntimeEnvironment.setQualifiers(DEVICES.get(device));
        application = (GlobalEntity) RuntimeEnvironment.getApplication();
        isPhone = application.getResources().getBoolean(R.bool.isPhone);
        application.setPhoneDevice(isPhone);
        application.setLargeTablet(application.getResources().getBoolean(R.bool.isLargeTablet));
        application.setServicesAvailable(true);

        shadowOf((Application) application).grantPermissions(AppPermissions.MAP.getPermissions());
        LocationManager locationManager = application.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        // The background tasks run at once and without a network, because there is no such proxy
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        for (String property : PROXY) {
            oldProxy.put(property, System.setProperty(property, property.endsWith("Port") ? "1" : "localhost"));
        }
    }

    @After
    public void tearDown() {
        for (Map.Entry<String, String> property : oldProxy.entrySet()) {
            if (property.getValue() == null) {
                System.clearProperty(property.getKey());
            } else {
                System.setProperty(property.getKey(), property.getValue());
            }
        }
    }

    @Test
    public void screens() throws Exception {
        ThemeScreens.prepare(TestSupport.createActivity(), theme);
        for (ThemeScreens.Screen screen : ThemeScreens.create(isPhone)) {
            ActivityController<? extends Activity> controller = null;
            // The menus of the previous screens may be still there
            List<View> oldWindows = ThemeScreens.getWindows();
            try {
                controller = Robolectric.buildActivity(screen.activity, screen.open(application)).setup();
                waitForLoading(oldWindows);
                for (Consumer<Activity> step : screen.steps) {
                    step.accept(controller.get());
                    waitForLoading(oldWindows);
                }
                results.put(screen.name, RUN == null ? "" : describeWindows(screen.name, oldWindows));
            } catch (Throwable e) {
                results.put(screen.name, getError(e));
            } finally {
                close(controller);
            }
        }
        finish("screens");
    }

    /**
     * Every file with a layout or a picture, also these that are not on the screens above
     */
    @Test
    public void files() throws Exception {
        for (File folder : new File("src/main/res").listFiles()) {
            String type = folder.getName().split("-")[0];
            if (!(type.equals("layout") || type.equals("drawable")) || !isForDevice(folder.getName())) {
                continue;
            }
            for (File file : folder.listFiles((directory, name) -> name.endsWith(".xml"))) {
                String name = file.getName().replace(".xml", "");
                results.put(folder.getName() + "/" + name, describeFile(type, name));
            }
        }
        finish("files");
    }

    /**
     * A theme without some attribute would show nothing in its place
     */
    @Test
    public void attributes() throws Exception {
        Resources.Theme style = application.getResources().newTheme();
        style.applyStyle(getStyle(), true);
        List<String> missing = new ArrayList<>();
        for (Class<?> type : R.class.getClasses()) {
            // The older versions have no attributes
            for (Field attribute : type.getSimpleName().equals("attr") ? type.getFields() : new Field[0]) {
                if (attribute.getName().startsWith("appTheme")
                        && !style.resolveAttribute(attribute.getInt(null), new TypedValue(), false)) {
                    missing.add(attribute.getName());
                }
            }
        }
        assertEquals(Collections.emptyList(), missing);
    }

    private int getStyle() {
        return application.getResources().getIdentifier("AppTheme" + theme, "style", application.getPackageName());
    }

    /**
     * Check if the device uses the files in this folder
     */
    private boolean isForDevice(String folder) {
        String qualifiers = folder.substring(folder.indexOf('-') + 1);
        switch (qualifiers) {
            case "layout":
            case "drawable":
            case "v12":
                return device.equals(PHONE);
            case "land":
                return device.equals("phone-land");
            case "small":
                return device.equals("small-phone");
            default:
                return qualifiers.replace("sw600dp", "tablet-7").replace("sw800dp", "tablet-10").equals(device);
        }
    }

    private String describeFile(String type, String name) {
        ActivityController<FragmentActivity> controller = null;
        try {
            controller = Robolectric.buildActivity(FragmentActivity.class);
            FragmentActivity activity = controller.get();
            activity.setTheme(getStyle());
            controller.create();

            int id = activity.getResources().getIdentifier(name, type, activity.getPackageName());
            if (type.equals("drawable")) {
                return describe(activity.getDrawable(id)) + "\n";
            }
            FrameLayout parent = new FrameLayout(activity);
            activity.getLayoutInflater().inflate(id, parent, true);
            StringBuilder text = new StringBuilder();
            describe(parent, "", text);
            return text.toString();
        } catch (Throwable e) {
            return getError(e);
        } finally {
            close(controller);
        }
    }

    private static void close(ActivityController<? extends Activity> controller) {
        if (controller != null) {
            try {
                controller.pause().stop().destroy();
            } catch (Throwable e) {
                // It is not started
            }
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    /**
     * Save the results or compare them with the older ones
     */
    private void finish(String name) throws IOException {
        List<String> errors = new ArrayList<>();
        for (Map.Entry<String, String> result : results.entrySet()) {
            if (result.getValue().startsWith("ERROR")) {
                errors.add(result.getKey() + ": " + result.getValue());
            }
        }
        assertTrue("Nothing is opened", results.size() > errors.size());

        if (RUN != null) {
            StringBuilder text = new StringBuilder();
            for (Map.Entry<String, String> result : results.entrySet()) {
                text.append("== ").append(result.getKey()).append('\n').append(result.getValue());
            }
            File file = getFile(RUN, name + ".txt");
            Files.write(file.toPath(), text.toString().getBytes(StandardCharsets.UTF_8));

            File oldFile = getFile(BEFORE, name + ".txt");
            if (!RUN.equals(BEFORE)) {
                assertTrue("There is nothing to compare with", oldFile.exists());
                assertEquals("There are differences", "", compare(
                        new String(Files.readAllBytes(oldFile.toPath()), StandardCharsets.UTF_8), text.toString()));
            }
        }
        assertEquals(Collections.emptyList(), errors);
    }

    private static String compare(String oldText, String newText) {
        Map<String, String> oldScreens = split(oldText);
        Map<String, String> newScreens = split(newText);
        TreeSet<String> names = new TreeSet<>(oldScreens.keySet());
        names.addAll(newScreens.keySet());
        StringBuilder differences = new StringBuilder();
        for (String name : names) {
            String[] oldLines = oldScreens.getOrDefault(name, "").split("\n");
            String[] newLines = newScreens.getOrDefault(name, "").split("\n");
            for (int i = 0; i < Math.max(oldLines.length, newLines.length); i++) {
                String oldLine = i < oldLines.length ? oldLines[i] : "nothing";
                String newLine = i < newLines.length ? newLines[i] : "nothing";
                if (!oldLine.equals(newLine)) {
                    differences.append(name).append("\n- ").append(oldLine).append("\n+ ").append(newLine).append('\n');
                }
            }
        }
        return differences.toString();
    }

    private static Map<String, String> split(String text) {
        Map<String, String> screens = new LinkedHashMap<>();
        for (String screen : text.split("(?m)^== ")) {
            String[] nameAndText = screen.split("\n", 2);
            screens.put(nameAndText[0], nameAndText.length > 1 ? nameAndText[1] : "");
        }
        return screens;
    }

    private File getFile(String run, String name) {
        File file = new File(ROOT, run + "/" + device + "-" + theme.toLowerCase() + "/" + name);
        file.getParentFile().mkdirs();
        return file;
    }

    private static String getError(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return "ERROR " + cause + " at " + (cause.getStackTrace().length == 0 ? "" : cause.getStackTrace()[0]) + "\n";
    }

    /**
     * Some lists and pictures are loaded in the background
     */
    private static void waitForLoading(List<View> oldWindows) throws InterruptedException {
        shadowOf(Looper.getMainLooper()).idle();
        for (int i = 0; i < LOAD_LIMIT_MS / 20; i++) {
            boolean isLoading = false;
            for (View window : getWindows(oldWindows)) {
                isLoading |= !ThemeScreens.findLoading(window).isEmpty();
            }
            if (!isLoading && i > 2) {
                return;
            }
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static List<View> getWindows(List<View> oldWindows) {
        List<View> windows = ThemeScreens.getWindows();
        windows.removeAll(oldWindows);
        return windows;
    }

    private String describeWindows(String name, List<View> oldWindows) throws IOException {
        StringBuilder text = new StringBuilder();
        List<View> windows = getWindows(oldWindows);
        for (int i = 0; i < windows.size(); i++) {
            View window = windows.get(i);
            ThemeScreens.hideCursors(window);
            for (ProgressBar loading : ThemeScreens.findLoading(window)) {
                loading.setVisibility(View.INVISIBLE);
            }
            describe(window, "", text);

            if (window.getWidth() > 0 && window.getHeight() > 0) {
                Bitmap picture = Bitmap.createBitmap(window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
                window.draw(new Canvas(picture));
                text.append("picture ").append(picture.getWidth()).append('x').append(picture.getHeight())
                        .append(' ').append(Integer.toHexString(Arrays.hashCode(getPixels(picture)))).append('\n');
                try (OutputStream out = new FileOutputStream(getFile(RUN, name + "-" + i + ".png"))) {
                    picture.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                picture.recycle();
            }
        }
        return text.toString();
    }

    private static void describe(View view, String path, StringBuilder text) {
        text.append(path).append(' ').append(view.getClass().getSimpleName());
        int layout = view.getSourceLayoutResId();
        if (layout > 0) {
            text.append(' ').append(view.getResources().getResourceEntryName(layout));
        }
        if (view.getId() > 0) {
            text.append(" @").append(view.getResources().getResourceEntryName(view.getId()));
        }
        text.append(" background=").append(describe(view.getBackground()));
        if (view instanceof TextView) {
            TextView textView = (TextView) view;
            text.append(" text=").append(describe(textView.getTextColors()))
                    .append(" hint=").append(describe(textView.getHintTextColors()))
                    .append(" link=").append(describe(textView.getLinkTextColors()));
            for (Drawable drawable : textView.getCompoundDrawables()) {
                text.append(" icon=").append(describe(drawable));
            }
        }
        if (view instanceof ImageView) {
            text.append(" image=").append(describe(((ImageView) view).getDrawable()))
                    .append(" tint=").append(describe(((ImageView) view).getImageTintList()));
        }
        if (view instanceof ProgressBar && ((ProgressBar) view).getIndeterminateDrawable() != null) {
            // A new one, because this one is moving
            Drawable loading = ((ProgressBar) view).getIndeterminateDrawable();
            text.append(" loading=").append(describe(loading.getConstantState().newDrawable(view.getResources())));
        }
        if (view instanceof AbsListView) {
            text.append(" selector=").append(describe(((AbsListView) view).getSelector()))
                    .append(" cache=").append(hex(((AbsListView) view).getCacheColorHint()));
        }
        if (view instanceof ListView) {
            text.append(" divider=").append(describe(((ListView) view).getDivider()));
        }
        text.append('\n');

        if (view instanceof WheelView && ((WheelView) view).getViewAdapter() != null
                && ((WheelView) view).getViewAdapter().getItemsCount() > 0) {
            describe(((WheelView) view).getViewAdapter().getItem(0, null, (ViewGroup) view.getParent()), path + ".row", text);
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                describe(((ViewGroup) view).getChildAt(i), path + "." + i, text);
            }
        }
    }

    private static String describe(ColorStateList colors) {
        if (colors == null) {
            return "-";
        }
        if (!colors.isStateful()) {
            return hex(colors.getDefaultColor());
        }
        StringBuilder text = new StringBuilder();
        for (int[] state : STATES) {
            text.append(hex(colors.getColorForState(state, colors.getDefaultColor()))).append(',');
        }
        return text.toString();
    }

    /**
     * The colors of the drawable in all states (only the most common ones, if there are many as in a photo)
     */
    private static String describe(Drawable drawable) {
        if (drawable == null) {
            return "-";
        }
        if (drawable instanceof ColorDrawable) {
            return hex(((ColorDrawable) drawable).getColor());
        }

        StringBuilder text = new StringBuilder(drawable.getClass().getSimpleName());
        Rect bounds = drawable.copyBounds();
        int size = drawable instanceof VectorDrawable ? VECTOR_SIZE : PICTURE_SIZE;
        int[] oldState = drawable.getState();
        for (int[] state : drawable.isStateful() ? STATES : new int[][]{{}}) {
            if (drawable.isStateful()) {
                drawable.setState(state);
                drawable.jumpToCurrentState();
            }
            Bitmap picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            drawable.setBounds(0, 0, size, size);
            drawable.draw(new Canvas(picture));
            int[] pixels = getPixels(picture);
            picture.recycle();

            Map<String, Integer> colors = new TreeMap<>();
            for (int pixel : pixels) {
                colors.merge(hex(pixel), 1, Integer::sum);
            }
            text.append('[').append(Integer.toHexString(Arrays.hashCode(pixels)));
            colors.entrySet().stream().sorted(Map.Entry.comparingByValue(Comparator.reverseOrder())).limit(COLORS_COUNT)
                    .forEach(color -> text.append(' ').append(color.getKey()));
            text.append(']');
        }
        drawable.setBounds(bounds);
        if (drawable.isStateful()) {
            drawable.setState(oldState);
            drawable.jumpToCurrentState();
        }
        return text.toString();
    }

    private static int[] getPixels(Bitmap picture) {
        int[] pixels = new int[picture.getWidth() * picture.getHeight()];
        picture.getPixels(pixels, 0, picture.getWidth(), 0, 0, picture.getWidth(), picture.getHeight());
        return pixels;
    }

    private static String hex(int color) {
        return String.format("%08x", color);
    }
}
