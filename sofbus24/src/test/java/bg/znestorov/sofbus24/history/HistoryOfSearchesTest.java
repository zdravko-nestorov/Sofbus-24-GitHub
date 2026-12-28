package bg.znestorov.sofbus24.history;

import static org.junit.Assert.assertEquals;

import android.app.Activity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Tests with the saved searches
 */
@RunWith(RobolectricTestRunner.class)
public class HistoryOfSearchesTest {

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
}
