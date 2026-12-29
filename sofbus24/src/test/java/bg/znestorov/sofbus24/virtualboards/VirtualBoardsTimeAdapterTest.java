package bg.znestorov.sofbus24.virtualboards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.preference.PreferenceManager;
import android.text.Layout;
import android.view.View;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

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

    @Test
    public void direction_separatorInsideTheNameOfTheLastStop() {
        assertEquals("⮕ СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА", getDirectionText("⮕ СТАДИОН ЛОКОМОТИВ - ВРЕМЕННА"));
        assertEquals("⮕ Ж.К. ЛЮЛИН-3 - УХО", getDirectionText("⮕ Ж.К. ЛЮЛИН-3 - УХО"));
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void largestFont_theTimesAreBelowTheText() {
        View row = createRow("⮕ СЕЛО БАЛША");
        TestSupport.layoutRow(row);

        Rect direction = TestSupport.getBounds(row, R.id.vb_time_item_vehicle_direction);
        Rect times = TestSupport.getBounds(row, R.id.cs_list_item_vehicle_time);
        assertTrue(direction + " is above " + times, direction.bottom <= times.top);
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void normalFont_theTimesAreRightBelowTheImage() {
        for (String density : TestSupport.DENSITIES) {
            RuntimeEnvironment.setQualifiers("+" + density);
            activity = TestSupport.createActivity();
            View row = createRow("⮕ СЕЛО БАЛША");
            TestSupport.layoutRow(row);

            Rect image = TestSupport.getBounds(row, R.id.vb_time_item_image_vehicle_layout);
            Rect times = TestSupport.getBounds(row, R.id.cs_list_item_vehicle_time);
            assertEquals(density, image.bottom, times.top);
            assertEquals(density, image.left, times.left);
        }
    }

    @Test
    @Config(qualifiers = "bg-w320dp-h568dp-xhdpi", fontScale = 1.3f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void longDirection_theWholeTextIsVisibleAboveTheTimes() {
        // The longest name in the database with the stops
        View row = createRow("⮕ РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ");
        TestSupport.layoutRow(row);

        TextView direction = row.findViewById(R.id.vb_time_item_vehicle_direction);
        assertEquals(2, direction.getLineCount());
        assertEquals("⮕ РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ", direction.getText().toString());
        assertTrue(TestSupport.getBounds(row, R.id.vb_time_item_vehicle_direction).bottom
                <= TestSupport.getBounds(row, R.id.cs_list_item_vehicle_time).top);
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void largestFont_theSignsAreOnTheLineOfTheirTime() {
        assertSignsAreWithTheirTimes("timeRemaining", "timeArrival");
    }

    @Test
    @Config(qualifiers = "en-w320dp-h568dp-xhdpi", fontScale = 1.3f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void narrowPhoneInEnglish_theSignsAreOnTheLineOfTheirTime() {
        assertSignsAreWithTheirTimes("timeRemaining", "timeArrival", "timeBoth");
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h640dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void normalFont_theSignsAreOnTheLineOfTheirTime() {
        assertSignsAreWithTheirTimes("timeRemaining", "timeArrival", "timeBoth");
    }

    private void assertSignsAreWithTheirTimes(String... timeTypes) {
        for (String timeType : timeTypes) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putString(Constants.PREFERENCE_KEY_TIME_TYPE, timeType).commit();
            VehicleEntity vehicle = new VehicleEntity("204", VehicleTypeEnum.BUS, "А - Б");
            vehicle.setArrivalTimes(new ArrayList<>(Arrays.asList("02:05", "02:17", "02:36", "02:56", "03:24", "04:35")));
            ArrayList<Boolean> all = new ArrayList<>(Collections.nCopies(6, true));
            vehicle.setIsWheelchairAccessible(all);
            vehicle.setHasAirConditioning(all);
            vehicle.setHasBicycleMount(all);
            vehicle.setHasWifi(all);
            View row = createRow(vehicle, new GregorianCalendar(2026, Calendar.DECEMBER, 28, 2, 0).getTime());
            TestSupport.layoutRow(row);

            TextView times = row.findViewById(R.id.cs_list_item_vehicle_time);
            Layout layout = times.getLayout();
            assertTrue(timeType, layout.getLineCount() > 1);
            for (int i = 0; i < layout.getLineCount() - 1; i++) {
                String line = times.getText().subSequence(layout.getLineStart(i), layout.getLineEnd(i)).toString();
                assertTrue(timeType + ", line " + i + ": " + line, line.endsWith(" "));
            }
            assertFalse(times.getContentDescription().toString().contains("\u00a0"));
        }
    }

    /**
     * Get the direction, as it is shown in the row of the list
     */
    private String getDirectionText(String direction) {
        TextView directionView = createRow(direction).findViewById(R.id.vb_time_item_vehicle_direction);
        return directionView.getText().toString();
    }

    private View createRow(String direction) {
        return createRow(new VehicleEntity("204", VehicleTypeEnum.BUS, direction), new Date(0));
    }

    private View createRow(VehicleEntity vehicle, Date time) {
        StationEntity station = new StationEntity("1", "1287", "ПЛ. ОРЛОВ МОСТ", "42.689337378",
                "23.3389001392", VehicleTypeEnum.BTT, "");
        VirtualBoardsStationEntity vbStation = new VirtualBoardsStationEntity(station, time,
                time, new ArrayList<>(Collections.singletonList(vehicle)));

        return new VirtualBoardsTimeAdapter(activity, vbStation).getView(0, null, null);
    }
}
