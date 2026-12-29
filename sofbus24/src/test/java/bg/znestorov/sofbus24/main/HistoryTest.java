package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.ProgressDialog;
import android.os.Looper;
import android.preference.PreferenceManager;

import androidx.fragment.app.Fragment;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.history.HistoryEntity;
import bg.znestorov.sofbus24.history.HistoryOfSearches;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the lines that are opened from the history
 */
@RunWith(RobolectricTestRunner.class)
public class HistoryTest {

    // The letters in the first two are Cyrillic in the database, in the others they are Latin
    private static final List<String> LINES = Arrays.asList("\u04231", "\u04259", "X43", "N1", "M4", "204");

    private Activity activity;

    @Before
    public void setUp() {
        // The searches of the previous test are kept in memory
        ReflectionHelpers.setStaticField(HistoryOfSearches.class, "instance", null);
        activity = TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
    }

    @Test
    public void linesWithLetters_areOpened() {
        assertEquals(LINES, openLinesFromHistory());
    }

    @Test
    public void linesWithLetters_areOpenedInEnglish() {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();

        assertEquals(LINES, openLinesFromHistory());
    }

    /**
     * The older versions of the stops have a Latin X in these lines, and the letter in the last one can be
     * changed too
     */
    @Test
    public void linesWithTheOtherLetter_areOpened() {
        for (String language : new String[]{"bg", "en"}) {
            setUp();
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();

            assertEquals(language, Arrays.asList("\u04259", "\u042510", "X43"),
                    openLinesFromHistory(Arrays.asList("X9", "X10", "\u042543")));
        }
    }

    @Test
    public void metroLine_hasItsNameInTheLoadingText() {
        assertEquals("Метролиния M4", getLoadingText("bg").replaceAll(".*(Метро\\S* \\S\\d).*", "$1"));
        setUp();
        assertEquals("Metro line M4", getLoadingText("en").replaceAll(".*(Metro line \\S\\d).*", "$1"));
    }

    /**
     * A search with the name in the old Latin spelling opens its stop by the number
     */
    @Test
    public void stopWithTheOldSpelling_isOpened() {
        HistoryEntity search = new HistoryEntity("ZASLON BAJ KRYSTJO - PO ZhELANIE (2698)",
                "28.12.2026, 12:00:00", VehicleTypeEnum.BTT);

        String text = getLoadingText("en", search);
        assertTrue(text, text.contains("ZASLON BAY KRASTYO - PO ZHELANIE"));
    }

    private String getLoadingText(String language) {
        return getLoadingText(language,
                new HistoryEntity("Direction (M4)", "28.12.2026, 12:00:00", VehicleTypeEnum.METRO4));
    }

    private String getLoadingText(String language, HistoryEntity search) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        HistoryOfSearches.getInstance(activity).putHistoryEntityInPreferences(activity, 1, search);
        History history = Robolectric.buildActivity(History.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();

        // The result does not come, so the window stays open
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
        history.onListItemClick(null, null, 0, 0);
        return shadowOf((ProgressDialog) ShadowDialog.getLatestDialog()).getMessage().toString();
    }

    private List<String> openLinesFromHistory() {
        return openLinesFromHistory(LINES);
    }

    private List<String> openLinesFromHistory(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            VehicleTypeEnum type = lines.get(i).startsWith("M") ? VehicleTypeEnum.METRO4 : VehicleTypeEnum.BUS;
            HistoryOfSearches.getInstance(activity).putHistoryEntityInPreferences(activity, i + 1,
                    new HistoryEntity("Direction (" + lines.get(i) + ")", "28.12.2026, 12:00:0" + (9 - i), type));
        }

        List<String> openedLines = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            History history = Robolectric.buildActivity(History.class).setup().get();
            shadowOf(Looper.getMainLooper()).idle();
            history.onListItemClick(null, null, i, i);
            shadowOf(Looper.getMainLooper()).idle();
            openedLines.add(getOpenedLine(history));
        }
        return openedLines;
    }

    private static String getOpenedLine(History history) {
        Fragment directions = history.getSupportFragmentManager().findFragmentByTag("dialog");
        return directions == null ? null : ((DirectionsEntity) directions.getArguments()
                .getSerializable("PT DIRECTION ENTITY")).getVehicle().getNumber();
    }
}
