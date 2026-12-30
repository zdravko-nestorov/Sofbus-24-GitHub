package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.TtsSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Spinner;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.DroidTransDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Direction;

/**
 * The directions of a line in the bar. In landscape Android puts them in the bar itself. When they have
 * no place there, it shows them as a drop-down list
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PublicTransportDirectionsTest {

    private static final String LANDSCAPE = "bg-w640dp-h360dp-land-xhdpi";

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
    }

    /**
     * Tram 22 has 6 directions
     */
    @Test
    @Config(qualifiers = LANDSCAPE)
    public void swipeThroughManyDirections_theNameOfTheChosenOneIsVisible() {
        assertVisibleAfterSwipes(VehicleTypeEnum.TRAM, "22");
    }

    /**
     * Tram 22 has 6 directions, on a phone with a longer screen
     */
    @Test
    @Config(qualifiers = "bg-w891dp-h411dp-land-420dpi")
    public void swipeThroughManyDirectionsOnALongPhone_theNameOfTheChosenOneIsVisible() {
        assertVisibleAfterSwipes(VehicleTypeEnum.TRAM, "22");
    }

    /**
     * Bus 63 has 3 directions
     */
    @Test
    @Config(qualifiers = LANDSCAPE)
    public void swipeThroughThreeDirections_theNameOfTheChosenOneIsVisible() {
        assertVisibleAfterSwipes(VehicleTypeEnum.BUS, "63");
    }

    /**
     * The user opens the drop-down list with the directions
     */
    @Test
    @Config(qualifiers = LANDSCAPE)
    public void openTheListOfDirections_theNameOfTheChosenOneIsVisible() {
        List<String> names = getDirections(VehicleTypeEnum.TRAM, "22");
        PublicTransport screen = open(VehicleTypeEnum.TRAM, "22", names);
        names = Direction.getNames(names);
        assertChosenIsVisible(screen, names, "after the start");

        Spinner list = findSpinner(getBar(screen));
        assertNotNull("6 directions have no place in the bar, so Android shows a list", list);
        list.performClick();
        draw(screen);

        assertChosenIsVisible(screen, names, "after a tap on the list");
    }

    /**
     * The bar is 40dp high in landscape
     */
    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 1.3f)
    public void largeFontInLandscape_theDirectionIsNotCut() {
        assertNotCut(VehicleTypeEnum.TROLLEY, "1");
    }

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 1.15f)
    public void largerFontInLandscape_theDirectionIsNotCut() {
        assertNotCut(VehicleTypeEnum.TROLLEY, "1");
    }

    /**
     * Three and more tabs are narrower (40% of the screen)
     */
    @Test
    @Config(qualifiers = "bg-w411dp-h891dp-port-xhdpi")
    public void normalFont_manyDirectionsAreWhole() {
        assertNothingIsLeftOut();
    }

    @Test
    @Config(qualifiers = "bg-w411dp-h891dp-port-xhdpi", fontScale = 1.15f)
    public void largerFont_manyDirectionsAreWhole() {
        assertNothingIsLeftOut();
    }

    /**
     * A part of the screen can be wider than high, too. Then two directions have no place in the bar, and a
     * tab is narrower
     */
    @Test
    @Config(qualifiers = "bg-w411dp-h380dp-land-xhdpi")
    public void splitScreen_theNameOfTheChosenOneIsVisible() {
        assertVisibleAfterSwipes(VehicleTypeEnum.TROLLEY, "1");
        assertVisibleAfterSwipes(VehicleTypeEnum.BUS, "24");
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h340dp-land-xhdpi")
    public void splitScreenOfASmallPhone_theNameOfTheChosenOneIsVisible() {
        assertVisibleAfterSwipes(VehicleTypeEnum.TROLLEY, "1");
    }

    /**
     * On Android 7.0 a text in capital letters lost its spans
     */
    @Test
    @Config(sdk = 24, qualifiers = LANDSCAPE, fontScale = 1.3f)
    public void androidSeven_theLettersAreLargerAndTalkBackGetsTheWholeName() {
        TextView direction = findDirection(getBar(open(VehicleTypeEnum.BUS, "1",
                Arrays.asList("ХИЖА АЛЕКО - ЗООПАРКА", "ЗООПАРКА - ХИЖА АЛЕКО"))), "⮕ ЗООПАРКА");
        Spanned drawn = (Spanned) direction.getLayout().getText();
        assertEquals(33, drawn.getSpans(0, drawn.length(), AbsoluteSizeSpan.class)[0].getSize());
        Spanned read = (Spanned) direction.createAccessibilityNodeInfo().getText();
        assertEquals("Посока: ЗООПАРКА", read.getSpans(0, read.length(), TtsSpan.class)[0].getArgs().getString(TtsSpan.ARG_TEXT));
    }

    /**
     * The end is the important part of a direction, so the middle is left out. TalkBack reads the whole name
     */
    @Test
    @Config(qualifiers = LANDSCAPE)
    public void longDirectionInLandscape_theMiddleIsLeftOut() {
        String lastStop = "МЕТРОСТАНЦИЯ БИЗНЕС ПАРК (4) (В) И МЕТРОСТАНЦИЯ СТАДИОН ГЕОРГИ АСПАРУХОВ ДО ВХОДА НА СТАДИОНА (2) (С)";
        PublicTransport screen = open(VehicleTypeEnum.BUS, "1", Arrays.asList("ЗООПАРКА - " + lastStop, "ХИЖА АЛЕКО - ЗООПАРКА"));
        TextView direction = findDirection(getBar(screen), "⮕ " + lastStop);
        assertNotNull(getTexts(getBar(screen)).toString(), direction);
        assertTrue(direction.getText().toString(), direction.getText().toString().contains("\u2026"));
        assertEquals(0, direction.getLayout().getEllipsisCount(direction.getLineCount() - 1));
        Spanned read = (Spanned) direction.createAccessibilityNodeInfo().getText();
        assertEquals("Посока: " + lastStop, read.getSpans(0, read.length(), TtsSpan.class)[0].getArgs().getString(TtsSpan.ARG_TEXT));
    }

    /**
     * The letters are larger with a large font when there is a place for them
     */
    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 1.3f)
    public void largeFontInLandscape_shortDirectionsAreLarger() {
        TextView direction = findDirection(getBar(open(VehicleTypeEnum.BUS, "1",
                Arrays.asList("ХИЖА АЛЕКО - ЗООПАРКА", "ЗООПАРКА - ХИЖА АЛЕКО"))), "⮕ ЗООПАРКА");
        assertEquals(1, direction.getLineCount());
        assertEquals("⮕ ЗООПАРКА", direction.getText().toString());
        // A line with 13dp is 15dp high, with 16.9dp it is 20dp
        assertEquals(20 * 2, direction.getLayout().getHeight(), 3);
        assertTrue(direction.getLayout().getHeight() <= direction.getHeight());
    }

    private void assertVisibleAfterSwipes(VehicleTypeEnum type, String number) {
        List<String> names = getDirections(type, number);
        PublicTransport screen = open(type, number, names);
        names = Direction.getNames(names);
        assertChosenIsVisible(screen, names, "after the start");

        for (int i = 1; i <= names.size(); i++) {
            // The same call as after a swipe
            screen.getActionBar().setSelectedNavigationItem(i % names.size());
            draw(screen);
            assertChosenIsVisible(screen, names, "after " + i + " swipes");
        }
    }

    private void assertNotCut(VehicleTypeEnum type, String number) {
        List<String> names = getDirections(type, number);
        assertEquals(names.toString(), 2, names.size());
        PublicTransport screen = open(type, number, names);
        names = Direction.getNames(names);
        for (String name : names) {
            TextView direction = findDirection(getBar(screen), name);
            assertNotNull(name + " is not visible", direction);
            assertTrue(name + " is cut: its text is " + direction.getLayout().getHeight()
                            + "px high, but its place is " + direction.getHeight() + "px",
                    direction.getLayout().getHeight() <= direction.getHeight());
        }
    }

    private void assertNothingIsLeftOut() {
        List<String> names = getDirections(VehicleTypeEnum.TRAM, "22");
        PublicTransport screen = open(VehicleTypeEnum.TRAM, "22", names);
        names = Direction.getNames(names);
        for (String name : names) {
            TextView direction = findDirection(getBar(screen), name);
            assertNotNull(name + " is not visible", direction);
            assertFalse(name + " is shown as " + direction.getText(),
                    direction.getText().toString().contains("\u2026"));
        }
    }

    private static void assertChosenIsVisible(PublicTransport screen, List<String> names, String when) {
        String chosen = names.get(screen.getActionBar().getSelectedNavigationIndex());
        TextView direction = findDirection(getBar(screen), chosen);
        assertNotNull(chosen + " is not visible " + when + ", the bar has only " + getTexts(getBar(screen)), direction);

        // The end is the important part
        Layout layout = direction.getLayout();
        assertEquals("The end of " + direction.getText() + " is cut", 0, layout.getEllipsisCount(layout.getLineCount() - 1));
        assertTrue(direction.getText() + " is higher than the bar: " + layout.getHeight() + " > " + direction.getHeight(),
                layout.getHeight() <= direction.getHeight());
    }

    private List<String> getDirections(VehicleTypeEnum type, String number) {
        DroidTransDataSource droidTrans = new DroidTransDataSource(activity);
        droidTrans.open();
        try {
            return droidTrans.getVehicleDirections(type, number);
        } finally {
            droidTrans.close();
        }
    }

    private static PublicTransport open(VehicleTypeEnum type, String number, List<String> names) {
        ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
        for (String ignored : names) {
            stations.add(new ArrayList<>());
        }
        DirectionsEntity directions = new DirectionsEntity(new VehicleEntity(number, type, ""), 0,
                new ArrayList<>(names), stations);
        PublicTransport screen = Robolectric.buildActivity(PublicTransport.class,
                new Intent().putExtra(Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE, directions)).setup().get();
        draw(screen);
        return screen;
    }

    private static void draw(PublicTransport screen) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));

        // Android measures the window more than once, too
        View window = screen.getWindow().getDecorView();
        int width = screen.getResources().getDisplayMetrics().widthPixels;
        int height = screen.getResources().getDisplayMetrics().heightPixels;
        for (int i = 0; i < 2; i++) {
            window.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            window.layout(0, 0, width, height);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        }
    }

    private static ViewGroup getBar(PublicTransport screen) {
        return screen.getWindow().getDecorView().findViewById(
                screen.getResources().getIdentifier("action_bar_container", "id", "android"));
    }

    private static Spinner findSpinner(View view) {
        if (view instanceof Spinner && view.isShown()) {
            return (Spinner) view;
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                Spinner spinner = findSpinner(((ViewGroup) view).getChildAt(i));
                if (spinner != null) {
                    return spinner;
                }
            }
        }
        return null;
    }

    /**
     * Find a direction on the screen. Its middle can be left out
     */
    private static TextView findDirection(View bar, String name) {
        for (TextView view : getShownTexts(bar)) {
            String text = view.getText().toString();
            if (text.regionMatches(true, 0, name, 0, 5) && text.length() > 5
                    && text.regionMatches(true, text.length() - 5, name, name.length() - 5, 5)) {
                return view;
            }
        }
        return null;
    }

    private static List<String> getTexts(View bar) {
        List<String> texts = new ArrayList<>();
        for (TextView view : getShownTexts(bar)) {
            texts.add(view.getText().toString());
        }
        return texts;
    }

    private static List<TextView> getShownTexts(View view) {
        List<TextView> texts = new ArrayList<>();
        if (view instanceof TextView && view.isShown() && view.getWidth() > 0
                && !TextUtils.isEmpty(((TextView) view).getText())) {
            texts.add((TextView) view);
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                texts.addAll(getShownTexts(((ViewGroup) view).getChildAt(i)));
            }
        }
        return texts;
    }
}
