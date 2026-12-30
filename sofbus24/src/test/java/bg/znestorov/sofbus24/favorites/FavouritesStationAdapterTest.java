package bg.znestorov.sofbus24.favorites;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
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
import bg.znestorov.sofbus24.utils.TranslatorLatinToCyrillic;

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

    /**
     * The ending is not in the name, but it can still be typed in the search
     */
    @Test
    public void search_byTheEnding() throws Exception {
        for (String language : new String[]{"bg", "en"}) {
            Activity activity = TestSupport.createActivityWithStationsDb();
            FavouritesDataSource favourites = new FavouritesDataSource(activity);
            favourites.open();
            favourites.deleteAllStations();
            add(favourites, "2696", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ");
            add(favourites, "1287", "ПЛ. ОРЛОВ МОСТ");
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            favourites.close();
            FavouritesStationAdapter adapter = new FavouritesStationAdapter(activity, false,
                    new View(activity), null, load(activity));
            adapter.getView(0, null, null);

            for (String text : new String[]{"по желание", "po zhelanie"}) {
                assertEquals(language + " " + text, Arrays.asList("2696"), search(adapter, text));
            }
        }
    }

    /**
     * The ending is left out only when the saved name is the name of the stop, also as a previous version
     * turned it back from Latin. A name that the user wrote is shown as it is
     */
    @Test
    public void onRequest_onlyTheNameOfTheStopLosesTheEnding() {
        for (String language : new String[]{"bg", "en"}) {
            Activity activity = TestSupport.createActivityWithStationsDb();

            // A stop whose name is not the same after it is turned into Latin and back
            String number = null;
            String name = null;
            String turnedBack = null;
            for (String row : TestSupport.query(activity, "SELECT STAT_NUMBER || '|' || STAT_NAME FROM SOF_STAT "
                    + "WHERE STAT_NAME LIKE '%- ПО ЖЕЛАНИЕ' ORDER BY STAT_NUMBER")) {
                number = row.substring(0, row.indexOf('|'));
                name = row.substring(row.indexOf('|') + 1);
                turnedBack = TranslatorLatinToCyrillic.translate(activity,
                        TranslatorCyrillicToLatin.translateAsBefore(name));
                if (!turnedBack.equalsIgnoreCase(name)) {
                    break;
                }
            }
            assertFalse(name, turnedBack.equalsIgnoreCase(name));

            FavouritesDataSource favourites = new FavouritesDataSource(activity);
            favourites.open();
            favourites.deleteAllStations();
            add(favourites, "2696", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ");
            add(favourites, "1287", "Баба - по желание");
            add(favourites, number, turnedBack);
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
            favourites.close();
            List<String> saved = getSavedNames(activity);

            FavouritesStationAdapter adapter = new FavouritesStationAdapter(activity, false,
                    new View(activity), null, load(activity));
            boolean english = language.equals("en");
            assertRow(adapter, 0, english ? "RAZKLONA ZA DRAGALEVSKI MANASTIR"
                    : "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР", true);
            assertRow(adapter, 1, english ? "Baba - po zhelanie" : "Баба - по желание", false);
            String expected = english
                    ? TranslatorCyrillicToLatin.translate(activity, name.substring(0, name.lastIndexOf(" - ")))
                    : turnedBack.substring(0, turnedBack.lastIndexOf(" - "));
            assertRow(adapter, 2, expected, true);

            assertEquals(saved, getSavedNames(activity));
        }
    }

    private static void assertRow(FavouritesStationAdapter adapter, int position, String name, boolean onRequest) {
        View row = adapter.getView(position, null, null);
        String line = ((TextView) row.findViewById(R.id.favourites_item_station_number)).getText().toString();

        assertEquals(name, ((TextView) row.findViewById(R.id.favourites_item_station_name)).getText().toString());
        assertEquals(line, onRequest, line.endsWith(" \u00b7 "
                + row.getContext().getString(R.string.app_station_on_request)));
        assertEquals(line, onRequest, line.contains("\u00b7"));
    }

    /**
     * The language is read when the data source is created
     */
    private static List<StationEntity> load(Activity activity) {
        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        List<StationEntity> stations = favourites.getAllStationsSorted(SortTypeEnum.CUSTOM);
        favourites.close();
        return stations;
    }

    private static List<String> getSavedNames(Activity activity) {
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(
                activity.getDatabasePath("favourites.db").getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = database.rawQuery("SELECT name FROM favourites ORDER BY id", null)) {
            List<String> names = new ArrayList<>();
            while (cursor.moveToNext()) {
                names.add(cursor.getString(0));
            }
            return names;
        }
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

    @Test
    public void picture_isDescribedOnlyWithTheNumberInTheBrackets() {
        Activity activity = TestSupport.createActivity();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putBoolean(Constants.PREFERENCE_KEY_FAVOURITES_EXPANDED, true).commit();
        List<StationEntity> rows = new ArrayList<>();
        rows.add(new StationEntity("1", "1287", "ПЛ. ОРЛОВ МОСТ", "42.7", "23.3", VehicleTypeEnum.BTT, ""));
        rows.add(new StationEntity("2", "102911", "СЕРДИКА", "42.7", "23.3", VehicleTypeEnum.METRO1, ""));
        FavouritesStationAdapter adapter = new FavouritesStationAdapter(activity, false, new View(activity), null, rows);

        assertEquals("ПЛ. ОРЛОВ МОСТ (1287) - Google Street View изображение", getPictureDescription(adapter, 0));
        assertEquals("СЕРДИКА (102911) - Google Street View изображение", getPictureDescription(adapter, 1));
    }

    private static String getPictureDescription(FavouritesStationAdapter adapter, int position) {
        return String.valueOf(adapter.getView(position, null, null)
                .findViewById(R.id.favourites_item_bg_image).getContentDescription());
    }
}
