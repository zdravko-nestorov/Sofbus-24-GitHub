package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;
import android.preference.PreferenceManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.OrderTypeEnum;
import bg.znestorov.sofbus24.entity.PositionTypeEnum;
import bg.znestorov.sofbus24.entity.SortTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;
import bg.znestorov.sofbus24.utils.TranslatorLatinToCyrillic;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

@RunWith(RobolectricTestRunner.class)
public class FavouritesDataSourceTest {

    private static final String DATE = "10.05.2026, 10:00";

    private Activity activity;
    private FavouritesDataSource favourites;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        favourites = new FavouritesDataSource(activity);
        favourites.open();
    }

    @After
    public void tearDown() {
        favourites.close();
    }

    /**
     * The database with all stations can not be opened, for example when there is no free space for it
     */
    @Test
    public void noStationsDatabase_theFavouritesAreShownWithTheirSavedNames() {
        assertTrue(activity.deleteDatabase(Sofbus24SQLite.DB_NAME));
        assertTrue(activity.getDatabasePath(Sofbus24SQLite.DB_NAME).mkdir());

        // With and without coordinates
        assertNotNull(favourites.createStation(
                new StationEntity("1", "1287", "ПЛ. ОРЛОВ МОСТ", "42.7", "23.3", VehicleTypeEnum.BTT, "")));
        assertNotNull(favourites.createStation(
                new StationEntity("2", "0682", "Ж.К. ОВЧА КУПЕЛ-2", "", "", VehicleTypeEnum.BTT, "")));

        List<String> names = new ArrayList<>();
        for (StationEntity station : favourites.getAllStationsSorted(SortTypeEnum.CUSTOM)) {
            names.add(station.getName());
        }
        assertEquals(Arrays.asList("ПЛ. ОРЛОВ МОСТ", "Ж.К. ОВЧА КУПЕЛ-2"), names);
    }

    @Test
    public void createStation_goesToTheEnd() {
        add("1287", "ПЛ. ОРЛОВ МОСТ");
        add("0682", "Ж.К. ОВЧА КУПЕЛ-2");

        assertEquals(Arrays.asList("ПЛ. ОРЛОВ МОСТ", "Ж.К. ОВЧА КУПЕЛ-2"), getNames(SortTypeEnum.CUSTOM));
        assertEquals(Arrays.asList(1, 2), getPositions());
        assertEquals("0682", favourites.getStation("0682").getNumber());
        assertEquals(VehicleTypeEnum.BTT, favourites.getStation("0682").getType());
    }

    @Test
    public void search_apostropheInTheName() {
        add("1287", "Кафе О'Нийл");
        add("0682", "Ж.К. ОВЧА КУПЕЛ-2");

        List<StationEntity> found = favourites.getStationsViaSearch("о'нийл");
        assertEquals(1, found.size());
        assertEquals("1287", found.get(0).getNumber());
        assertEquals(1, favourites.getStationsViaSearch("кафе%нийл").size());
        assertEquals(1, favourites.getStationsViaSearch("овча_купел").size());
    }

    @Test
    public void createStation_theSameStationIsNotAddedTwice() {
        add("1287", "ПЛ. ОРЛОВ МОСТ");

        assertNull(favourites.createStation(createStation("1287", "Друго име", DATE, DATE, 0)));
        assertEquals(Collections.singletonList("ПЛ. ОРЛОВ МОСТ"), getNames(SortTypeEnum.CUSTOM));
    }

    @Test
    public void createStation_missingCoordinatesAreTakenFromTheStationsDatabase() {
        StationEntity station = createStation("1287", "ПЛ. ОРЛОВ МОСТ", DATE, DATE, 0);
        station.setLat(null);
        station.setLon(null);
        favourites.createStation(station);

        assertEquals("42.689337378", favourites.getStation("1287").getLat());
        assertEquals("23.3389001392", favourites.getStation("1287").getLon());
    }

    @Test
    public void sort_alphabetical() {
        add("1", "СЕЛО БАЛША");
        add("2", "АЛБЕНА");
        add("3", "ЯЗ. ИСКЪР");
        add("4", "Ж.К. ЛЮЛИН-5");

        List<String> expected = Arrays.asList("АЛБЕНА", "Ж.К. ЛЮЛИН-5", "СЕЛО БАЛША", "ЯЗ. ИСКЪР");
        assertEquals(expected, getNames(SortTypeEnum.ALPHABETICAL_ASC));
        assertEquals(reverse(expected), getNames(SortTypeEnum.ALPHABETICAL_DESC));
    }

    @Test
    public void sort_alphabeticalWithSmallCyrillicLetters() {
        add("1", "ВИТОША");
        add("2", "алея Яворов");
        add("3", "Борово");
        add("4", "гара Искър");

        List<String> expected = Arrays.asList("алея Яворов", "Борово", "ВИТОША", "гара Искър");
        assertEquals(expected, getNames(SortTypeEnum.ALPHABETICAL_ASC));
        assertEquals(reverse(expected), getNames(SortTypeEnum.ALPHABETICAL_DESC));
    }

    @Test
    public void sort_dateAddedInOneMonth() {
        add("1", "ВТОРА", "10.05.2026, 10:00", DATE, 0);
        add("2", "ПЪРВА", "09.05.2026, 23:59", DATE, 0);
        add("3", "ТРЕТА", "10.05.2026, 10:01", DATE, 0);

        List<String> expected = Arrays.asList("ПЪРВА", "ВТОРА", "ТРЕТА");
        assertEquals(expected, getNames(SortTypeEnum.DATE_ADDED_ASC));
        assertEquals(reverse(expected), getNames(SortTypeEnum.DATE_ADDED_DESC));
    }

    @Test
    public void sort_dateAddedInDifferentMonthsAndYears() {
        add("1", "ТРЕТА", "02.03.2026, 10:00", DATE, 0);
        add("2", "ПЪРВА", "31.12.2024, 10:00", DATE, 0);
        add("3", "ЧЕТВЪРТА", "01.11.2026, 10:00", DATE, 0);
        add("4", "ВТОРА", "15.01.2026, 10:00", DATE, 0);

        List<String> expected = Arrays.asList("ПЪРВА", "ВТОРА", "ТРЕТА", "ЧЕТВЪРТА");
        assertEquals(expected, getNames(SortTypeEnum.DATE_ADDED_ASC));
        assertEquals(reverse(expected), getNames(SortTypeEnum.DATE_ADDED_DESC));
    }

    @Test
    public void sort_dateLastAccessInOneMonth() {
        add("1", "ВТОРА", DATE, "10.05.2026, 10:00", 0);
        add("2", "ПЪРВА", DATE, "09.05.2026, 23:59", 0);
        add("3", "ТРЕТА", DATE, "10.05.2026, 10:01", 0);

        List<String> expected = Arrays.asList("ПЪРВА", "ВТОРА", "ТРЕТА");
        assertEquals(expected, getNames(SortTypeEnum.DATE_LAST_ACCESS_ASC));
        assertEquals(reverse(expected), getNames(SortTypeEnum.DATE_LAST_ACCESS_DESC));
    }

    @Test
    public void sort_dateLastAccessInDifferentMonthsAndYears() {
        add("1", "ТРЕТА", DATE, "02.03.2026, 10:00", 0);
        add("2", "ПЪРВА", DATE, "31.12.2024, 10:00", 0);
        add("3", "ЧЕТВЪРТА", DATE, "01.11.2026, 10:00", 0);
        add("4", "ВТОРА", DATE, "15.01.2026, 10:00", 0);

        List<String> expected = Arrays.asList("ПЪРВА", "ВТОРА", "ТРЕТА", "ЧЕТВЪРТА");
        assertEquals(expected, getNames(SortTypeEnum.DATE_LAST_ACCESS_ASC));
        assertEquals(reverse(expected), getNames(SortTypeEnum.DATE_LAST_ACCESS_DESC));
    }

    @Test
    public void sort_dateThatCannotBeRead() {
        add("1", "ВТОРА", "15.01.2026, 10:00", "15.01.2026, 10:00", 0);
        add("2", "ПЪРВА", "31.12.2024, 10:00", "31.12.2024, 10:00", 0);
        add("3", "ДУМА", "вчера", "вчера", 0);
        add("4", "ИНТЕРВАЛ", " ", " ", 0);

        for (SortTypeEnum sortType : Arrays.asList(SortTypeEnum.DATE_ADDED_ASC, SortTypeEnum.DATE_ADDED_DESC,
                SortTypeEnum.DATE_LAST_ACCESS_ASC, SortTypeEnum.DATE_LAST_ACCESS_DESC)) {
            List<String> names = getNames(sortType);
            assertEquals(sortType.name(), 4, names.size());

            // The good dates keep their order
            boolean isAscending = sortType == SortTypeEnum.DATE_ADDED_ASC
                    || sortType == SortTypeEnum.DATE_LAST_ACCESS_ASC;
            assertEquals(sortType.name(), isAscending, names.indexOf("ПЪРВА") < names.indexOf("ВТОРА"));
        }
    }

    @Test
    public void sort_doesNotChangeTheSavedData() {
        add("1", "ВИТОША", "02.03.2026, 10:00", "01.11.2026, 10:00", 3);
        add("2", "алея Яворов", "31.12.2024, 10:00", "02.03.2026, 10:00", 1);
        for (SortTypeEnum sortType : SortTypeEnum.values()) {
            favourites.getAllStationsSorted(sortType);
        }

        assertEquals(Arrays.asList("ВИТОША", "алея Яворов"), getSavedNames());
        assertEquals(Arrays.asList(1, 2), getPositions());
        assertEquals("02.03.2026, 10:00", favourites.getStation("1").getDateAdded());
        assertEquals("01.11.2026, 10:00", favourites.getStation("1").getDateLastAccess());
    }

    @Test
    public void sort_usageCount() {
        add("1", "ДВА ПЪТИ", DATE, DATE, 2);
        add("2", "ДЕСЕТ ПЪТИ", DATE, DATE, 10);
        add("3", "ЕДИН ПЪТ", DATE, DATE, 1);

        List<String> expected = Arrays.asList("ЕДИН ПЪТ", "ДВА ПЪТИ", "ДЕСЕТ ПЪТИ");
        assertEquals(expected, getNames(SortTypeEnum.USAGE_COUNT_ASC));
        assertEquals(reverse(expected), getNames(SortTypeEnum.USAGE_COUNT_DESC));
    }

    @Test
    public void sort_customAndTheTypesWithoutDirectionUseThePosition() {
        add("3", "В", "03.05.2026, 10:00", "03.05.2026, 10:00", 3);
        add("1", "А", "01.05.2026, 10:00", "01.05.2026, 10:00", 1);
        add("2", "Б", "02.05.2026, 10:00", "02.05.2026, 10:00", 2);

        for (SortTypeEnum sortType : Arrays.asList(SortTypeEnum.CUSTOM, SortTypeEnum.ALPHABETICAL,
                SortTypeEnum.DATE_ADDED, SortTypeEnum.DATE_LAST_ACCESS, SortTypeEnum.USAGE_COUNT)) {
            assertEquals(sortType.name(), Arrays.asList("В", "А", "Б"), getNames(sortType));
        }
    }

    @Test
    public void rename_changesOnlyTheName() {
        addThree();
        StationEntity station = favourites.getStation("2");
        station.setName("Вкъщи, до ъгъла");
        favourites.updateStation(station);

        assertEquals(Arrays.asList("ПЪРВА", "Вкъщи, до ъгъла", "ТРЕТА"), getNames(SortTypeEnum.CUSTOM));
        assertEquals(Arrays.asList(1, 2, 3), getPositions());
        assertEquals(DATE, favourites.getStation("2").getDateAdded());
        assertEquals("42.7", favourites.getStation("2").getLat());
        assertEquals("23.3", favourites.getStation("2").getLon());
    }

    @Test
    public void reorder_upAndDown() {
        addThree();

        favourites.reorderStations(favourites.getStation("1"), OrderTypeEnum.DOWN);
        assertEquals(Arrays.asList("ВТОРА", "ПЪРВА", "ТРЕТА"), getNames(SortTypeEnum.CUSTOM));

        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.UP);
        assertEquals(Arrays.asList("ВТОРА", "ТРЕТА", "ПЪРВА"), getNames(SortTypeEnum.CUSTOM));
        assertEquals(Arrays.asList(1, 2, 3), getPositions());
    }

    @Test
    public void reorder_theFirstCannotGoUpAndTheLastCannotGoDown() {
        addThree();
        favourites.reorderStations(favourites.getStation("1"), OrderTypeEnum.UP);
        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.DOWN);

        assertEquals(Arrays.asList("ПЪРВА", "ВТОРА", "ТРЕТА"), getNames(SortTypeEnum.CUSTOM));
    }

    @Test
    public void reorder_firstAndLast() {
        addThree();

        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.FIRST);
        assertEquals(Arrays.asList("ТРЕТА", "ПЪРВА", "ВТОРА"), getNames(SortTypeEnum.CUSTOM));

        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.LAST);
        assertEquals(Arrays.asList("ПЪРВА", "ВТОРА", "ТРЕТА"), getNames(SortTypeEnum.CUSTOM));
        assertEquals(Arrays.asList(1, 2, 3), getPositions());
    }

    @Test
    public void reorder_stationThatIsNotInFavourites() {
        addThree();
        favourites.reorderStations(createStation("9", "ДЕВЕТА", DATE, DATE, 0), OrderTypeEnum.FIRST);

        assertEquals(Arrays.asList("ПЪРВА", "ВТОРА", "ТРЕТА"), getNames(SortTypeEnum.CUSTOM));
    }

    @Test
    public void reorder_missingNeighbour() {
        addThree();
        StationEntity second = favourites.getStation("2");
        second.setPosition(5);
        favourites.updateStation(second);

        // The positions are 1, 3 and 5
        favourites.reorderStations(favourites.getStation("1"), OrderTypeEnum.DOWN);
        assertEquals(Arrays.asList("ТРЕТА", "ПЪРВА", "ВТОРА"), getNames(SortTypeEnum.CUSTOM));
    }

    @Test
    public void reorder_gapsInThePositions() {
        addThree();
        setPositions(2, 5, 9);
        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.UP);
        assertEquals(Arrays.asList("ПЪРВА", "ТРЕТА", "ВТОРА"), getNames(SortTypeEnum.CUSTOM));

        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.UP);
        assertEquals(Arrays.asList("ТРЕТА", "ПЪРВА", "ВТОРА"), getNames(SortTypeEnum.CUSTOM));

        // It is the first one, although its position is not 1
        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.UP);
        assertEquals(Arrays.asList("ТРЕТА", "ПЪРВА", "ВТОРА"), getNames(SortTypeEnum.CUSTOM));

        favourites.reorderStations(favourites.getStation("2"), OrderTypeEnum.DOWN);
        assertEquals(Arrays.asList("ТРЕТА", "ПЪРВА", "ВТОРА"), getNames(SortTypeEnum.CUSTOM));
    }

    @Test
    public void delete_closesTheGapInThePositions() {
        addThree();
        favourites.deleteStation(favourites.getStation("2"));

        assertEquals(Arrays.asList("ПЪРВА", "ТРЕТА"), getNames(SortTypeEnum.CUSTOM));
        assertEquals(Arrays.asList(1, 2), getPositions());
        assertNull(favourites.getStation("2"));
    }

    @Test
    public void stationPosition() {
        add("1", "ПЪРВА");
        assertEquals(PositionTypeEnum.FIRST_AND_LAST, favourites.getStationPosition(favourites.getStation("1")));

        add("2", "ВТОРА");
        add("3", "ТРЕТА");
        assertEquals(PositionTypeEnum.FIRST, favourites.getStationPosition(favourites.getStation("1")));
        assertEquals(PositionTypeEnum.MEDIUM, favourites.getStationPosition(favourites.getStation("2")));
        assertEquals(PositionTypeEnum.LAST, favourites.getStationPosition(favourites.getStation("3")));
    }

    @Test
    public void stationPosition_withoutAStationOnTheFirstPosition() {
        addThree();
        setPositions(2, 5, 9);
        assertEquals(PositionTypeEnum.FIRST, favourites.getStationPosition(favourites.getStation("1")));
        assertEquals(PositionTypeEnum.MEDIUM, favourites.getStationPosition(favourites.getStation("2")));
        assertEquals(PositionTypeEnum.LAST, favourites.getStationPosition(favourites.getStation("3")));
    }

    @Test
    public void savedNames_areNotChangedByMovingOpeningAndDeleting() {
        addNamesOfTheUser();
        favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.FIRST);
        favourites.reorderStations(favourites.getStation("1"), OrderTypeEnum.DOWN);
        favourites.updateStationInfo(favourites.getStation("2"));
        favourites.deleteStation(favourites.getStation("4"));

        assertEquals(Arrays.asList("Office 5", "Вкъщи (до \"Пирогов\")", "БУЛ. КРЪСТЬО ПАСТУХОВ"), getSavedNames());
        assertEquals(1, favourites.getStation("2").getUsageCount());
    }

    @Test
    public void savedNames_areNotChangedByMovingInTheEnglishApp() {
        addNamesOfTheUser();
        openEnglishFavourites();
        favourites.reorderStations(favourites.getStation("4"), OrderTypeEnum.FIRST);

        assertEquals(Arrays.asList("ЧЕТВЪРТА", "БУЛ. КРЪСТЬО ПАСТУХОВ", "Вкъщи (до \"Пирогов\")", "Office 5"),
                getSavedNames());
    }

    /**
     * Both applications use one file, so the names must be the same after each action
     */
    @Test
    public void savedNames_areTheSameAfterEachActionInBothLanguages() {
        String[] names = {"БУЛ. КРЪСТЬО ПАСТУХОВ", "Вкъщи (до \"Пирогов\")", "Office 5", "Йога при Щерьо, ЙЮЯ",
                "Home sweet home", "МЕТРОСТАНЦИЯ F. J. CURIE", "ъгъл/Ъгъл", "Zhivko <b>&amp;</b> %s", "  до парка  ", "é 日本"};
        for (int i = 0; i < names.length; i++) {
            add(String.valueOf(i + 1), names[i]);
        }

        for (boolean isEnglish : new boolean[]{true, false, true}) {
            if (isEnglish) {
                openEnglishFavourites();
            } else {
                openBulgarianFavourites();
            }

            favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.DOWN);
            favourites.reorderStations(favourites.getStation("3"), OrderTypeEnum.UP);
            favourites.reorderStations(favourites.getStation("10"), OrderTypeEnum.FIRST);
            favourites.reorderStations(favourites.getStation("10"), OrderTypeEnum.LAST);
            for (StationEntity station : favourites.getAllStationsSorted(SortTypeEnum.CUSTOM)) {
                favourites.updateStationInfo(station);
            }
            add("11", "ЗА ИЗТРИВАНЕ");
            favourites.deleteStation(favourites.getStation("11"));

            assertEquals(Arrays.asList(names), getSavedNames());
        }
        assertEquals(3, favourites.getStation("5").getUsageCount());
    }

    @Test
    public void rename_inTheEnglishApp() {
        add("1", "БУЛ. КРЪСТЬО ПАСТУХОВ");
        add("2", "Вкъщи");
        add("3", "ТРЕТА");
        openEnglishFavourites();

        // The user writes a name with Latin and a name with Cyrillic letters
        for (String name : new String[]{"My home, y/j", "При Щерьо"}) {
            StationEntity station = favourites.getStation("2");
            station.setName(name);
            favourites.updateStation(station);

            assertEquals(Arrays.asList("БУЛ. КРЪСТЬО ПАСТУХОВ", name, "ТРЕТА"), getSavedNames());
        }

        // The user presses OK without a change of the name
        StationEntity station = favourites.getStation("2");
        assertEquals("Pri Shterjo", station.getName());
        favourites.updateStation(station);

        assertEquals(Arrays.asList("БУЛ. КРЪСТЬО ПАСТУХОВ", "При Щерьо", "ТРЕТА"), getSavedNames());
        assertEquals(DATE, favourites.getStation("2").getDateAdded());
    }

    /**
     * The window for the new name removes the spaces around it
     */
    /**
     * A name of the user is shown with the old spelling, so the official one is a new name
     */
    @Test
    public void rename_toTheOfficialSpellingInTheEnglishApp() {
        openBulgarianFavourites();
        add("1287", "Къща");
        add("0682", "ГАРА ЯНА");
        openFavourites("en");

        for (String[] names : new String[][]{{"1287", "Kyshta", "Kashta"}, {"0682", "GARA YANA", "Gara Yana"}}) {
            StationEntity station = favourites.getStation(names[0]);
            assertEquals(names[1], station.getName());
            station.setName(names[2]);
            favourites.updateStation(station);
            assertEquals(names[2], favourites.getStation(names[0]).getName());
        }
        assertEquals(Arrays.asList("Kashta", "Gara Yana"), getSavedNames());
    }

    @Test
    public void rename_sameNameWithoutTheSpacesAroundIt() {
        add("1", " Вкъщи ");
        openEnglishFavourites();
        StationEntity station = favourites.getStation("1");
        station.setName(station.getName().trim());
        favourites.updateStation(station);

        assertEquals("Вкъщи", getSavedNames().get(0).trim());
    }

    @Test
    public void createStation_inTheEnglishAppSavesTheOriginalName() {
        openEnglishFavourites();
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        StationEntity station = stations.getStation("2698");
        stations.close();
        assertEquals("ZASLON BAY KRASTYO - PO ZHELANIE", station.getName());

        StationEntity favourite = favourites.createStation(station);

        assertEquals("ZASLON BAY KRASTYO - PO ZHELANIE", favourite.getName());
        assertEquals(Collections.singletonList("ЗАСЛОН БАЙ КРЪСТЬО - ПО ЖЕЛАНИЕ"), getSavedNames());
    }

    /**
     * A favourite is found by its saved name in every spelling
     */
    @Test
    public void search_bySpellings() {
        add("1287", "БУЛ. ЦАР ОСВОБОДИТЕЛ");
        add("0682", "Вкъщи");
        add("2698", "SLAVEJKOV");
        add("1", "Office 5");

        openEnglishFavourites();
        assertEquals("1287", getFoundNumbers("Tsar Osvo"));
        assertEquals("1287", getFoundNumbers("car osvo"));
        assertEquals("1287", getFoundNumbers("цар осво"));
        assertEquals("0682", getFoundNumbers("vkashti"));
        assertEquals("0682", getFoundNumbers("vkyshti"));
        assertEquals("2698", getFoundNumbers("slavejkov"));
        assertEquals("0001", getFoundNumbers("office"));
        assertEquals("", getFoundNumbers("tsar asen"));

        openBulgarianFavourites();
        assertEquals("1287", getFoundNumbers("tsar"));
        assertEquals("0682", getFoundNumbers("вкъщи"));
    }

    private String getFoundNumbers(String text) {
        List<String> numbers = new ArrayList<>();
        for (StationEntity station : favourites.getStationsViaSearch(text)) {
            numbers.add(station.getNumber());
        }
        return TextUtils.join(",", numbers);
    }

    /**
     * The English application shows also the names of the user with Latin letters, but it never
     * saves them like that
     */
    @Test
    public void savedNames_areTheSameAfterEveryChangeInBothLanguages() {
        add("2698", "ЗАСЛОН БАЙ КРЪСТЬО - ПО ЖЕЛАНИЕ");
        add("1287", "Вкъщи, Кръстьо и Ия");
        add("0682", "ZASLON BAJ KRYSTJO");
        List<String> saved = getSavedNames();
        Collections.sort(saved);

        for (String language : new String[]{"en", "bg", "en", "bg"}) {
            openFavourites(language);
            for (StationEntity station : favourites.getAllStationsSorted(SortTypeEnum.CUSTOM)) {
                favourites.updateStationInfo(station);
                favourites.updateStation(station);
                favourites.reorderStations(station, OrderTypeEnum.LAST);
                // The rename dialog gives the shown name without the spaces around it
                station.setName(station.getName().trim());
                favourites.updateStation(station);

                // The order is changed, but not the names
                List<String> names = getSavedNames();
                Collections.sort(names);
                assertEquals(language, saved, names);
            }
        }
    }

    /**
     * The names of the special lines are written in the application, not only in the database
     */
    @Test
    public void createStation_nameThatIsNotInTheDatabaseIsSavedInCyrillic() {
        openEnglishFavourites();
        StationEntity station = createStation("2698",
                TranslatorCyrillicToLatin.translate(activity, "Заслон Кръстьо"), DATE, DATE, 0);
        station.setOriginalName("Заслон Кръстьо");

        favourites.createStation(station);

        assertEquals(Collections.singletonList("Заслон Кръстьо"), getSavedNames());
    }

    /**
     * These names are not the same after a conversion to Latin letters and back
     */
    /**
     * The previous versions of the English application turned the shown names back to Cyrillic, also
     * the Latin names that the user wrote
     */
    @Test
    public void favouritesOfThePreviousVersion_lookAndStayTheSame() {
        openBulgarianFavourites();
        String[][] favouritesOfTheOldVersion = {
                // Number, saved name, shown name in the English application
                {"2698", "ЗАСЛОН БАЙ КРЪСТЙО - ПО ЖЕЛАНИЕ", "ZASLON BAY KRASTYO - PO ZHELANIE"},
                {"1631", "МЕТРОСТАНЦИЯ ИСКЪРСКО ШОСЕ (5) (Ц)", "METROSTANTSIA ISKARSKO SHOSE (5) (C)"},
                {"1287", "Мъ хоме", "My home"},
                {"0682", "Йоб", "Job"},
                {"1", "Мъ оффице", "My office"},
                {"2", "При Кръстьо", "Pri Krystjo"},
                {"3", "BUL. KRYSTJO PASTUHOV", "BUL. KRYSTJO PASTUHOV"},
                {"4", "ШОП", "SHOP"},
                {"5", "Ж", "Zh"},
                {"6", "Юлия и Я", "Yuliya i Ya"},
                // A name of a stop that has another name in the newer stops
                {"0478", "ГАРА ЯНА", "GARA YANA"}};

        List<String> saved = new ArrayList<>();
        List<String> shown = new ArrayList<>();
        for (String[] favourite : favouritesOfTheOldVersion) {
            add(favourite[0], favourite[1]);
            saved.add(favourite[1]);
            shown.add(favourite[2]);
        }

        for (String language : new String[]{"en", "bg", "en"}) {
            openFavourites(language);

            List<String> expected = "bg".equals(language) ? saved : shown;
            assertEquals(language, expected, getNames(SortTypeEnum.CUSTOM));
            for (StationEntity station : favourites.getAllStationsSorted(SortTypeEnum.CUSTOM)) {
                favourites.updateStation(station);
            }
            assertEquals(language, saved, getSavedNames());
        }
    }

    @Test
    public void createStation_namesThatCannotBeConvertedBack() {
        openEnglishFavourites();
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        List<String> names = new ArrayList<>();
        try (Cursor cursor = new Sofbus24SQLite(activity).getReadableDatabase().rawQuery(
                "SELECT stat_number, stat_name FROM sof_stat", null)) {
            while (cursor.moveToNext()) {
                String name = cursor.getString(1);
                String shownName = TranslatorCyrillicToLatin.translate(activity, name);
                if (!name.equals(TranslatorLatinToCyrillic.translate(activity, shownName))) {
                    favourites.createStation(stations.getStation(cursor.getString(0)));
                    names.add(name);
                }
            }
        }
        stations.close();

        assertFalse(names.isEmpty());
        assertEquals(names, getSavedNames());
    }

    /**
     * The first versions of the application had only the first columns
     */
    @Test
    public void savedNames_areNotChangedByTheUpgradeOfAnOldDatabase() {
        for (String language : new String[]{"bg", "en"}) {
            favourites.close();
            activity.deleteDatabase("favourites.db");
            try (SQLiteDatabase oldDatabase = activity.openOrCreateDatabase("favourites.db", 0, null)) {
                oldDatabase.execSQL("CREATE TABLE favourites(id INTEGER PRIMARY KEY, name TEXT NOT NULL, "
                        + "latitude TEXT NOT NULL, longitude TEXT NOT NULL, codeo TEXT NOT NULL);");
                oldDatabase.execSQL("INSERT INTO favourites VALUES (1287, 'Вкъщи, Кръстьо', '42.7', '23.3', '')");
                oldDatabase.execSQL("INSERT INTO favourites VALUES (1628, 'BUL. KRYSTJO PASTUHOV', '42.7', '23.3', '')");
                oldDatabase.setVersion(2);
            }
            openFavourites(language);

            assertEquals(language, Arrays.asList("Вкъщи, Кръстьо", "BUL. KRYSTJO PASTUHOV"), getSavedNames());
        }
    }

    @Test
    @Config(shadows = OpenCounter.class)
    public void list_opensTheStationsDatabaseOnce() {
        addAHundred();

        for (SortTypeEnum sortType : SortTypeEnum.values()) {
            OpenCounter.count = 0;
            List<StationEntity> stations = favourites.getAllStationsSorted(sortType);

            assertEquals(100, stations.size());
            assertTrue(sortType + ": " + OpenCounter.count, OpenCounter.count <= 1);
        }

        OpenCounter.count = 0;
        assertEquals(100, favourites.getStationsViaSearch("").size());
        assertTrue("search: " + OpenCounter.count, OpenCounter.count <= 1);
    }

    @Test
    @Config(shadows = OpenCounter.class)
    public void reorder_opensTheStationsDatabaseOnlySeveralTimes() {
        addAHundred();

        for (OrderTypeEnum orderType : OrderTypeEnum.values()) {
            StationEntity station = favourites.getAllStationsSorted(SortTypeEnum.CUSTOM).get(50);
            OpenCounter.count = 0;
            favourites.reorderStations(station, orderType);

            assertTrue(orderType + ": " + OpenCounter.count, OpenCounter.count <= 3);
        }
    }

    @Test
    public void list_theTypesAreFromTheStationsDatabase() {
        add("1287", "ПЛ. ОРЛОВ МОСТ");
        add("100312", "МЕТРОСТАНЦИЯ");
        add("9999", "НЯМА ТАКАВА СПИРКА");

        List<VehicleTypeEnum> types = new ArrayList<>();
        for (StationEntity station : favourites.getAllStationsSorted(SortTypeEnum.CUSTOM)) {
            types.add(station.getType());
        }
        assertEquals(Arrays.asList(VehicleTypeEnum.BTT, VehicleTypeEnum.METRO, VehicleTypeEnum.BTT), types);
    }

    @Test
    public void list_theStationsDatabaseIsClosedAfterIt() {
        add("1287", "ПЛ. ОРЛОВ МОСТ");
        int openCount = ReflectionHelpers.getStaticField(Sofbus24DatabaseUtils.class, "dbCounter");
        favourites.getAllStationsSorted(SortTypeEnum.CUSTOM);
        favourites.getStationsViaSearch("1287");

        assertEquals(openCount, (int) ReflectionHelpers.getStaticField(Sofbus24DatabaseUtils.class, "dbCounter"));
    }

    /**
     * Save the first 100 stations as favourites
     */
    private void addAHundred() {
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        for (StationEntity station : stations.getAllStations().subList(0, 100)) {
            assertNotNull(favourites.createStation(station));
        }
        stations.close();
    }

    /**
     * Counts how many times the database with the stations is really opened (not at all, if it is
     * already open)
     */
    @Implements(Sofbus24DatabaseUtils.class)
    public static class OpenCounter {

        static int count;

        @Implementation
        protected static SQLiteDatabase openDb(Sofbus24SQLite dbHelper, SQLiteDatabase database) {
            if (database == null || !database.isOpen()) {
                count++;
            }

            return Shadow.directlyOn(Sofbus24DatabaseUtils.class, "openDb",
                    ClassParameter.from(Sofbus24SQLite.class, dbHelper),
                    ClassParameter.from(SQLiteDatabase.class, database));
        }
    }

    private void openEnglishFavourites() {
        openFavourites("en");
    }

    private void openBulgarianFavourites() {
        openFavourites("bg");
    }

    private void openFavourites(String language) {
        favourites.close();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        favourites = new FavouritesDataSource(activity);
        favourites.open();
    }

    private void addThree() {
        add("1", "ПЪРВА");
        add("2", "ВТОРА");
        add("3", "ТРЕТА");
    }

    /**
     * Change the positions of the first favourites
     */
    private void setPositions(int... positions) {
        for (int i = 0; i < positions.length; i++) {
            StationEntity station = favourites.getStation(String.valueOf(i + 1));
            station.setPosition(positions[i]);
            favourites.updateStation(station);
        }
    }

    private void addNamesOfTheUser() {
        add("1", "БУЛ. КРЪСТЬО ПАСТУХОВ");
        add("2", "Вкъщи (до \"Пирогов\")");
        add("3", "Office 5");
        add("4", "ЧЕТВЪРТА");
    }

    private void add(String number, String name) {
        add(number, name, DATE, DATE, 0);
    }

    private void add(String number, String name, String dateAdded, String dateLastAccess, int usageCount) {
        assertNotNull(favourites.createStation(createStation(number, name, dateAdded, dateLastAccess, usageCount)));
    }

    private static StationEntity createStation(String number, String name, String dateAdded,
                                               String dateLastAccess, int usageCount) {
        StationEntity station = new StationEntity("1", number, name, "42.7", "23.3", VehicleTypeEnum.BTT, "");
        station.setDateAdded(dateAdded);
        station.setDateLastAccess(dateLastAccess);
        station.setUsageCount(usageCount);
        return station;
    }

    private List<String> getNames(SortTypeEnum sortType) {
        List<String> names = new ArrayList<>();
        for (StationEntity station : favourites.getAllStationsSorted(sortType)) {
            names.add(station.getName());
        }
        return names;
    }

    private List<Integer> getPositions() {
        List<Integer> positions = new ArrayList<>();
        for (StationEntity station : favourites.getAllStationsSorted(SortTypeEnum.CUSTOM)) {
            positions.add(station.getPosition());
        }
        return positions;
    }

    /**
     * Read the names directly from the database, in the order of the positions
     */
    private List<String> getSavedNames() {
        List<String> names = new ArrayList<>();
        try (FavouritesSQLite dbHelper = new FavouritesSQLite(activity);
             Cursor cursor = dbHelper.getReadableDatabase().rawQuery(
                     "SELECT name FROM favourites ORDER BY position", null)) {
            while (cursor.moveToNext()) {
                names.add(cursor.getString(0));
            }
        }
        return names;
    }

    private static List<String> reverse(List<String> list) {
        List<String> reversed = new ArrayList<>(list);
        Collections.reverse(reversed);
        return reversed;
    }

    /**
     * Reported in Google Play: "no such column: codeo". The upgrade must not lose the favourites
     */
    @Test
    public void favourites_areKeptByTheUpgradeOfADatabaseWithoutTheColumnCodeo() {
        for (String columns : new String[]{"", ", date_added TEXT, date_last_access TEXT, usage_count INTEGER, position INTEGER"}) {
            favourites.close();
            activity.deleteDatabase("favourites.db");
            try (SQLiteDatabase oldDatabase = activity.openOrCreateDatabase("favourites.db", 0, null)) {
                oldDatabase.execSQL("CREATE TABLE favourites(id INTEGER PRIMARY KEY, name TEXT NOT NULL, "
                        + "latitude TEXT NOT NULL, longitude TEXT NOT NULL" + columns + ");");
                oldDatabase.execSQL("INSERT INTO favourites(id, name, latitude, longitude) VALUES (1287, 'Вкъщи', '42.7', '23.3')");
                oldDatabase.execSQL("INSERT INTO favourites(id, name, latitude, longitude) VALUES (1628, 'Работа', '42.8', '23.4')");
                oldDatabase.setVersion(2);
            }
            openFavourites("bg");

            assertEquals(columns, Arrays.asList("Вкъщи", "Работа"), getSavedNames());
            assertEquals(columns, "42.8", favourites.getStation("1628").getLat());
            add("0682", "Ж.К. ОВЧА КУПЕЛ-2");
            assertEquals(columns, 3, favourites.getAllStationsSorted(SortTypeEnum.CUSTOM).size());
        }
    }

    /**
     * Android copies the whole folder with the databases. The last changes can be only in the "-wal" file, so
     * a copy without it would lose them
     */
    @Test
    public void copyOfTheFolder_needsTheWalFile() throws Exception {
        File source = activity.getDatabasePath("favourites.db");
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(source.getPath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)) {
            database.rawQuery("PRAGMA wal_autocheckpoint = 0", null).close();
            database.execSQL("INSERT INTO favourites VALUES (1287, 'Вкъщи', '42.7', '23.3', '', '', '', 0, 1)");
            assertTrue(new File(source.getPath() + "-wal").length() > 0);

            for (String[] files : new String[][]{{"", "-wal", "-shm"}, {"", "-wal"}, {""}}) {
                File folder = Files.createTempDirectory("copy").toFile();
                for (String file : files) {
                    Files.copy(Paths.get(source.getPath() + file), new File(folder, "favourites.db" + file).toPath());
                }
                try (SQLiteDatabase copy = SQLiteDatabase.openDatabase(folder + "/favourites.db", null,
                        SQLiteDatabase.OPEN_READWRITE);
                     Cursor cursor = copy.rawQuery("SELECT name FROM favourites", null)) {
                    assertEquals(Arrays.toString(files), files.length > 1 ? 1 : 0, cursor.getCount());
                }
            }
        }
    }
}
