package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.Rect;
import android.view.View;
import android.view.WindowInsets;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import bg.znestorov.sofbus24.TestSupport;

/**
 * Tests with the place of the content between the system bars
 */
@RunWith(RobolectricTestRunner.class)
public class EdgeToEdgeUtilsTest {

    private static final Insets STATUS_BAR = Insets.of(0, 24, 0, 0);

    @Test
    public void landscape_contentIsNextToTheSystemButtons() {
        assertEquals(new Rect(0, 24, 48, 0), getContentPadding(Insets.of(0, 0, 48, 0)));
        assertEquals(new Rect(48, 24, 0, 0), getContentPadding(Insets.of(48, 0, 0, 0)));
    }

    @Test
    public void portrait_contentIsAboveTheSystemButtons() {
        assertEquals(new Rect(0, 24, 0, 48), getContentPadding(Insets.of(0, 0, 0, 48)));
    }

    @Test
    public void landscape_contentIsNextToTheCamera() {
        assertEquals(new Rect(30, 24, 48, 0), getContentPadding(Insets.of(0, 0, 48, 0), Insets.of(30, 0, 0, 0)));
        assertEquals(new Rect(48, 24, 30, 0), getContentPadding(Insets.of(48, 0, 0, 0), Insets.of(0, 0, 30, 0)));

        // The buttons are over the camera, and with gestures there are no buttons on the side
        assertEquals(new Rect(0, 24, 48, 0), getContentPadding(Insets.of(0, 0, 48, 0), Insets.of(0, 0, 30, 0)));
        assertEquals(new Rect(30, 24, 0, 16), getContentPadding(Insets.of(0, 0, 0, 16), Insets.of(30, 0, 0, 0)));
    }

    /**
     * The camera is in the status bar, so there is nothing more to add
     */
    @Test
    public void portrait_theCameraTakesNoMorePlace() {
        assertEquals(new Rect(0, 24, 0, 48), getContentPadding(Insets.of(0, 0, 0, 48), Insets.of(0, 24, 0, 0)));
    }

    private static Rect getContentPadding(Insets systemButtons) {
        return getContentPadding(systemButtons, Insets.NONE);
    }

    private static Rect getContentPadding(Insets systemButtons, Insets camera) {
        Activity activity = TestSupport.createActivity();
        EdgeToEdgeUtils.fixActionBar(activity);

        View content = activity.findViewById(android.R.id.content);
        content.dispatchApplyWindowInsets(new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), STATUS_BAR)
                .setInsets(WindowInsets.Type.navigationBars(), systemButtons)
                .setInsets(WindowInsets.Type.displayCutout(), camera)
                .build());

        return new Rect(content.getPaddingLeft(), content.getPaddingTop(),
                content.getPaddingRight(), content.getPaddingBottom());
    }
}
