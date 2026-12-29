package bg.znestorov.sofbus24.virtualboards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.location.LocationManager;
import android.os.Looper;
import android.text.Html;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.util.ArrayDeque;
import java.util.Deque;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.main.Sofbus24;

/**
 * Tests with the search for a station
 */
@RunWith(RobolectricTestRunner.class)
public class VirtualBoardsFragmentTest {

    // The background tasks wait here, until the test runs them
    private final Deque<Runnable> tasks = new ArrayDeque<>();
    private ActivityController<Sofbus24> controller;

    @Before
    public void setUp() {
        TestSupport.createActivityWithStationsDb();

        // No location, so nothing waits for it
        LocationManager locationManager = RuntimeEnvironment.getApplication().getSystemService(LocationManager.class);
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, false);
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false);

        ShadowPausedAsyncTask.overrideExecutor(tasks::add);
        controller = Robolectric.buildActivity(Sofbus24.class).setup();
        tasks.clear();
    }

    @Test
    public void shortText_hasNoMessageForTheOldText() {
        search("ццц");
        runTasks();
        assertTrue(getMessage(), getMessage().startsWith("Няма намерени спирки"));

        search("ц");
        assertShortText();

        controller.recreate();
        assertShortText();
    }

    @Test
    @Config(qualifiers = "bg-sw800dp-w800dp-h1280dp")
    public void rotationDuringTheSearch_theResultIsShown() {
        search("орлов");
        assertEquals(1, tasks.size());

        // The orientation can not be locked on the large screens
        controller.recreate();
        runTasks();

        assertTrue(getStationsCount() > 0);

        // The search is ready, so it is not started again
        controller.recreate();
        assertEquals(0, tasks.size());
        assertTrue(getStationsCount() > 0);
    }

    @Test
    @Config(qualifiers = "bg-sw800dp-w800dp-h1280dp")
    public void rotationAfterACancelledSearch_doesNotSearchAgain() {
        search("орлов");
        tasks.clear();
        ShadowDialog.getLatestDialog().cancel();
        shadowOf(Looper.getMainLooper()).idle();

        controller.recreate();

        assertEquals(0, tasks.size());
    }

    private int getStationsCount() {
        return ((AbsListView) controller.get().findViewById(R.id.vb_list_grid_view)).getAdapter().getCount();
    }

    private void assertShortText() {
        assertEquals(0, tasks.size());
        assertEquals("ц", ((TextView) controller.get().findViewById(R.id.vb_search)).getText().toString());
        assertEquals(Html.fromHtml(controller.get().getString(R.string.vb_item_search_list)).toString(), getMessage());
    }

    private void search(String text) {
        EditText searchField = controller.get().findViewById(R.id.vb_search);
        searchField.setText(text);
        searchField.onEditorAction(EditorInfo.IME_ACTION_SEARCH);
    }

    private void runTasks() {
        while (!tasks.isEmpty()) {
            tasks.remove().run();
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private String getMessage() {
        return ((TextView) controller.get().findViewById(R.id.vb_list_empty_text)).getText().toString();
    }
}
