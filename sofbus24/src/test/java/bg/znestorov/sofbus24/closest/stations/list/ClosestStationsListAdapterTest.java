package bg.znestorov.sofbus24.closest.stations.list;

import static org.junit.Assert.assertEquals;

import android.view.View;
import android.widget.TextView;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Collections;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the rows of the closest stops
 */
@RunWith(RobolectricTestRunner.class)
public class ClosestStationsListAdapterTest {

    @Test
    public void percentInTheName() {
        StationEntity station = new StationEntity("2220", "2696", "100% ПАРК", "42.62", "23.297",
                VehicleTypeEnum.BTT, "");

        View row = new ClosestStationsListAdapter(TestSupport.createActivityWithStationsDb(),
                new LatLng(42.62, 23.297), Collections.singletonList(station)).getView(0, null, null);

        assertEquals("100% ПАРК",
                ((TextView) row.findViewById(R.id.cs_list_item_station_caption)).getText().toString());
        // The number is under the name, with the distance
        assertEquals("Спирка номер: 2696 \u00b7 ~0м",
                ((TextView) row.findViewById(R.id.cs_list_item_station_distance)).getText().toString());
        // TalkBack says what the number after it is
        assertEquals("Спирка номер: 2696, Разстояние: 0м",
                row.findViewById(R.id.cs_list_item_station_distance).getContentDescription().toString());
    }
}
