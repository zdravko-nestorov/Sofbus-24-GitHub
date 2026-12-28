package bg.znestorov.sofbus24.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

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

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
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
     * The expected file is saved by an older version of the application after the same searches. The
     * history has only 50 places, so the last searches are on the places of the first ones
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
            history.putHistoryEntityInPreferences(activity, place, new HistoryEntity(
                    searches[i % searches.length], String.format("28.12.2026, 10:%02d:00", i),
                    types[i % types.length]));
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
}
