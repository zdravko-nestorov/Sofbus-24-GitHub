package bg.znestorov.sofbus24.history;

import bg.znestorov.sofbus24.utils.TranslatorLatinToCyrillic;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Tests with the saved searches
 */
@RunWith(RobolectricTestRunner.class)
public class HistoryOfSearchesTest {

    private static final String FILE_NAME = "search_history";

    /**
     * The history is a static object, and each test has its own files
     */
    @Before
    public void setUp() {
        ReflectionHelpers.setStaticField(HistoryOfSearches.class, "instance", null);
    }

    /**
     * The expected file is saved by an older version of the application after the same searches. Only
     * the names with Latin letters are different, because the older version turned them into Cyrillic.
     * The history has only 50 places, so the last searches are on the places of the first ones
     */
    @Test
    public void savedFile_isTheSameAsBefore() throws Exception {
        Activity activity = TestSupport.createActivity();
        SharedPreferences.Editor oldSearches = getPreferences(activity).edit();
        for (int i = 1; i <= 35; i++) {
            oldSearches.putString("value_" + i, "СТАРА СПИРКА " + i + " (" + i + ")");
            oldSearches.putString("date_" + i, String.format("27.12.2026, 10:%02d:00", i));
            oldSearches.putString("type_" + i, "BTT");
        }
        oldSearches.putInt("next_search_number", 36).commit();

        String[] searches = {"ПЛ. ОРЛОВ МОСТ (1287)", "100% ПАРК (2696)", "Office 5 (0682)", "Вкъщи (N1)",
                "Вкъщи (до парка) (1138)", "без номер", "PL. ORLOV MOST (1287)", "ДЪЛГО &amp; <b>име</b> (5)"};
        VehicleTypeEnum[] types = {VehicleTypeEnum.BTT, VehicleTypeEnum.METRO, VehicleTypeEnum.BUS};
        HistoryOfSearches history = HistoryOfSearches.getInstance(activity);
        for (int i = 0; i < 30; i++) {
            // Each fifth search is a refresh of the last one, so it stays on the same place
            int place = i % 5 == 4 ? history.getLastSearchNumber() : history.getNextSearchNumber();
            String search = searches[i % searches.length];
            HistoryEntity historyEntity = new HistoryEntity(search,
                    String.format("28.12.2026, 10:%02d:00", i), types[i % types.length]);
            // A station of the English application, its name is saved as it is in the database
            if (search.startsWith("PL. ")) {
                historyEntity.setOriginalValue("ПЛ. ОРЛОВ МОСТ (1287)");
            }
            history.putHistoryEntityInPreferences(activity, place, historyEntity);
        }

        assertEquals(TestSupport.readResource("/history/search_history.xml"), readFile(activity));
    }

    @Test
    public void search_isSavedWithOneWrite() {
        Activity activity = TestSupport.createActivity();
        for (String number : new String[]{"0001", "0002", "0002", "0003"}) {
            long writes = getWrites(activity);
            Utils.addStationInHistory(activity, new StationEntity("1", number, "СПИРКА", "42.62", "23.297",
                    VehicleTypeEnum.BTT, ""));

            assertTrue(number, getWrites(activity) - writes <= 1);
        }

        assertEquals(4, HistoryOfSearches.getInstance(activity).getNextSearchNumber());
    }

    @Test
    public void clear_isSavedWithOneWrite() {
        Activity activity = TestSupport.createActivity();
        HistoryOfSearches history = HistoryOfSearches.getInstance(activity);
        history.putHistoryEntityInPreferences(activity, 1,
                new HistoryEntity("СПИРКА (1)", "28.12.2026, 12:00:00", VehicleTypeEnum.BTT));
        long writes = getWrites(activity);
        history.clearHistoryOfSearches();

        assertEquals(1, getWrites(activity) - writes);
        assertEquals(Collections.singletonMap("next_search_number", 1), getPreferences(activity).getAll());
        assertEquals(1, history.getNextSearchNumber());
    }

