package bg.znestorov.sofbus24.virtualboards;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.R;

@RunWith(RobolectricTestRunner.class)
public class VirtualBoardsTimeAdapterTest {

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivity();
    }

    @Test
    public void direction_routeNameShowsOnlyTheLastStop() {
        assertEquals("⮕ СЕЛО ДОЛНИ ПАСАРЕЛ", getDirectionText("УЛ. ГЕН. ГУРКО - СЕЛО ДОЛНИ ПАСАРЕЛ"));
        assertEquals("⮕ Ж.К. ЛОЗЕНЕЦ", getDirectionText("МЕТРОСТАНЦИЯ АКАД. А. Т.- БАЛАН - Ж.К. ЛОЗЕНЕЦ"));
    }

    @Test
    public void direction_lastStopIsNotChanged() {
        assertEquals("⮕ СЕЛО БАЛША", getDirectionText("⮕ СЕЛО БАЛША"));
        assertEquals("⮕ Ж.К. ОВЧА КУПЕЛ-2", getDirectionText("⮕ Ж.К. ОВЧА КУПЕЛ-2"));
    }

    @Test
    public void direction_withoutSeparatorIsNotChanged() {
        assertEquals("СЕЛО БАЛША", getDirectionText("СЕЛО БАЛША"));
        assertEquals("---", getDirectionText("---"));
    }

    @Ignore("known defect: a direction with \" -\" inside the name of the stop is cut to its last word")
    @Test
    public void direction_separatorInsideTheNameOfTheLastStop() {
        assertEquals("⮕ СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА", getDirectionText("⮕ СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА"));
    }

    /**
     * Get the direction, as it is shown in the row of the list
     */
    private String getDirectionText(String direction) {
        VehicleEntity vehicle = new VehicleEntity("204", VehicleTypeEnum.BUS, direction);
        StationEntity station = new StationEntity("1", "1287", "ПЛ. ОРЛОВ МОСТ", "42.689337378",
                "23.3389001392", VehicleTypeEnum.BTT, "");
        VirtualBoardsStationEntity vbStation = new VirtualBoardsStationEntity(station, new Date(0),
                new Date(0), new ArrayList<>(Collections.singletonList(vehicle)));

        View row = new VirtualBoardsTimeAdapter(activity, vbStation).getView(0, null, null);
        TextView directionView = row.findViewById(R.id.vb_time_item_vehicle_direction);
        return directionView.getText().toString();
    }
}
