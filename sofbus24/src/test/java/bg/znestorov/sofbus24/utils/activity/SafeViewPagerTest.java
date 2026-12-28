package bg.znestorov.sofbus24.utils.activity;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowMotionEvent;

import bg.znestorov.sofbus24.main.R;

/**
 * Tests with a touch of two fingers on the screens with pages
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = SafeViewPagerTest.PhoneMotionEvent.class)
public class SafeViewPagerTest {

    private static final int[][] SCREENS = {
            {R.layout.activity_sofbus24_fragment, R.id.sofbus24_pager},
            {R.layout.activity_public_transport, R.id.pt_pager},
            {R.layout.activity_metro_schedule, R.id.metro_schedule_pager}};
    private static final int FIRST_FINGER = 0;
    private static final int SECOND_FINGER = 1;

    @Test
    public void firstFingerIsUpBeforeTheMove() {
        for (int[] screen : SCREENS) {
            ViewPager pager = createPager(screen);

            pager.onInterceptTouchEvent(createEvent(MotionEvent.ACTION_DOWN, FIRST_FINGER, 300));
            pager.onInterceptTouchEvent(createEvent(MotionEvent.ACTION_MOVE, SECOND_FINGER, 200));

            assertEquals(0, pager.getCurrentItem());
        }
    }

    @Test
    public void firstFingerIsUpDuringTheSwipe() {
        for (int[] screen : SCREENS) {
            ViewPager pager = createPager(screen);

            pager.onTouchEvent(createEvent(MotionEvent.ACTION_DOWN, FIRST_FINGER, 300));
            pager.onTouchEvent(createEvent(MotionEvent.ACTION_MOVE, FIRST_FINGER, 200));
            pager.onTouchEvent(createEvent(MotionEvent.ACTION_MOVE, SECOND_FINGER, 100));

            assertEquals(0, pager.getCurrentItem());
        }
    }

    private static ViewPager createPager(int[] screen) {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        activity.setTheme(R.style.AppThemeLight);
        controller.setup();
        activity.setContentView(screen[0]);
        ViewPager pager = activity.findViewById(screen[1]);
        pager.setAdapter(new EmptyPages());
        shadowOf(Looper.getMainLooper()).idle();
        return pager;
    }

    private static MotionEvent createEvent(int action, int finger, float x) {
        MotionEvent.PointerProperties properties = new MotionEvent.PointerProperties();
        properties.id = finger;
        MotionEvent.PointerCoords place = new MotionEvent.PointerCoords();
        place.x = x;
        place.y = 200;
        return MotionEvent.obtain(0, 0, action, 1, new MotionEvent.PointerProperties[]{properties},
                new MotionEvent.PointerCoords[]{place}, 0, 0, 1, 1, 0, 0, 0, 0);
    }

    /**
     * A phone answers for a finger that is not in the event with another exception than Robolectric
     */
    @Implements(MotionEvent.class)
    public static class PhoneMotionEvent extends ShadowMotionEvent {

        @Implementation
        protected static float nativeGetAxisValue(long pointer, int axis, int finger, int history) {
            try {
                return ShadowMotionEvent.nativeGetAxisValue(pointer, axis, finger, history);
            } catch (IllegalStateException e) {
                throw new IllegalArgumentException("pointerIndex out of range", e);
            }
        }
    }

    private static class EmptyPages extends PagerAdapter {

        @Override
        public int getCount() {
            return 3;
        }

        @Override
        public Object instantiateItem(ViewGroup container, int position) {
            View page = new View(container.getContext());
            container.addView(page);
            return page;
        }

        @Override
        public void destroyItem(ViewGroup container, int position, Object page) {
            container.removeView((View) page);
        }

        @Override
        public boolean isViewFromObject(View view, Object page) {
            return view == page;
        }
    }
}
