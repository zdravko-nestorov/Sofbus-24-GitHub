package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;

/**
 * Tests with the texts of the pictures: TalkBack reads a name for each button and skips the decoration
 */
@RunWith(RobolectricTestRunner.class)
public class ImageDescriptionsTest {

    private static final String[] SCREENS = {
            "bg-w320dp-h480dp-small-port", "bg-w360dp-h640dp-normal-port", "bg-w640dp-h360dp-normal-land",
            "bg-sw600dp-w600dp-h960dp-large-port", "bg-sw600dp-w960dp-h600dp-large-land",
            "bg-sw800dp-w800dp-h1280dp-xlarge-port", "bg-sw800dp-w1280dp-h800dp-xlarge-land"};

    // The code gives a text to these pictures, because it depends on the content
    private static final List<Integer> TEXT_FROM_THE_CODE = Arrays.asList(
            R.id.favourites_item_bg_image, R.id.cs_list_item_favourite, R.id.metro_schedule_favourite,
            R.id.pt_item_favourite, R.id.pt_schedule_favourite, R.id.vb_item_favourite,
            R.id.navigation_drawer_list_home_img);

    @Test
    public void pictures_haveNamesOrAreHidden() throws Exception {
        for (String screen : SCREENS) {
            RuntimeEnvironment.setQualifiers(screen);
            Activity activity = TestSupport.createActivity();

            int layouts = 0;
            for (Field field : R.layout.class.getFields()) {
                if (field.getName().startsWith("activity_") && !isMap(field.getName())) {
                    View root = activity.getLayoutInflater().inflate(field.getInt(null), null);
                    assertPictures(screen + " " + field.getName(), root);
                    layouts++;
                }
            }
            assertTrue("Only " + layouts + " layouts", layouts > 30);
        }
    }

    // The map can't be opened in a test
    private static boolean isMap(String layout) {
        return layout.endsWith("_map") || layout.equals("activity_map_station")
                || layout.equals("activity_map_station_route");
    }

    private static void assertPictures(String path, View view) {
        // The other classes are from the libraries, like the circle of the "pull to refresh"
        boolean isPicture = view.getClass() == ImageView.class || view.getClass() == ImageButton.class;
        if (isPicture && !TEXT_FROM_THE_CODE.contains(view.getId())) {
            String name = path + (view.getId() == View.NO_ID
                    ? "" : " " + view.getResources().getResourceEntryName(view.getId()));
            boolean isHidden = view.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO;
            boolean hasText = !TextUtils.isEmpty(view.getContentDescription());
            assertTrue(name, isHidden || hasText);
            assertFalse(name, isHidden && view instanceof ImageButton);
        }

        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                assertPictures(path, ((ViewGroup) view).getChildAt(i));
            }
        }
    }
}
