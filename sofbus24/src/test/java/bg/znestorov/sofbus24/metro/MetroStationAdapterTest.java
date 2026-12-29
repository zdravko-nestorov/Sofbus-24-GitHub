package bg.znestorov.sofbus24.metro;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

@RunWith(RobolectricTestRunner.class)
public class MetroStationAdapterTest {

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivity();
    }

    @Test
    public void row_nameAndNumber() {
        View row = getRow("3013", "МЕТРОСТАНЦИЯ СЕРДИКА");

        assertEquals("СЕРДИКА", getText(row, R.id.metro_item_station_name));
        assertEquals("Метростанция номер: 3013", getText(row, R.id.metro_item_station_number));
    }

    @Test
    public void icon_dependsOnTheLine() {
        assertEquals("Station of line 3", R.drawable.ic_metro_3, getIcon("100312"));
        assertEquals("Station of line 2", R.drawable.ic_metro_2, getIcon("100211"));
        assertEquals("Station of line 1", R.drawable.ic_metro_1, getIcon("100016"));
        assertEquals("Station of line 4", R.drawable.ic_metro_4, getIcon("100023"));
        assertEquals("Station of lines 1 and 4", R.drawable.ic_metro_1_3, getIcon("100007"));
    }

    @Test
    public void icon_allStationsFromTheDatabase() {
        TestSupport.createActivityWithStationsDb();
        Map<String, Integer> icons = new HashMap<>();
        icons.put("M1", R.drawable.ic_metro_1);
        icons.put("M1,M4", R.drawable.ic_metro_1_3);
        icons.put("M2", R.drawable.ic_metro_2);
        icons.put("M3", R.drawable.ic_metro_3);
        icons.put("M4", R.drawable.ic_metro_4);

        List<String> stations = TestSupport.query(activity, "SELECT STAT_NUMBER FROM SOF_STAT WHERE STAT_TYPE = 'METRO'");
        assertFalse(stations.isEmpty());
        for (String number : stations) {
            String lines = TextUtils.join(",", TestSupport.query(activity, "SELECT DISTINCT VEHI_NUMBER FROM SOF_VEST"
                    + " JOIN SOF_VEHI ON PK_VEHI_ID = FK_VEST_VEHI_ID JOIN SOF_STAT ON PK_STAT_ID = FK_VEST_STAT_ID"
                    + " WHERE STAT_NUMBER = " + number + " ORDER BY VEHI_NUMBER"));
            assertEquals("Station " + number + " of " + lines, icons.get(lines), (Integer) getIcon(number));
        }
    }

    @Test
    public void row_numberIsNotANumber() {
        for (String number : new String[]{"M7", "", " ", "12345678901"}) {
            View row = getRow(number, "МЕТРОСТАНЦИЯ СЕРДИКА");

            assertEquals("СЕРДИКА", getText(row, R.id.metro_item_station_name));
            assertEquals(R.drawable.ic_metro_1, getIcon(number));
        }
    }

    private View getRow(String number, String name) {
        StationEntity station = new StationEntity("1", number, name, "", "", VehicleTypeEnum.METRO, "");
        return new MetroStationAdapter(activity, null, null, null, "",
                new ArrayList<>(Collections.singletonList(station))).getView(0, null, null);
    }

    private int getIcon(String number) {
        ImageView icon = getRow(number, "МЕТРОСТАНЦИЯ СЕРДИКА").findViewById(R.id.metro_item_station_icon);
        return shadowOf(icon.getDrawable()).getCreatedFromResId();
    }

    private static String getText(View row, int id) {
        TextView view = row.findViewById(id);
        return view.getText().toString();
    }
}
