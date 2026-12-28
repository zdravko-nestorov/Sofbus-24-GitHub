package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import bg.znestorov.sofbus24.TestSupport;

/**
 * Tests with the words that TalkBack reads in the place of the icons
 */
@RunWith(RobolectricTestRunner.class)
public class TextViewWithImagesTest {

    private static final String TIMES = "5 [img src=ic_vb_wheelchair alt=vb_time_vehicle_extras_wheelchair/]"
            + " [img src=ic_vb_wifi alt=vb_time_vehicle_extras_wifi/], 12"
            + " [img src=ic_vb_air_conditioning alt=vb_time_vehicle_extras_air_conditioning/]";

    private final TextViewWithImages view = new TextViewWithImages(TestSupport.createActivity());

    @Test
    public void icons_areReadAsWords() {
        view.setText(TIMES);

        assertEquals("5 Нископодов Wi-Fi, 12 Климатик", view.getContentDescription());
        assertEquals("The icons are still in the text", TIMES, view.getText().toString());
    }

    @Test
    @Config(qualifiers = "en")
    public void icons_areReadAsEnglishWords() {
        view.setText(TIMES);

        assertEquals("5 Low-floor Wi-Fi, 12 Air conditioning", view.getContentDescription());
    }

    @Test
    public void textWithoutIcons_isReadAsItIs() {
        view.setText(TIMES);
        view.setText("5, 12");

        assertNull(view.getContentDescription());
    }
}
