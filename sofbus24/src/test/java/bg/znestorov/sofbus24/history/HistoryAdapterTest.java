package bg.znestorov.sofbus24.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Collections;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the rows of the history
 */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "bg-w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HistoryAdapterTest {

    @Test
    @Config(fontScale = 2f)
    public void largestFont_theDateIsBelowTheText() {
        View row = createRow();

        Rect type = TestSupport.getBounds(row, R.id.history_item_search_type);
        Rect date = TestSupport.getBounds(row, R.id.history_item_search_date);
        assertTrue(type + " is above " + date, type.bottom <= date.top);
    }

    @Test
    public void normalFont_theDateIsRightBelowTheImage() {
        for (String density : TestSupport.DENSITIES) {
            RuntimeEnvironment.setQualifiers("+" + density);
            View row = createRow();

            View imageView = row.findViewById(R.id.history_item_image_layout);
            int margin = ((ViewGroup.MarginLayoutParams) imageView.getLayoutParams()).bottomMargin;
            Rect image = TestSupport.getBounds(row, R.id.history_item_image_layout);
            Rect date = TestSupport.getBounds(row, R.id.history_item_search_date);
            assertEquals(density, image.bottom + margin, date.top);
            assertEquals(density, image.left, date.left);
        }
    }

    /**
     * The letter is Cyrillic in some lines, but it looks the same
     */
    @Test
    public void lineWithX_isShownWithX() {
        for (String number : new String[]{"X9", "\u04259"}) {
            String title = getTitle(createRow("ПОСОКА (" + number + ")", VehicleTypeEnum.BUS));
            assertTrue(title, title.endsWith(" X9"));
        }
    }

    @Test
    public void lineWithACyrillicLetter_isShownInTheLanguageOfTheApplication() {
        assertEquals("Автобус У2", getTitle(createRow("ПОСОКА (У2)", VehicleTypeEnum.BUS)));

        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        String title = getTitle(createRow("POSOKA (У2)", VehicleTypeEnum.BUS));
        assertTrue(title, title.endsWith(" U2"));
    }

    @Test
    public void nameWithABracket_isNotCut() {
        String title = getTitle(createRow("Ж.К. МЛАДОСТ (ИЗТОК) (1287)", VehicleTypeEnum.BTT));
        assertTrue(title, title.contains("Ж.К. МЛАДОСТ (ИЗТОК)"));
    }

    @Test
    public void nameWithATag_isShownAsItIs() {
        String title = getTitle(createRow("Вкъщи <до парка> (1287)", VehicleTypeEnum.BTT));
        assertEquals("Вкъщи <до парка>", title.trim());
        title = getTitle(createRow("У-ще &quot;Васил Левски&quot; (1287)", VehicleTypeEnum.BTT));
        assertEquals("У-ще \"Васил Левски\"", title.trim());
    }

    /**
     * The history keeps the Latin spellings of the previous versions too
     */
    @Test
    public void metroStation_isShownWithoutTheWordInEveryLatinSpelling() {
        for (String word : new String[]{"METROSTANTSIA", "METROSTANCIYA"}) {
            String title = getTitle(createRow(word + " SERDIKA (2965)", VehicleTypeEnum.BTT));
            assertEquals("SERDIKA", title.trim());
        }
    }

    @Test
    public void stopOnRequest_theEndingIsInTheSmallLine() {
        View row = createRow("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ (2696)", VehicleTypeEnum.BTT);

        assertEquals("РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР", getTitle(row));
        assertEquals("Спирка номер: 2696 \u00b7 по желание", getSubtitle(row));
    }

    /**
     * A line has a direction under it, which is shown as it is
     */
    @Test
    public void line_theDirectionKeepsTheEnding() {
        View row = createRow("КВ. БОЯНА - ПО ЖЕЛАНИЕ (64)", VehicleTypeEnum.BUS);

        assertEquals("КВ. БОЯНА - ПО ЖЕЛАНИЕ", getSubtitle(row).trim());
    }

    @Test
    @Config(qualifiers = "en-w360dp-h640dp-xhdpi")
    public void stopOnRequest_isRecognisedInTheSavedName() {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
        Activity activity = TestSupport.createActivity();
        HistoryEntity search = new HistoryEntity("RAZKLONA - PO ZHELANIE (2696)", "28.12.2026, 12:00:00",
                VehicleTypeEnum.BTT);
        search.setOriginalValue("РАЗКЛОНА - ПО ЖЕЛАНИЕ (2696)");

        View row = new HistoryAdapter(activity, Collections.singletonList(search)).getView(0, null, null);

        assertEquals("RAZKLONA", getTitle(row));
        assertEquals("Stop number: 2696 \u00b7 on request", getSubtitle(row));
        assertEquals("РАЗКЛОНА - ПО ЖЕЛАНИЕ (2696)", search.getOriginalValue());
    }

    private static String getSubtitle(View row) {
        return ((TextView) row.findViewById(R.id.history_item_search_type)).getText().toString();
    }

    private static String getTitle(View row) {
        return ((TextView) row.findViewById(R.id.history_item_search_text)).getText().toString();
    }

    private static View createRow() {
        return createRow("ПЛ. ОРЛОВ МОСТ (1287)", VehicleTypeEnum.BTT);
    }

    private static View createRow(String value, VehicleTypeEnum type) {
        Activity activity = TestSupport.createActivity();
        HistoryEntity search = new HistoryEntity(value, "28.12.2026, 12:00:00", type);
        View row = new HistoryAdapter(activity, Collections.singletonList(search)).getView(0, null, null);
        TestSupport.layoutRow(row);
        return row;
    }
}
