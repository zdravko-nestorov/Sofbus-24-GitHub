package bg.znestorov.sofbus24.favorites;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.entity.SortTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;

/**
 * Tests with the search in the favourites
 */
@RunWith(RobolectricTestRunner.class)
public class FavouritesStationAdapterTest {

    @Test
    public void search_bySpellings() throws Exception {
        for (String language : new String[]{"bg", "en"}) {
            Activity activity = TestSupport.createActivityWithStationsDb();
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            FavouritesDataSource favourites = new FavouritesDataSource(activity);
            favourites.open();
            favourites.deleteAllStations();
            add(favourites, "1287", "ЗАСЛОН БАЙ КРЪСТЬО");
            add(favourites, "2698", "SLAVEJKOV");
            add(favourites, "0682", "Вкъщи");
            List<StationEntity> rows = favourites.getAllStationsSorted(SortTypeEnum.CUSTOM);
            favourites.close();
            FavouritesStationAdapter adapter = new FavouritesStationAdapter(activity, false,
                    new View(activity), null, rows);

            for (String text : new String[]{"Krastyo", "krystjo", "кръстьо", "1287"}) {
                assertEquals(language + " " + text, Arrays.asList("1287"), search(adapter, text));
            }
            assertEquals(language, Arrays.asList("0682"), search(adapter, "vkashti"));
            assertEquals(language, Arrays.asList("0682"), search(adapter, "vkyshti"));
            assertEquals(language, Arrays.asList("2698"), search(adapter, "slavejkov"));
            // Only the English application turns the typed Cyrillic text into the old spelling
            assertEquals(language, language.equals("en") ? Arrays.asList("2698") : new ArrayList<String>(),
                    search(adapter, "славейков"));
        }
    }

    @Test
    public void metroStation_isShownWithoutTheWordInTheEnglishApp() {
        Activity activity = TestSupport.createActivity();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        String name = TranslatorCyrillicToLatin.translate(activity, "МЕТРОСТАНЦИЯ СЕРДИКА");
        List<StationEntity> rows = Collections.singletonList(
                new StationEntity("1", "2965", name, "42.7", "23.3", VehicleTypeEnum.METRO1, ""));

        View row = new FavouritesStationAdapter(activity, false, new View(activity), null, rows)
                .getView(0, null, null);

        TextView shown = row.findViewById(R.id.favourites_item_station_name);
        assertEquals("SERDIKA", shown.getText().toString());
    }

    private static List<String> search(FavouritesStationAdapter adapter, String text) throws Exception {
        TestSupport.filter(adapter.getFilter(), text);

        List<String> numbers = new ArrayList<>();
        for (int i = 0; i < adapter.getCount(); i++) {
            numbers.add(adapter.getItem(i).getNumber());
        }
        return numbers;
    }

    private static void add(FavouritesDataSource favourites, String number, String name) {
        favourites.createStation(new StationEntity("1", number, name, "42.7", "23.3", VehicleTypeEnum.BTT, ""));
    }
}
