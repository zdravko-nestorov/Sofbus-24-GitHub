package bg.znestorov.sofbus24.favorites;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.preference.PreferenceManager;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.history.HistoryAdapter;
import bg.znestorov.sofbus24.history.HistoryEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The lines of a row of a list of stops, lines or arrivals are together in the middle of the row, and so
 * are its star and buttons. It is measured on the drawn letters: from the top of the row to the top of the
 * capital letters of the first line, and from the baseline of the last drawn line to the bottom of the row
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RowsCentringTest {

    private static final double LIMIT = 1.0;

    private static final String[] SIZES = {"w360dp-h640dp", "w411dp-h891dp", "sw600dp-w600dp-h960dp",
            "sw800dp-w800dp-h1280dp"};
    private static final int[] COLUMNS = {1, 1, 2, 3};
    private static final String[] DENSITIES = {"mdpi", "xhdpi", "420dpi"};
    private static final float[] LARGE_FONTS = {1.3f, 2};

    // Capital letters and digits with a flat top or bottom, then all the others without tails
    private static final String FLAT_TOP = "БВГЕИКМНПРТШBDEFHIKLMNPRTZ157";
    private static final String TOP = "АБВГДЕЖЗИКЛМНОПРСТУФХЦЧШЩЪЮЯABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final String FLAT_BOTTOM = "1247БВЕИКМНПТШHIKLMNTинклпт";
    private static final String BOTTOM = "0123456789АБВГЕЖЗИКЛМНОПРСТУФХЧШЪЮЯABCDEFGHIKLMNOPRSTUVWXYZ"
            + "абвгежзиклмнопстхчшъюяabcdefhiklmnorstuvwxz";

    private final Map<String, Double> largest = new LinkedHashMap<>();
    private final Map<String, String> places = new LinkedHashMap<>();
    private final List<String> failures = new ArrayList<>();

    @Test
    public void normalFont() {
        for (String density : DENSITIES) {
            for (int size = 0; size < SIZES.length; size++) {
                for (String language : new String[]{"bg", "en"}) {
                    for (boolean isNight : new boolean[]{false, true}) {
                        measure(size, language, isNight, density, 1);
                    }
                }
            }
        }
        report();
    }

    @Test
    public void largeFont() {
        for (float fontScale : LARGE_FONTS) {
            for (int size = 0; size < SIZES.length; size++) {
                for (String language : new String[]{"bg", "en"}) {
                    measure(size, language, false, "mdpi", fontScale);
                }
            }
        }
        report();
    }

    private void report() {
        for (String name : largest.keySet()) {
            System.out.printf(Locale.ENGLISH, "LARGEST %-48s %.2f at %s%n", name, largest.get(name),
                    places.get(name));
        }
        assertTrue(failures.size() + " differences: " + failures.subList(0, Math.min(20, failures.size())),
                failures.isEmpty());
    }

    private void measure(int size, String language, boolean isNight, String density, float fontScale) {
        RuntimeEnvironment.setQualifiers(language + "-" + SIZES[size] + "-port-" + (isNight ? "night" : "notnight")
                + "-" + density);
        RuntimeEnvironment.setFontScale(fontScale);
        Activity activity = createActivity(COLUMNS[size], language, isNight);

        String kind = "density " + activity.getResources().getDisplayMetrics().density + " font " + fontScale;
        String place = SIZES[size] + " " + language + (isNight ? " dark" : "");

        for (ListOfStops list : getLists(activity, COLUMNS[size])) {
            Set<String> names = new LinkedHashSet<>();
            Set<Integer> lineCounts = new LinkedHashSet<>();
            View row = null;
            for (int i = 0; i < list.adapter.getCount(); i++) {
                row = list.getRow(i, row);
                TextView name = row.findViewById(list.nameId);
                names.add(name.getText().toString().contains("\u2026") ? "cut"
                        : isSmaller(name) ? "smaller" : "normal");
                String about = place + " " + i + " " + name.getText();
                TextView last = row.findViewById(list.lastId);
                lineCounts.add(last.getLineCount());
                measureRow(list, row, list.title, kind, about);

                // A card of a grid is as high as the tallest one of its row
                if (i % 10 == 0 && list.isCard && COLUMNS[size] > 1) {
                    row.setMinimumHeight(row.getHeight() + 30);
                    layout(row, list.width);
                    measureRow(list, row, list.title + " taller card", kind, about);
                    row.setMinimumHeight(0);
                }
            }

            if (fontScale == 1 && size == 0) {
                if (list.title.equals("lines")) {
                    assertTrue(lineCounts.toString(), lineCounts.containsAll(Arrays.asList(1, 2, 3)));
                } else if (list.title.startsWith("arrivals")) {
                    assertTrue(lineCounts.toString(), lineCounts.containsAll(Arrays.asList(1, 2)));
                } else if (!list.title.startsWith("favourites")) {
                    assertTrue(list.title + " " + names, names.contains("smaller"));
                    assertTrue(list.title + " " + names, names.contains("cut"));
                }
            }
        }
    }

    private void measureRow(ListOfStops list, View row, String title, String kind, String about) {
        TextView name = row.findViewById(list.nameId);
        TextView last = row.findViewById(list.lastId);

        // The field of the texts of a favourite is its dark bar, on a tablet the part above the buttons
        Rect field = new Rect(0, 0, row.getWidth(), row.getHeight());
        boolean isFavourite = list.title.startsWith("favourites");
        boolean isTabletCard = false;
        if (isFavourite) {
            View texts = (View) name.getParent();
            isTabletCard = ((ViewGroup) row.findViewById(R.id.favourites_item_bar)).indexOfChild(texts) == 0;
            field = getBounds(row, isTabletCard ? texts : row.findViewById(R.id.favourites_item_bar));
        }

        double top = getBounds(row, name).top + getInkTop(name) - field.top;
        double bottom = field.bottom - getBounds(row, last).top - getInkBottom(last);
        String sizes = String.format(Locale.ENGLISH, " (above %.2f, below %.2f, row %d)", top, bottom,
                row.getHeight());
        check(title + " texts " + kind, Math.abs(top - bottom), about + sizes, kind);

        if (getBounds(row, last).bottom > row.getHeight() || last.getLayout().getHeight() > last.getHeight()) {
            failures.add(title + " cut at " + about);
        }

        // The type icon of the history and the picture of an arrival are beside the first two lines, the
        // line under them takes the whole width. The buttons of a card of a tablet are under the texts
        for (int buttonId : list.buttonIds) {
            View button = row.findViewById(buttonId);
            if (button.getVisibility() == View.VISIBLE && !isTabletCard) {
                Rect bounds = getBounds(row, button);
                // What is moved into the padding of the row is cut there
                if (((ViewGroup) row).getClipToPadding() && bounds.top < row.getPaddingTop()) {
                    failures.add(title + " cut picture at " + about + " " + bounds);
                }
                // The buttons of a favourite are in its dark bar, which is at the bottom of the picture
                double middle = isFavourite ? field.exactCenterY() : row.getHeight() / 2.0;
                double difference = Math.abs(bounds.exactCenterY() - middle);
                if (list.title.equals("history") || list.title.startsWith("arrivals")) {
                    record(title + " icon (not centred on purpose) " + kind, difference, about);
                } else {
                    check(title + " buttons " + kind, difference, about + " " + bounds, kind);
                }
            }
        }
    }

    private void record(String name, double difference, String place) {
        if (!largest.containsKey(name) || difference > largest.get(name)) {
            largest.put(name, difference);
            places.put(name, place);
        }
    }

    private void check(String name, double difference, String place, String kind) {
        record(name, difference, place);
        // The limit is for the density 1, on the other screens the same size in dp. With a large font the letters
        // and their rounding are bigger
        double limit = LIMIT * RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density
                * RuntimeEnvironment.getFontScale();
        if (difference > limit + 0.001) {
            failures.add(String.format(Locale.ENGLISH, "%s %.2f at %s", name, difference, place));
        }
    }

    private static boolean isSmaller(TextView view) {
        return view.getText() instanceof Spanned && ((Spanned) view.getText())
                .getSpans(0, view.length(), RelativeSizeSpan.class).length > 0;
    }

    private static double getInkTop(TextView view) {
        int index = find(view, 0, FLAT_TOP, TOP);
        return getInk(view, 0, index)[0];
    }

    private static double getInkBottom(TextView view) {
        int line = view.getLayout().getLineCount() - 1;
        return getInk(view, line, find(view, line, FLAT_BOTTOM, BOTTOM))[1];
    }

    private static int find(TextView view, int line, String best, String good) {
        CharSequence text = view.getText();
        for (String letters : new String[]{best, good}) {
            for (int i = view.getLayout().getLineStart(line); i < view.getLayout().getLineVisibleEnd(line); i++) {
                if (letters.indexOf(text.charAt(i)) >= 0) {
                    return i;
                }
            }
        }
        throw new AssertionError("No letter to measure in " + text);
    }

    /**
     * Get the top and the bottom of one drawn letter in its view. A pixel that is partly covered counts
     * partly
     */
    private static double[] getInk(TextView view, int line, int index) {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));

        Layout layout = view.getLayout();
        float start = layout.getPrimaryHorizontal(index);
        float end = index + 1 < layout.getLineVisibleEnd(line) ? layout.getPrimaryHorizontal(index + 1)
                : layout.getLineRight(line);
        // Without the edges of the neighbours
        int left = view.getTotalPaddingLeft() + (int) Math.floor(start) + 1;
        int right = Math.min(bitmap.getWidth(), view.getTotalPaddingLeft() + (int) Math.ceil(end) - 1);
        int top = view.getTotalPaddingTop() + layout.getLineTop(line);
        int bottom = Math.min(bitmap.getHeight(), view.getTotalPaddingTop() + layout.getLineBottom(line));

        double[] rows = new double[bottom - top];
        double full = 1;
        for (int x = left; x < right; x++) {
            for (int y = top; y < bottom; y++) {
                double alpha = bitmap.getPixel(x, y) >>> 24;
                rows[y - top] = Math.max(rows[y - top], alpha);
                full = Math.max(full, alpha);
            }
        }

        int first = 0;
        while (first < rows.length - 1 && rows[first] < 0.1 * full) {
            first++;
        }
        int last = rows.length - 1;
        while (last > first && rows[last] < 0.1 * full) {
            last--;
        }
        return new double[]{top + first + 1 - rows[first] / full, top + last + rows[last] / full};
    }

    private static Rect getBounds(View row, View view) {
        Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
        ((ViewGroup) row).offsetDescendantRectToMyCoords(view, bounds);
        return bounds;
    }

    private static void layout(View row, int width) {
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
    }

    private static Activity createActivity(int columns, String language, boolean isNight) {
        Activity activity = TestSupport.createActivityWithStationsDb();
        if (isNight) {
            activity.setTheme(R.style.AppThemeDark);
        }
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        ((GlobalEntity) RuntimeEnvironment.getApplication()).setPhoneDevice(columns == 1);
        return activity;
    }

    /**
     * Two stops for each length of a name, so there are names with normal letters, with smaller ones and
     * with a cut middle, a metro station, a stop on request and one name that is too long everywhere. The
     * short names are between the long ones, so a row is used again for a very different name
     */
    private static List<StationEntity> getStations(Activity activity) {
        List<String> numbers = TestSupport.query(activity,
                "SELECT MIN(STAT_NUMBER) FROM SOF_STAT GROUP BY LENGTH(STAT_NAME)");
        numbers.addAll(TestSupport.query(activity,
                "SELECT MAX(STAT_NUMBER) FROM SOF_STAT GROUP BY LENGTH(STAT_NAME)"));
        numbers.addAll(TestSupport.query(activity,
                "SELECT MIN(STAT_NUMBER) FROM SOF_STAT WHERE STAT_TYPE LIKE 'METRO%'"));
        numbers.addAll(TestSupport.query(activity,
                "SELECT MIN(STAT_NUMBER) FROM SOF_STAT WHERE STAT_NAME LIKE '%ПО ЖЕЛАНИЕ'"));

        StationsDataSource database = new StationsDataSource(activity);
        database.open();
        List<StationEntity> stations = new ArrayList<>();
        for (int i = 0; i < numbers.size(); i++) {
            int position = i % 2 == 0 ? i / 2 : numbers.size() - 1 - i / 2;
            stations.add(database.getStation(numbers.get(position)));
        }
        database.close();

        String tooLong = "ПРОФЕСИОНАЛНА ГИМНАЗИЯ ПО ЕЛЕКТРОНИКА И УПРАВЛЕНИЕ НА ДВИЖЕНИЕТО";
        stations.add(2, new StationEntity("1", "1234", tooLong + " - " + tooLong, "42.7", "23.3",
                VehicleTypeEnum.BTT, ""));
        return stations;
    }

    private static List<ListOfStops> getLists(Activity activity, int columns) {
        List<StationEntity> stations = getStations(activity);
        List<HistoryEntity> history = new ArrayList<>();
        for (StationEntity station : stations) {
            HistoryEntity search = new HistoryEntity(station.getName() + " (" + station.getNumber() + ")",
                    "28.12.2026, 12:00:00",
                    station.isMetroStationByType() ? VehicleTypeEnum.METRO : VehicleTypeEnum.BTT);
            search.setOriginalValue(station.getOriginalName() + " (" + station.getNumber() + ")");
            history.add(search);
        }
        // The searches of lines have the direction under the number
        for (String direction : new String[]{"А - Б", stations.get(2).getName()}) {
            HistoryEntity search = new HistoryEntity(direction + " (94)", "28.12.2026, 12:00:00",
                    VehicleTypeEnum.BUS);
            search.setOriginalValue(direction + " (94)");
            history.add(1, search);
        }

        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        int[] favouritesButtons = {R.id.favourites_item_expand, R.id.favourites_item_settings};
        List<ListOfStops> lists = new ArrayList<>();
        for (boolean isOpened : new boolean[]{false, true}) {
            ListOfStops favourites = new ListOfStops(isOpened ? "favourites opened" : "favourites",
                    screen / columns, new FavouritesStationAdapter(activity, false, new View(activity), null,
                    new ArrayList<>(stations)), R.id.favourites_item_station_name,
                    R.id.favourites_item_station_number, favouritesButtons);
            favourites.isOpened = isOpened;
            favourites.isCard = true;
            lists.add(favourites);
        }
        ListOfStops search = new ListOfStops("search", screen / columns,
                createAdapter("virtualboards.VirtualBoardsAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(List.class, new ArrayList<>(stations))),
                R.id.vb_item_station_name, R.id.vb_item_station_number, R.id.vb_item_image_layout);
        search.isCard = true;
        lists.add(search);
        lists.add(new ListOfStops("line", screen,
                createAdapter("publictransport.PublicTransportAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(TextView.class, new TextView(activity)),
                        ClassParameter.from(VehicleEntity.class, new VehicleEntity("1", VehicleTypeEnum.BUS, "")),
                        ClassParameter.from(String.class, ""),
                        ClassParameter.from(String.class, null),
                        ClassParameter.from(List.class, new ArrayList<>(stations))),
                R.id.pt_item_station_name, R.id.pt_item_station_number, R.id.pt_item_image_layout));
        lists.add(new ListOfStops("nearest", screen,
                createAdapter("closest.stations.list.ClosestStationsListAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(LatLng.class, new LatLng(42.6, 23.2)),
                        ClassParameter.from(List.class, new ArrayList<>(stations))),
                R.id.cs_list_item_station_caption, R.id.cs_list_item_station_distance,
                R.id.cs_list_item_image_layout));
        lists.add(new ListOfStops("history", screen, new HistoryAdapter(activity, history),
                R.id.history_item_search_text, R.id.history_item_search_date, R.id.history_item_image_layout));
        ListOfStops lines = new ListOfStops("lines", screen / columns,
                createAdapter("schedule.ScheduleVehicleAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(View.class, new View(activity)),
                        ClassParameter.from(TextView.class, new TextView(activity)),
                        ClassParameter.from(String.class, ""),
                        ClassParameter.from(List.class, getLines(stations))),
                R.id.schedule_item_vehicle_caption, R.id.schedule_item_vehicle_direction,
                R.id.schedule_item_image_layout);
        lines.isCard = true;
        lists.add(lines);
        lists.add(getArrivals(activity, "arrivals remaining", "timeRemaining", stations, screen));
        lists.add(getArrivals(activity, "arrivals at", "timeArrival", stations, screen));
        lists.add(getArrivals(activity, "arrivals both", "timeBoth", stations, screen));
        return lists;
    }

    /**
     * Lines with directions on one, two and three lines
     */
    private static List<VehicleEntity> getLines(List<StationEntity> stations) {
        VehicleTypeEnum[] types = {VehicleTypeEnum.BUS, VehicleTypeEnum.TRAM, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.METRO1};
        List<VehicleEntity> vehicles = new ArrayList<>();
        vehicles.add(new VehicleEntity("94", VehicleTypeEnum.BUS, "А - Б"));
        for (int i = 0; i < stations.size(); i++) {
            vehicles.add(new VehicleEntity(String.valueOf(i), types[i % types.length],
                    stations.get(i).getName() + " - " + stations.get(stations.size() - 1 - i).getName()));
        }
        return vehicles;
    }

    /**
     * Arrivals with one, a few and many times, with and without the pictures of the extras, to a stop with a
     * short, a longer and a very long name
     */
    private static ListOfStops getArrivals(Activity activity, String title, String timeType,
                                           List<StationEntity> stations, int width) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
        String[] times = {"02:05", "02:17", "02:36", "02:56", "03:24", "04:35", "04:50", "05:10"};
        // The third station of the list is the one with the too long name
        String[] directions = {"⮕ СЕЛО БАЛША", "⮕ РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ",
                stations.get(2).getName()};
        VehicleTypeEnum[] types = {VehicleTypeEnum.BUS, VehicleTypeEnum.TRAM, VehicleTypeEnum.TROLLEY,
                VehicleTypeEnum.METRO1};

        ArrayList<VehicleEntity> vehicles = new ArrayList<>();
        for (int count = 1; count <= times.length; count++) {
            for (int extras = 0; extras < 3; extras++) {
                VehicleEntity vehicle = new VehicleEntity("204", types[vehicles.size() % types.length],
                        directions[vehicles.size() / 2 % directions.length]);
                vehicle.setArrivalTimes(new ArrayList<>(Arrays.asList(times).subList(0, count)));
                // No pictures, the two usual ones for each time, all of them for every second time
                ArrayList<Boolean> usual = new ArrayList<>();
                ArrayList<Boolean> rare = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    usual.add(extras > 0);
                    rare.add(extras > 1 && i % 2 == 0);
                }
                vehicle.setIsWheelchairAccessible(usual);
                vehicle.setHasAirConditioning(usual);
                vehicle.setHasBicycleMount(rare);
                vehicle.setHasWifi(rare);
                vehicles.add(vehicle);
            }
        }

        Date now = new GregorianCalendar(2026, Calendar.DECEMBER, 28, 2, 0).getTime();
        return new ListOfStops(title, width,
                createAdapter("virtualboards.VirtualBoardsTimeAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(VirtualBoardsStationEntity.class,
                                new VirtualBoardsStationEntity(stations.get(0), now, now, vehicles))),
                R.id.vb_time_item_vehicle_caption, R.id.cs_list_item_vehicle_time,
                R.id.vb_time_item_image_vehicle_layout);
    }

    /**
     * The adapters are seen only in their packages
     */
    private static ArrayAdapter<?> createAdapter(String name, ClassParameter<?>... parameters) {
        Class<?> adapter = ReflectionHelpers.loadClass(RowsCentringTest.class.getClassLoader(),
                "bg.znestorov.sofbus24." + name);
        return (ArrayAdapter<?>) ReflectionHelpers.callConstructor(adapter, parameters);
    }

    private static class ListOfStops {
        private final String title;
        private final int width;
        private final ArrayAdapter<?> adapter;
        private final int nameId;
        private final int lastId;
        private final int[] buttonIds;
        private boolean isOpened;
        // A card of a grid on a tablet
        private boolean isCard;

        ListOfStops(String title, int width, ArrayAdapter<?> adapter, int nameId, int lastId, int... buttonIds) {
            this.title = title;
            this.width = width;
            this.adapter = adapter;
            this.nameId = nameId;
            this.lastId = lastId;
            this.buttonIds = buttonIds;
        }

        View getRow(int position, View convertView) {
            View row = adapter.getView(position, convertView, null);
            // As the adapter opens a favourite, but without the download of the picture
            View picture = row.findViewById(R.id.favourites_item_bg_image);
            if (isOpened) {
                picture.getLayoutParams().height = row.getResources()
                        .getDimensionPixelSize(R.dimen.favourites_item_height);
                picture.setVisibility(View.VISIBLE);
            }
            layout(row, width);
            return row;
        }
    }
}
