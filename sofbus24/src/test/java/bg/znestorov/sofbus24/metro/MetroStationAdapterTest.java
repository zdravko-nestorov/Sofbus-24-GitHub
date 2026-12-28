package bg.znestorov.sofbus24.metro;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;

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
    public void icon_dependsOnTheNumber() {
        assertEquals(R.drawable.ic_metro_1_3, getIcon("3001"));
        assertEquals(R.drawable.ic_metro_1_3, getIcon("3026"));
        assertEquals(R.drawable.ic_metro_4, getIcon("3027"));
        assertEquals(R.drawable.ic_metro_4, getIcon("3038"));
        assertEquals(R.drawable.ic_metro_1, getIcon("3039"));
        assertEquals(R.drawable.ic_metro_1, getIcon("3044"));
        assertEquals(R.drawable.ic_metro_2, getIcon("2999"));
        assertEquals(R.drawable.ic_metro_3, getIcon("3201"));
    }

    @Ignore("known defect: the metro stations of all lines have the icon of line 3")
    @Test
    public void icon_numbersFromTheCurrentDatabase() {
        assertEquals("Station of line 3", R.drawable.ic_metro_3, getIcon("100312"));
        assertEquals("Station of line 2", R.drawable.ic_metro_2, getIcon("100211"));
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