    @Test
    public void percentInTheName_openedStation() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        Utils.addStationInHistory(activity, new StationEntity("2220", "2696", "100% ПАРК", "42.62", "23.297",
                VehicleTypeEnum.BTT, ""));

        assertEquals("100% ПАРК (2696)",
                HistoryOfSearches.getInstance(activity).getLastHistoryEntity(activity).getHistoryValue());
    }

    @Test
    public void percentInTheName_savedSearch() {
        Activity activity = TestSupport.createActivity();
        HistoryOfSearches history = HistoryOfSearches.getInstance(activity);
        history.putHistoryEntityInPreferences(activity, history.getNextSearchNumber(),
                new HistoryEntity("100% ПАРК (2696)", "28.12.2026, 12:00:00", VehicleTypeEnum.BTT));

        assertEquals("100% ПАРК (2696)", history.getLastHistoryEntity(activity).getHistoryValue());
    }

    /**
     * These names can't be turned from Latin back into Cyrillic
     */
    @Test
    public void stationInTheHistory_isSavedWithTheOriginalName() {
        for (String language : new String[]{"bg", "en", "bg"}) {
            Activity activity = TestSupport.createActivityWithStationsDb();
            setLanguage(activity, language);
            HistoryOfSearches history = HistoryOfSearches.getInstance(activity);
            history.clearHistoryOfSearches();

            Utils.addStationInHistory(activity, getStation(activity, "2698"));
            // A refresh stays on the same place
            Utils.addStationInHistory(activity, getStation(activity, "2698"));

            assertEquals(language, "ЗАСЛОН БАЙ КРЪСТЬО - ПО ЖЕЛАНИЕ (2698)",
                    getPreferences(activity).getString("value_1", null));
            assertEquals(language, 2, history.getNextSearchNumber());
        }
    }

    @Test
    public void vehicleInTheHistory_isSavedWithTheOriginalDirection() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        setLanguage(activity, "en");
        VehiclesDataSource vehicles = new VehiclesDataSource(activity);
        vehicles.open();
        List<VehicleEntity> all = vehicles.getAllVehicles();
        vehicles.close();
        HistoryOfSearches history = HistoryOfSearches.getInstance(activity);

        List<String> directions = TestSupport.query(activity,
                "SELECT VEHI_DIRECTION FROM SOF_VEHI ORDER BY PK_VEHI_ID");
        for (int i = 0; i < all.size(); i++) {
            Utils.addVehicleInHistory(activity, all.get(i));

            assertEquals(directions.get(i), Utils.getValueBeforeLast(
                    getPreferences(activity).getString("value_" + history.getLastSearchNumber(), null), "(").trim());
        }
        assertEquals(directions.size(), all.size());
    }

    /**
     * A search that is opened again from the history is saved as it was
     */
    @Test
    public void searchFromTheHistory_isNotChangedInAnyLanguage() {
        String[] saved = {"ЗАСЛОН БАЙ КРЪСТЬО - ПО ЖЕЛАНИЕ (2698)", "PL. SLAVEJKOV (1287)", "Office 5 (0682)"};
        Activity activity = TestSupport.createActivity();
        SharedPreferences.Editor editor = getPreferences(activity).edit();
        for (int i = 0; i < saved.length; i++) {
            editor.putString("value_" + (i + 1), saved[i]);
            editor.putString("date_" + (i + 1), "27.12.2026, 10:00:0" + i);
            editor.putString("type_" + (i + 1), "BTT");
        }
        editor.putInt("next_search_number", 4).commit();

        for (String language : new String[]{"en", "bg", "en"}) {
            setLanguage(activity, language);
            HistoryOfSearches history = HistoryOfSearches.getInstance(activity);
            for (HistoryEntity historyEntity : history.getHistoryOfSearches(activity)) {
                int place = Integer.parseInt(historyEntity.getHistoryDate().substring(18)) + 1;
                history.putHistoryEntityInPreferences(activity, place, historyEntity);
            }

            for (int i = 0; i < saved.length; i++) {
                assertEquals(language, saved[i], getPreferences(activity).getString("value_" + (i + 1), null));
            }
        }
    }

    /**
     * The previous versions saved the Latin platform "C" as a Cyrillic letter
     */
    @Test
    public void platformOfThePreviousVersion_isShownWithTheLatinLetter() {
        String saved = "МЕТРОСТАНЦИЯ ИСКЪРСКО ШОСЕ (5) (\u0426) (1631)";
        Activity activity = TestSupport.createActivity();
        getPreferences(activity).edit()
                .putString("value_1", saved)
                .putString("date_1", "27.12.2026, 10:00:00")
                .putString("type_1", "BTT")
                .putInt("next_search_number", 2).commit();
        setLanguage(activity, "en");
        HistoryOfSearches history = HistoryOfSearches.getInstance(activity);

        String shown = "METROSTANTSIA ISKARSKO SHOSE (5) (C) (1631)";
        HistoryEntity search = history.getHistoryOfSearches(activity).get(0);
        assertEquals(shown, search.getHistoryValue());
        assertEquals(shown, history.getLastHistoryEntity(activity).getHistoryValue());

        history.putHistoryEntityInPreferences(activity, 1, search);
        assertEquals(saved, getPreferences(activity).getString("value_1", null));
    }

    /**
     * Some old versions saved also the type with Cyrillic letters
     */
    @Test
    public void typeWithCyrillicLetters_isRead() {
        Activity activity = TestSupport.createActivity();
        for (VehicleTypeEnum type : new VehicleTypeEnum[]{VehicleTypeEnum.BUS, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.TRAM, VehicleTypeEnum.BTT, VehicleTypeEnum.METRO1}) {
            getPreferences(activity).edit()
                    .putString("value_1", "ЦЕНТЪР - ГАРАТА (5)")
                    .putString("date_1", "27.12.2014, 10:00:00")
                    .putString("type_1", TranslatorLatinToCyrillic.translate(activity, type.name()))
                    .putInt("next_search_number", 2).commit();
            HistoryOfSearches history = HistoryOfSearches.getInstance(activity);
            assertEquals(type, history.getHistoryOfSearches(activity).get(0).getHistoryType());
            assertEquals(type, history.getLastHistoryEntity(activity).getHistoryType());
        }
    }

    private static StationEntity getStation(Activity activity, String number) {
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        StationEntity station = stations.getStation(number);
        stations.close();
        return station;
    }

    private static void setLanguage(Activity activity, String language) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
    }

    private static SharedPreferences getPreferences(Activity activity) {
        return activity.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Get the number of the changes that are sent to the file
     */
    private static long getWrites(Activity activity) {
        return ReflectionHelpers.getField(getPreferences(activity), "mCurrentMemoryStateGeneration");
    }

    private static String readFile(Activity activity) throws IOException {
        // Wait for the changes from the background
        assertTrue(getPreferences(activity).edit().commit());
        File file = new File(activity.getDataDir(), "shared_prefs/" + FILE_NAME + ".xml");
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /**
     * The letter of these lines is Latin, but it is saved as a Cyrillic one
     */
    @Test
    public void lineWithALatinLetter_openedTwiceIsOneSearch() {
        for (String language : new String[]{"bg", "en"}) {
            Activity activity = TestSupport.createActivity();
            setLanguage(activity, language);
            HistoryOfSearches history = HistoryOfSearches.getInstance(activity);
            history.clearHistoryOfSearches();

            for (String number : new String[]{"M1", "M1", "N1", "N1", "X43", "X43", "5", "5"}) {
                Utils.addVehicleInHistory(activity, new VehicleEntity(number, VehicleTypeEnum.BUS, "ЦЕНТЪР - ГАРАТА"));
            }

            assertEquals(language, 4, history.getHistoryOfSearches(activity).size());
        }
    }
}
