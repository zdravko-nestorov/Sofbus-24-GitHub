package bg.znestorov.sofbus24.favorites;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.preference.PreferenceManager;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.history.HistoryAdapter;
import bg.znestorov.sofbus24.history.HistoryEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;

/**
 * Tests with the five lists of stops, with every name of the stations database. The rows are reused, as a
 * list does it
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ListsOfStopsTest {

    private static final char DOTS = '\u2026';

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi")
    public void phone360() {
        checkOneLine(1, "bg", "по желание");
    }

    @Test
    @Config(qualifiers = "bg-w411dp-h891dp-port-420dpi")
    public void phone411() {
        checkOneLine(1, "bg", "по желание");
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-port-xhdpi")
    public void phone360_english() {
        checkOneLine(1, "en", "on request");
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-port-420dpi")
    public void phone411_english() {
        checkOneLine(1, "en", "on request");
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w600dp-h960dp-port-xhdpi")
    public void tablet600() {
        checkOneLine(2, "bg", "по желание");
    }

    @Test
    @Config(qualifiers = "en-sw600dp-w600dp-h960dp-port-xhdpi")
    public void tablet600_english() {
        checkOneLine(2, "en", "on request");
    }

    /**
     * Three cards on a row are the narrowest ones of a tablet
     */
    @Test
    @Config(qualifiers = "bg-sw800dp-w800dp-h1280dp-port-xhdpi")
    public void tablet800() {
        checkOneLine(3, "bg", "по желание");
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi", fontScale = 1.3f)
    public void largeFont_noNameIsCut() {
        checkWhole("bg", "по желание");
    }

    @Test
    @Config(qualifiers = "bg-w320dp-h568dp-port-xhdpi", fontScale = 2f)
    public void largestFont_noNameIsCut() {
        checkWhole("bg", "по желание");
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp-port-xhdpi", fontScale = 2f)
    public void largestFont_noNameIsCut_english() {
        checkWhole("en", "on request");
    }

    /**
     * All rows of a list are equal, a name is on one line and it is shown without a loss except the
     * ending, or it is cut in the middle when the smallest letters are not enough. Two names never look
     * the same
     *
     * @param columns the number of the cards on a row of the grids
     */
    private static void checkOneLine(int columns, String language, String onRequest) {
        Activity activity = createActivity(columns, language);
        float smallest = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13,
                activity.getResources().getDisplayMetrics());

        for (ListOfStops list : getLists(activity, columns)) {
            int height = 0;
            Map<String, String> names = new HashMap<>();
            Set<String> smaller = new LinkedHashSet<>();
            Set<String> cut = new LinkedHashSet<>();

            View row = null;
            for (int i = 0; i < list.adapter.getCount(); i++) {
                row = list.getRow(i, row);
                StationEntity station = list.stations.get(i);
                String expected = list.getExpectedName(activity, station, language);
                String about = list.title + ": " + expected;

                height = height == 0 ? row.getHeight() : height;
                assertEquals(about, height, row.getHeight());

                TextView view = row.findViewById(list.nameId);
                assertEquals(about, expected, getAccessibilityText(view));
                assertSmallLine(about, row, list, station, onRequest);

                String shown = view.getText().toString();
                assertEquals(about + " " + shown, 1, view.getLayout().getLineCount());
                float size = getSize(view);
                assertTrue(about + " " + size, size >= smallest - 0.01f);

                float space = getSpace(view);
                assertTrue(about + " " + shown, view.getLayout().getLineWidth(0) <= space + 0.5f);
                if (!shown.equals(expected)) {
                    int dots = shown.indexOf(DOTS);
                    assertTrue(about + " " + shown, dots > 0 && expected.startsWith(shown.substring(0, dots))
                            && expected.endsWith(shown.substring(dots + 1)));

                    TextPaint paint = new TextPaint(view.getPaint());
                    paint.setTextSize(smallest);
                    assertTrue(about + " " + shown, paint.measureText(expected) > space);
                    assertEquals(about, smallest, size, 0.01f);
                    cut.add(expected);
                } else if (size < view.getTextSize()) {
                    smaller.add(expected);
                }

                String other = names.put(shown, expected);
                assertTrue(list.title + ": " + shown + " is " + expected + " and " + other,
                        other == null || other.equals(expected));
            }

            System.out.println(RuntimeEnvironment.getQualifiers().split("-")[0] + " " + columns + " "
                    + activity.getResources().getConfiguration().screenWidthDp + "dp " + list.title + ": "
                    + new LinkedHashSet<>(names.values()).size() + " names, " + (smaller.size() + cut.size())
                    + " do not fit at the normal size, " + cut.size() + " not at 13sp " + cut);
        }
    }

    /**
     * With a large font a name takes as many lines as it needs and the small line under it is whole
     */
    private static void checkWhole(String language, String onRequest) {
        Activity activity = createActivity(1, language);

        for (ListOfStops list : getLists(activity, 1)) {
            View row = null;
            for (int i = 0; i < list.adapter.getCount(); i++) {
                row = list.getRow(i, row);
                StationEntity station = list.stations.get(i);
                String expected = list.getExpectedName(activity, station, language);
                String about = list.title + ": " + expected;

                TextView view = row.findViewById(list.nameId);
                assertEquals(about, expected, view.getText().toString());
                assertIsAllThere(about, row, list.nameId);
                assertSmallLine(about, row, list, station, onRequest);
                assertIsAllThere(about, row, list.lineId);
            }
        }
    }

    private static void assertIsAllThere(String about, View row, int viewId) {
        TextView view = row.findViewById(viewId);
        int lines = view.getLayout().getLineCount();

        assertTrue(about, lines <= view.getMaxLines());
        assertEquals(about, view.getText().length(), view.getLayout().getLineEnd(lines - 1));
        assertTrue(about, view.getHeight() >= view.getLayout().getHeight());
        assertTrue(about, TestSupport.getBounds(row, viewId).bottom <= row.getHeight());
    }

    /**
     * The number is under the name, and "on request" for the stops with the ending
     */
    private static void assertSmallLine(String about, View row, ListOfStops list, StationEntity station,
                                        String onRequest) {
        // What TalkBack reads
        String line = getAccessibilityText(row.findViewById(list.lineId));
        String original = station.getOriginalName();

        assertTrue(about + " " + line, line.contains(station.getNumber()));
        assertEquals(about + " " + line, !withoutEnding(original).equals(original),
                line.endsWith(" \u00b7 " + onRequest));
        assertEquals(about + " " + line, line.contains(onRequest), line.endsWith(onRequest));
        assertFalse(about + " " + line, line.startsWith(" "));
    }

    private static String withoutEnding(String name) {
        for (String ending : new String[]{" - ПО ЖЕЛАНИЕ", "-ПО ЖЕЛАНИЕ"}) {
            if (name.endsWith(ending)) {
                return name.substring(0, name.length() - ending.length());
            }
        }
        return name;
    }

    private static String getAccessibilityText(View view) {
        AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
        view.onInitializeAccessibilityNodeInfo(node);
        return node.getText().toString();
    }

    private static float getSize(TextView view) {
        if (view.getText() instanceof Spanned) {
            for (RelativeSizeSpan span : ((Spanned) view.getText())
                    .getSpans(0, view.length(), RelativeSizeSpan.class)) {
                return view.getTextSize() * span.getSizeChange();
            }
        }
        return view.getTextSize();
    }

    /**
     * The width that the text can have, also when the view is only as wide as a short text
     */
    private static float getSpace(TextView view) {
        View parent = (View) view.getParent();
        return parent.getWidth() - parent.getPaddingRight() - view.getLeft()
                - ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).rightMargin
                - view.getCompoundPaddingLeft() - view.getCompoundPaddingRight();
    }

    private static Activity createActivity(int columns, String language) {
        Activity activity = TestSupport.createActivityWithStationsDb();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, language).commit();
        ((GlobalEntity) RuntimeEnvironment.getApplication()).setPhoneDevice(columns == 1);
        return activity;
    }

    /**
     * One stop for each name and type, the others look the same
     */
    private static List<StationEntity> getStations(Activity activity) {
        List<String> numbers = TestSupport.query(activity,
                "SELECT MIN(STAT_NUMBER) FROM SOF_STAT GROUP BY STAT_NAME, STAT_TYPE");
        StationsDataSource database = new StationsDataSource(activity);
        database.open();
        List<StationEntity> stations = new ArrayList<>();
        for (String number : numbers) {
            stations.add(database.getStation(number));
        }
        database.close();

        assertEquals(TestSupport.query(activity, "SELECT DISTINCT STAT_NAME FROM SOF_STAT").size(),
                new LinkedHashSet<>(getOriginalNames(stations)).size());
        return stations;
    }

    private static List<String> getOriginalNames(List<StationEntity> stations) {
        List<String> names = new ArrayList<>();
        for (StationEntity station : stations) {
            names.add(station.getOriginalName());
        }
        return names;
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

        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        List<ListOfStops> lists = new ArrayList<>();
        lists.add(new ListOfStops("favourites", screen / columns, stations,
                new FavouritesStationAdapter(activity, false, new View(activity), null, new ArrayList<>(stations)),
                R.id.favourites_item_station_name, R.id.favourites_item_station_number));
        lists.add(new ListOfStops("search", screen / columns, stations,
                createAdapter("virtualboards.VirtualBoardsAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(List.class, new ArrayList<>(stations))),
                R.id.vb_item_station_name, R.id.vb_item_station_number));
        lists.add(new ListOfStops("line", screen, stations,
                createAdapter("publictransport.PublicTransportAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(TextView.class, new TextView(activity)),
                        ClassParameter.from(VehicleEntity.class, new VehicleEntity("1", VehicleTypeEnum.BUS, "")),
                        ClassParameter.from(String.class, ""),
                        ClassParameter.from(String.class, null),
                        ClassParameter.from(List.class, new ArrayList<>(stations))),
                R.id.pt_item_station_name, R.id.pt_item_station_number));
        lists.add(new ListOfStops("nearest", screen, stations,
                createAdapter("closest.stations.list.ClosestStationsListAdapter",
                        ClassParameter.from(Activity.class, activity),
                        ClassParameter.from(LatLng.class, new LatLng(42.6, 23.2)),
                        ClassParameter.from(List.class, new ArrayList<>(stations))),
                R.id.cs_list_item_station_caption, R.id.cs_list_item_station_distance));
        lists.add(new ListOfStops("history", screen, stations,
                new HistoryAdapter(activity, history),
                R.id.history_item_search_text, R.id.history_item_search_type));
        return lists;
    }

    /**
     * The adapters are seen only in their packages
     */
    private static ArrayAdapter<?> createAdapter(String name, ClassParameter<?>... parameters) {
        Class<?> adapter = ReflectionHelpers.loadClass(ListsOfStopsTest.class.getClassLoader(),
                "bg.znestorov.sofbus24." + name);
        return (ArrayAdapter<?>) ReflectionHelpers.callConstructor(adapter, parameters);
    }

    private static class ListOfStops {
        private final String title;
        private final int width;
        private final List<StationEntity> stations;
        private final ArrayAdapter<?> adapter;
        private final int nameId;
        private final int lineId;

        ListOfStops(String title, int width, List<StationEntity> stations, ArrayAdapter<?> adapter, int nameId,
                    int lineId) {
            this.title = title;
            this.width = width;
            this.stations = stations;
            this.adapter = adapter;
            this.nameId = nameId;
            this.lineId = lineId;
        }

        View getRow(int position, View convertView) {
            View row = adapter.getView(position, convertView, null);
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
            return row;
        }

        /**
         * The favourites and the history do not show the word for a metro station
         */
        String getExpectedName(Activity activity, StationEntity station, String language) {
            String name = withoutEnding(station.getOriginalName());
            if (language.equals("en")) {
                name = TranslatorCyrillicToLatin.translate(activity, name);
            }
            boolean isWithoutTheWord = title.equals("history")
                    || title.equals("favourites") && station.isMetroStationByType();
            if (isWithoutTheWord
                    && (name.startsWith("МЕТРОСТАНЦИЯ ") || name.startsWith("METROSTANTSIA "))) {
                name = name.substring(name.indexOf(' ') + 1);
            }
            return name;
        }
    }
}
