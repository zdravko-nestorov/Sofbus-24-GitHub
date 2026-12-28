package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Looper;
import android.text.Layout;
import android.view.View;
import android.widget.TextView;

import com.nostra13.universalimageloader.core.ImageLoader;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Date;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Tests with the name of the stop on the screen with the arrivals
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VirtualBoardsTimeTest {

    private static final String PORTRAIT = "bg-w360dp-h640dp-port-xhdpi";
    private static final String LANDSCAPE = "bg-w640dp-h360dp-land-xhdpi";
    private static final String SHORT_NAME = "ПЛ. ОРЛОВ МОСТ";
    // The longest name in the database with the stops
    private static final String LONG_NAME = "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ";

    @Before
    public void setUp() {
        Activity activity = TestSupport.createActivityWithStationsDb();

        // Do not download the picture of the stop
        ImageLoader.getInstance().init(ActivityUtils.initImageLoader(activity));
        ImageLoader.getInstance().denyNetworkDownloads(true);
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    public void portrait_theNumberAfterALongNameIsVisible() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME));
    }

    @Test
    @Config(qualifiers = PORTRAIT, fontScale = 2f)
    public void portraitWithTheLargestFont_theNumberAfterALongNameIsVisible() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME));
    }

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 2f)
    public void landscapeWithTheLargestFont_theNumberAfterALongNameIsVisible() throws Exception {
        assertWholeCaptionIsVisible(open(LONG_NAME));
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    public void normalFont_thePictureHasTheSameHeight() throws Exception {
        for (String name : new String[]{SHORT_NAME, LONG_NAME}) {
            Activity activity = open(name);

            int height = activity.getResources().getDimensionPixelSize(R.dimen.vb_time_image_street_view_height);
            assertEquals(height, activity.findViewById(R.id.vb_time_street_view_image).getHeight());
            assertEquals(height, activity.findViewById(R.id.vb_time_street_view).getHeight());
        }
    }

    @Test
    public void percentInTheName() throws Exception {
        TextView caption = open("100% ПАРК").findViewById(R.id.vb_time_station_caption);

        assertEquals("100% ПАРК (2696)", caption.getText().toString());
    }

    private static void assertWholeCaptionIsVisible(Activity activity) {
        View picture = activity.findViewById(R.id.vb_time_street_view);
        TextView caption = activity.findViewById(R.id.vb_time_station_caption);
        assertTrue(caption.getText().toString().endsWith("(2696)"));

        // The text is not wider than its view and has no dots at the end
        Layout layout = caption.getLayout();
        for (int line = 0; line < layout.getLineCount(); line++) {
            assertEquals(0, layout.getEllipsisCount(line));
            assertTrue("line " + line, layout.getLineRight(line) <= caption.getWidth());
        }

        // The date and the time of the information are not cut too
        Layout currentTime = ((TextView) activity.findViewById(R.id.vb_time_current_time)).getLayout();
        for (int line = 0; line < currentTime.getLineCount(); line++) {
            assertEquals("the time, line " + line, 0, currentTime.getEllipsisCount(line));
        }

        // The whole view is inside the picture and does not go under the button
        Rect visible = new Rect();
        assertTrue(caption.getLocalVisibleRect(visible));
        assertEquals(new Rect(0, 0, caption.getWidth(), caption.getHeight()), visible);
        Rect captionBounds = TestSupport.getBounds(picture, R.id.vb_time_station_caption);
        Rect button = TestSupport.getBounds(picture, R.id.vb_time_street_view_button);
        assertFalse(captionBounds + " is next to " + button, Rect.intersects(captionBounds, button));
    }

    private static Activity open(String name) throws Exception {
        StationEntity station = new StationEntity("2220", "2696", name, "42.6199401895",
                "23.2973613422", VehicleTypeEnum.BTT, "");
        Intent intent = new Intent().putExtra(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION,
                new VirtualBoardsStationEntity(station, new Date(0), new Date(0), new ArrayList<>()));
        Activity activity = Robolectric.buildActivity(VirtualBoardsTime.class, intent).setup().get();

        // The name is shown after the end of the download of the picture
        View bar = activity.findViewById(R.id.vb_time_bar);
        for (int i = 0; i < 100 && bar.getVisibility() != View.VISIBLE; i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(View.VISIBLE, bar.getVisibility());
        return activity;
    }
}
