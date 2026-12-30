package bg.znestorov.sofbus24.publictransport;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.preference.PreferenceManager;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.PublicTransportStationEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the search in the stops of a line
 */
@RunWith(RobolectricTestRunner.class)
public class PublicTransportAdapterTest {

    @Test
    public void search_bySpellings() throws Exception {
        for (String language : new String[]{"bg", "en"}) {
            Activity activity = TestSupport.createActivityWithStationsDb();
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            StationsDataSource stations = new StationsDataSource(activity);
            stations.open();
            List<StationEntity> rows = new ArrayList<>();
            for (String number : new String[]{"1287", "2698"}) {
                rows.add(new PublicTransportStationEntity(stations.getStation(number)));
            }
            stations.close();
            PublicTransportAdapter adapter = new PublicTransportAdapter(activity, new TextView(activity),
                    new VehicleEntity("1", VehicleTypeEnum.BUS, ""), "", null, rows);

            for (String text : new String[]{"Krastyo", "krystjo", "кръстьо", "2698"}) {
                TestSupport.filter(adapter.getFilter(), text);

                assertEquals(language + " " + text, Arrays.asList("2698"), getNumbers(adapter));
            }
            TestSupport.filter(adapter.getFilter(), "orlov");
            assertEquals(language, Arrays.asList("1287"), getNumbers(adapter));
            // The ending is not in the name, but it can still be typed
            for (String text : new String[]{"по желание", "po zhelanie"}) {
                TestSupport.filter(adapter.getFilter(), text);
                assertEquals(language + " " + text, Arrays.asList("2698"), getNumbers(adapter));
            }
        }
    }

    private static List<String> getNumbers(PublicTransportAdapter adapter) {
        List<String> numbers = new ArrayList<>();
        for (int i = 0; i < adapter.getCount(); i++) {
            numbers.add(adapter.getItem(i).getNumber());
        }
        return numbers;
    }

    @Test
    public void search_theTypedTextIsShownAsItIs() throws Exception {
        Activity activity = TestSupport.createActivity();
        TextView message = new TextView(activity);
        PublicTransportAdapter adapter = new PublicTransportAdapter(activity, message,
                new VehicleEntity("1", VehicleTypeEnum.BUS, ""), "Гарата", null, new ArrayList<>());

        TestSupport.filter(adapter.getFilter(), "<b>5 & 7");

        assertEquals("Няма намерени спирки за <b>5 & 7 в посока Гарата. Моля, опитайте с други критерии за търсене.",
                message.getText().toString());
    }
}
