package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.List;

import bg.znestorov.sofbus24.TestSupport;

/**
 * Tests with the ending of the names of the stops that are only on request
 */
@RunWith(RobolectricTestRunner.class)
public class StopNameTest {

    @Test
    public void allNames_onlyTheEndingIsLeftOut() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        int onRequest = 0;
        for (String name : TestSupport.query(activity, "SELECT STAT_NAME FROM SOF_STAT")) {
            String shown = StopName.getName(activity, name, name);
            if (StopName.isOnRequest(name)) {
                onRequest++;
                assertTrue(name, !shown.isEmpty() && name.startsWith(shown)
                        && name.substring(shown.length()).matches("\\s*-\\s*ПО ЖЕЛАНИЕ"));
            } else {
                assertEquals(name, shown);
            }
        }

        assertEquals(TestSupport.count(activity, "SOF_STAT WHERE STAT_NAME LIKE '_%- ПО ЖЕЛАНИЕ' "
                + "OR STAT_NAME LIKE '_%-ПО ЖЕЛАНИЕ'"), onRequest);
        assertTrue(onRequest > 0);
    }

    @Test
    public void ending_onlyAfterAHyphenThatFollowsAName() {
        Activity activity = TestSupport.createActivity();
        for (String name : new String[]{"ПО ЖЕЛАНИЕ", "ПО ЖЕЛАНИЕ (ВЕРДИКАЛ)", "ПО ЖЕЛАНИЕ - НОВА МАХАЛА",
                "ПО ЖЕЛАНИЕ - ШОЛЦ БЪЛГАРИЯ", "- ПО ЖЕЛАНИЕ", "МОСТ ПО ЖЕЛАНИЕ", "МОСТ - ПО ЖЕЛАНИЕ 2"}) {
            assertFalse(name, StopName.isOnRequest(name));
            assertEquals(name, StopName.getName(activity, name, name));
        }

        assertEquals("Мост", StopName.getName(activity, "Мост - по желание", "Мост - по желание"));
        assertEquals("МОСТ", StopName.getName(activity, "МОСТ -ПО ЖЕЛАНИЕ ", "МОСТ -ПО ЖЕЛАНИЕ "));
    }

    @Test
    public void smallLine_hasNoEmptyParts() {
        Activity activity = TestSupport.createActivity();
        assertEquals("1007 · към А · по желание",
                StopName.getSmallLine(activity, "ЛИФТА - ПО ЖЕЛАНИЕ", "1007", "към А"));
        assertEquals("по желание", StopName.getSmallLine(activity, "ЛИФТА - ПО ЖЕЛАНИЕ", ""));
        assertEquals("1007", StopName.getSmallLine(activity, "", "1007", ""));
        assertEquals("", StopName.getSmallLine(activity, "ЛИФТА", ""));
    }

    /**
     * The previous versions saved some names as they were turned back from Latin
     */
    @Test
    public void namesTurnedBackFromLatin_keepTheEnding() {
        Activity activity = TestSupport.createActivityWithStationsDb();
        List<String> names = TestSupport.query(activity,
                "SELECT DISTINCT STAT_NAME FROM SOF_STAT WHERE STAT_NAME LIKE '_%-%ПО ЖЕЛАНИЕ'");
        assertFalse(names.isEmpty());
        for (String name : names) {
            String turnedBack = TranslatorLatinToCyrillic.translate(activity,
                    TranslatorCyrillicToLatin.translateAsBefore(name));
            assertTrue(turnedBack, StopName.isOnRequest(turnedBack));
        }
    }
}
