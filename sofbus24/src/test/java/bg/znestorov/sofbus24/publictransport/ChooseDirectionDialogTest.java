package bg.znestorov.sofbus24.publictransport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;

import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the question for the direction of a line
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ChooseDirectionDialogTest {

    private static final Object[][] LINES = {
            {"76", VehicleTypeEnum.BUS, "Автобус 76: Изберете посока", "Bus 76: Choose a direction"},
            {"5", VehicleTypeEnum.TROLLEY, "Тролей 5: Изберете посока", "Trolleybus 5: Choose a direction"},
            {"27", VehicleTypeEnum.TRAM, "Трамвай 27: Изберете посока", "Tram 27: Choose a direction"},
            {"M4", VehicleTypeEnum.METRO4, "Метролиния M4: Изберете посока", "Metro line M4: Choose a direction"}};

    @Test
    public void title_isWithTheLine() {
        for (Object[] line : LINES) {
            assertEquals(line[2], getTitle(open("bg", "w360dp-h640dp", 1, line)).getText().toString());
            assertEquals(line[3], getTitle(open("en", "w360dp-h640dp", 1, line)).getText().toString());
        }
    }

    /**
     * The whole title is seen on the narrowest phone, on a tablet and with a large font. With the largest one Android
     * cuts the end of a third line, so there the line and the beginning of the question are seen.
     */
    @Test
    public void title_isNotCut() {
        for (String size : new String[]{"w320dp-h480dp", "w360dp-h640dp", "sw600dp-w600dp-h960dp"}) {
            for (float fontScale : new float[]{1, 1.3f, 2}) {
                for (String language : new String[]{"bg", "en"}) {
                    for (Object[] line : LINES) {
                        TextView title = getTitle(open(language, size, fontScale, line));
                        int last = title.getLineCount() - 1;
                        String place = size + " " + fontScale + " " + title.getText() + ", lines " + (last + 1)
                                + ", width " + title.getWidth();
                        assertTrue(place, title.getWidth() > 0);
                        int cut = title.getLayout().getEllipsisCount(last);
                        System.out.println("MEASURE cut " + cut + ": " + place);
                        if (fontScale < 2) {
                            assertEquals(place, 0, cut);
                            assertEquals(place, title.length(), title.getLayout().getLineEnd(last));
                        } else {
                            int seen = title.getLayout().getLineStart(last) + (cut == 0 ? title.length()
                                    : title.getLayout().getEllipsisStart(last));
                            String text = title.getText().toString();
                            assertTrue(place + ", seen " + seen, seen > text.indexOf(": ") + 6);
                        }
                        assertTrue(place, title.getLayout().getHeight() <= title.getHeight());
                    }
                }
            }
        }
    }

    /**
     * After a rotation the title and the directions are the same
     */
    @Test
    public void rotation_keepsTheLine() {
        ActivityController<FragmentActivity> controller = create("bg", "w360dp-h640dp", 1, LINES[0]);
        controller.recreate();
        ShadowLooper.idleMainLooper();

        AlertDialog dialog = getDialog(controller.get());
        assertEquals(LINES[0][2], getTitle(dialog).getText().toString());
        assertEquals(2, dialog.getListView().getCount());
    }

    private static AlertDialog open(String language, String size, float fontScale, Object[] line) {
        return getDialog(create(language, size, fontScale, line).get());
    }

    private static ActivityController<FragmentActivity> create(String language, String size, float fontScale,
                                                               Object[] line) {
        RuntimeEnvironment.setQualifiers(language + "-" + size + "-port-xhdpi");
        RuntimeEnvironment.setFontScale(fontScale);
        ActivityController<FragmentActivity> controller = Robolectric.buildActivity(FragmentActivity.class);
        controller.get().setTheme(R.style.AppThemeLight);
        controller.setup();

        DirectionsEntity directions = new DirectionsEntity(new VehicleEntity((String) line[0],
                (VehicleTypeEnum) line[1], ""));
        directions.setDirectionsNames(new ArrayList<>(Arrays.asList(
                "ГАРА ПОДУЯНЕ - Ж.К. МЛАДОСТ 4", "Ж.К. МЛАДОСТ 4 - ГАРА ПОДУЯНЕ")));
        ChooseDirectionDialog.newInstance(directions).show(controller.get().getSupportFragmentManager(), "dialog");
        ShadowLooper.idleMainLooper();
        return controller;
    }

    private static AlertDialog getDialog(FragmentActivity activity) {
        return (AlertDialog) ((DialogFragment) activity.getSupportFragmentManager().findFragmentByTag("dialog"))
                .getDialog();
    }

    private static TextView getTitle(AlertDialog dialog) {
        return dialog.findViewById(dialog.getContext().getResources().getIdentifier("alertTitle", "id", "android"));
    }
}
