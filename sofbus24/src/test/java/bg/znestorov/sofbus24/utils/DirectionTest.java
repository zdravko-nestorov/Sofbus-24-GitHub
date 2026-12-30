package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.preference.PreferenceManager;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.DroidTransDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.PublicTransport;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.activity.NameTextView;

/**
 * The names of the directions, for all lines of the database
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DirectionTest {

    private static final String PHONE = "bg-w360dp-h640dp-port-xhdpi";

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
    }

    @Test
    public void lastStation_canHaveASecondPart() {
        for (String name : new String[]{"Ж.К. ЛЮЛИН-3 - УХО", "КВ. МАНАСТИРСКИ ЛИВАДИ - ЗАПАД",
                "СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА", "КОКАЛЯНСКО ХАНЧЕ - ПО ЖЕЛАНИЕ", "KOKALYANSKO HANCHE - PO ZHELANIE",
                "СЕЛО БАЛША", "МЕТРОСТАНЦИЯ АКАД. А. Т.- БАЛАН"}) {
            assertEquals(name, Direction.getLastStation(name));
            assertEquals(name, Direction.getLastStation(Direction.ARROW + name));
            assertEquals(name, Direction.getLastStation("Ж.К. МЛАДОСТ-1 - " + name));
            assertEquals("Ж.К. МЛАДОСТ-1", Direction.getLastStation(name + " - Ж.К. МЛАДОСТ-1"));
        }
    }

    @Test
    public void sameLastStop_theFirstOneIsShownToo() {
        assertEquals(Arrays.asList("⮕ В", "А ⮕ Б", "В - УХО ⮕ Б"),
                Direction.getNames(Arrays.asList("Б - В", "А - Б", "В - УХО - Б")));
        assertEquals("the count is enough", Arrays.asList("⮕ Б (7 спирки)", "⮕ Б (9 спирки)", "12 А ⮕ Б - УХО", "14 А ⮕ Б - УХО"),
                Direction.getNames(Arrays.asList("А - Б (7 спирки)", "А - Б (9 спирки)", "12 А - Б - УХО", "14 А - Б - УХО")));
        assertEquals("a line that goes back to its first stop", Arrays.asList("⮕ А"),
                Direction.getNames(Arrays.asList("А - А")));
    }

    /**
     * No direction of the database looks like another one of the same line, and none loses a part of its last stop
     */
    @Test
    public void allLines_theDirectionsAreDifferent() {
        for (String language : new String[]{"bg", "en"}) {
            setLanguage(language);
            Set<String> withFirstStop = new TreeSet<>();
            for (VehicleEntity line : getLines()) {
                List<String> directions = getDirections(line);
                List<String> names = Direction.getNames(directions);
                assertEquals(line.getNumber() + names, names.size(), new HashSet<>(names).size());
                for (int i = 0; i < names.size(); i++) {
                    String name = names.get(i);
                    String last = name.substring(name.indexOf(Direction.ARROW) + 2);
                    assertTrue(name, name.contains(Direction.ARROW));
                    assertTrue(name, directions.get(i).endsWith(" - " + last));
                    assertTrue(name, !last.matches("(?i)(УХО|ЗАПАД|ВРЕМЕННА|ПО ЖЕЛАНИЕ|UHO|ZAPAD|VREMENNA|PO ZHELANIE).*"));
                    if (!name.startsWith(Direction.ARROW)) {
                        withFirstStop.add(line.getType() + " " + line.getNumber() + ": " + name);
                    }
                }
            }
            // The two directions of tram 22 from another place in the same station
            assertEquals(withFirstStop.toString(), 2, withFirstStop.size());
        }
    }

    @Test
    @Config(qualifiers = PHONE)
    public void smallPhone_allTabsHaveAtMostTwoRows() {
        assertTabsAreWhole();
    }

    @Test
    @Config(qualifiers = PHONE, fontScale = 1.3f)
    public void largeFont_allTabsHaveAtMostTwoRows() {
        assertTabsAreWhole();
    }

    @Test
    @Config(qualifiers = PHONE, fontScale = 2f)
    public void largestFont_allTabsHaveAtMostTwoRows() {
        assertTabsAreWhole();
    }

    @Test
    public void talkBack_readsTheDirectionInWords() {
        NameTextView view = (NameTextView) activity.getLayoutInflater()
                .inflate(R.layout.activity_public_transport_directions_item, null);
        view.setText("⮕ КВ. БЕНКОВСКИ");
        assertEquals("Посока: КВ. БЕНКОВСКИ", view.createAccessibilityNodeInfo().getText().toString());
        view.setText("А ⮕ Б");
        assertEquals("Посока: от А до Б", view.createAccessibilityNodeInfo().getText().toString());
        view.setText("ПЛ. ОРЛОВ МОСТ");
        assertEquals("ПЛ. ОРЛОВ МОСТ", view.createAccessibilityNodeInfo().getText().toString());
    }

    @Test
    public void arrow_canBeSeenInAllThemes() {
        for (Object[] theme : new Object[][]{{R.style.AppThemeLight, 0xFFDEDEDE},
                {R.style.AppThemeDark, activity.getColor(R.color.app_dark_theme_background)},
                {R.style.AppThemeDark, ColorUtils.compositeColors(activity.getColor(R.color.app_dark_theme_action_bar),
                        activity.getColor(R.color.app_dark_theme_background))},
                {R.style.AppThemeAmoled, activity.getColor(R.color.app_amoled_theme_background)}}) {
            Activity screen = Robolectric.buildActivity(Activity.class).get();
            screen.setTheme((int) theme[0]);
            double contrast = ColorUtils.calculateContrast(
                    ThemeChange.getColor(screen, R.attr.appThemeDirectionArrow), (int) theme[1]);
            assertTrue(Arrays.toString(theme) + " " + contrast, contrast >= 3);
        }
    }

    private void assertTabsAreWhole() {
        for (VehicleEntity line : getLines()) {
            List<String> directions = getDirections(line);
            ArrayList<ArrayList<StationEntity>> stations = new ArrayList<>();
            for (String ignored : directions) {
                stations.add(new ArrayList<>());
            }
            PublicTransport screen = Robolectric.buildActivity(PublicTransport.class, new Intent().putExtra(
                    Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE, new DirectionsEntity(line, 0,
                            new ArrayList<>(directions), stations))).setup().get();
            for (int i = 0; i < directions.size(); i++) {
                NameTextView tab = (NameTextView) screen.getActionBar().getTabAt(i).getCustomView();
                View place = (View) tab.getParent();
                String name = line.getType() + " " + line.getNumber() + " " + tab.getText();
                assertTrue(name + " " + tab.getLineCount(), tab.getLineCount() <= 2);
                assertTrue(name, !tab.getText().toString().contains("\u2026"));
                assertTrue(name + " is higher than its place", tab.getHeight() <= place.getHeight()
                        && tab.getLayout().getHeight() <= tab.getHeight());
                assertTrue(name + " has small letters: " + tab.getTextSize() / 2, tab.getTextSize() / 2 >= 10.5);
                if (tab.getLineCount() == 2 && tab.getText().toString().startsWith("⮕")) {
                    assertEquals(name, tab.getLayout().getPrimaryHorizontal(2),
                            tab.getLayout().getPrimaryHorizontal(tab.getLayout().getLineStart(1)), 1);
                }
            }
            screen.finish();
        }
    }

    private void setLanguage(String language) {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
    }

    private List<VehicleEntity> getLines() {
        List<VehicleEntity> lines = new ArrayList<>();
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(
                activity.getDatabasePath("sofbus24.db").getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = database.rawQuery("SELECT VEHI_NUMBER, VEHI_TYPE FROM SOF_VEHI", null)) {
            while (cursor.moveToNext()) {
                lines.add(new VehicleEntity(cursor.getString(0), VehicleTypeEnum.valueOf(cursor.getString(1)), ""));
            }
        }
        assertTrue("" + lines.size(), lines.size() > 100);
        return lines;
    }

    private List<String> getDirections(VehicleEntity line) {
        DroidTransDataSource droidTrans = new DroidTransDataSource(activity);
        droidTrans.open();
        try {
            return droidTrans.getVehicleDirections(line.getType(), line.getNumber());
        } finally {
            droidTrans.close();
        }
    }
}
