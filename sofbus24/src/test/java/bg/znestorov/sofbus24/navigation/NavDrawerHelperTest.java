package bg.znestorov.sofbus24.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.FragmentActivity;

import com.google.android.gms.maps.model.LatLng;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.ClosestStationsMap;
import bg.znestorov.sofbus24.main.DroidTrans;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.Sofbus24;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the side menu
 */
@RunWith(RobolectricTestRunner.class)
public class NavDrawerHelperTest {

    private static final int CLOSEST_STATIONS_LIST = 4;

    // The background tasks wait here and are not run
    private final List<Runnable> tasks = new ArrayList<>();
    private Application application;

    @Before
    public void setUp() {
        application = RuntimeEnvironment.getApplication();
        TestSupport.createActivityWithStationsDb();

        // No location, so nothing waits for it
        LocationManager locationManager = application.getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
    }

    @Test
    public void closestStationsList_isOpenedAfterTheAnswerForTheLocation() {
        Activity activity = Robolectric.buildActivity(Sofbus24.class).setup().get();
        assertNull(shadowOf(activity).getLastRequestedPermission());
        tasks.clear();

        ListView menu = activity.findViewById(R.id.navigation_drawer_listview);
        menu.performItemClick(null, CLOSEST_STATIONS_LIST, CLOSEST_STATIONS_LIST);

        ShadowActivity.PermissionsRequest question = shadowOf(activity).getLastRequestedPermission();
        assertNotNull("The location is not asked for", question);
        assertEquals("The location is searched before the answer", 0, tasks.size());

        int[] answers = new int[question.requestedPermissions.length];
        Arrays.fill(answers, PackageManager.PERMISSION_DENIED);
        activity.onRequestPermissionsResult(question.requestCode, question.requestedPermissions, answers);

        assertEquals("The location is searched after the answer", 1, tasks.size());
    }

    /**
     * The menu gets wider with a larger font, but a part of the screen stays next to it
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void menu_noWordIsBroken() {
        for (String screen : new String[]{"bg-w320dp-h568dp-port-xhdpi", "bg-w360dp-h640dp-port-xhdpi",
                "bg-w640dp-h360dp-land-xhdpi", "bg-sw600dp-w600dp-h960dp-port-xhdpi"}) {
            for (float font : new float[]{1f, 1.3f, 2f}) {
                RuntimeEnvironment.setQualifiers(screen);
                RuntimeEnvironment.setFontScale(font);
                FragmentActivity activity = Robolectric.buildActivity(Sofbus24.class).setup().get();
                ListView menu = activity.findViewById(R.id.navigation_drawer_listview);
                int width = menu.getLayoutParams().width / 2;
                String text = screen + ", " + font + ", " + width;
                assertTrue(text, width >= 240 && (font > 1 || width == 240));
                assertTrue(text, width <= activity.getResources().getConfiguration().screenWidthDp - 40);

                for (int i = 0; i < menu.getAdapter().getCount(); i++) {
                    View row = menu.getAdapter().getView(i, null, menu);
                    TextView name = row.findViewById(R.id.navigation_drawer_list_text);
                    if (name == null) {
                        continue;
                    }
                    row.measure(View.MeasureSpec.makeMeasureSpec(width * 2, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    for (int line = 0; line < name.getLineCount() - 1; line++) {
                        char last = name.getText().charAt(name.getLayout().getLineEnd(line) - 1);
                        assertTrue(text + ", " + name.getText() + ", line " + line, last == ' ' || last == '-');
                    }
                }
            }
        }
    }

    @Test
    public void back_closesTheMenuFirst() {
        assertBackClosesTheMenuFirst(new Intent(application, Sofbus24.class), Sofbus24.class);
        assertBackClosesTheMenuFirst(new Intent(application, ClosestStationsMap.class)
                .putExtra(ClosestStationsMap.BUNDLE_IS_CS_MAP_HOME_SCREEN, true), ClosestStationsMap.class);
        assertBackClosesTheMenuFirst(new Intent(application, DroidTrans.class)
                .putExtra(DroidTrans.BUNDLE_IS_DROID_TRANS_HOME_SCREEN, true)
                .putExtra(Constants.BUNDLE_DROID_TRANS, new LatLng(42.69, 23.34)), DroidTrans.class);
    }

    private <T extends FragmentActivity> void assertBackClosesTheMenuFirst(Intent intent, Class<T> homeScreen) {
        T activity = Robolectric.buildActivity(homeScreen, intent).setup().get();
        DrawerLayout menu = activity.findViewById(R.id.navigation_drawer_layout);
        menu.openDrawer(GravityCompat.START, false);
        assertTrue(menu.isDrawerOpen(GravityCompat.START));

        activity.getOnBackPressedDispatcher().onBackPressed();
        assertFalse(homeScreen.getSimpleName() + " is closed", activity.isFinishing());

        // The menu closes with an animation
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        menu.computeScroll();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse("The menu is open", menu.isDrawerOpen(GravityCompat.START));

        activity.getOnBackPressedDispatcher().onBackPressed();
        assertTrue(activity.isFinishing());
    }
}
