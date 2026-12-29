package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.URLSpan;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.virtualboards.FakeTransportSite;

/**
 * Tests with the screens for the route changes, from the side menu to one notice
 */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "bg-w360dp-h640dp")
public class RouteChangesTest {

    private static final int ROUTE_CHANGES = 5;
    private static final String SITE_ERROR = "Сайтът на ЦГМ не отговаря";
    private static final byte[] NO_NOTICES = {10, 5, 10, 3, '2', '.', '0'};

    @Before
    public void setUp() {
        FakeTransportSite.install();
        FakeTransportSite.reset();
        TestSupport.createActivityWithStationsDb();
        ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
    }

    @Test
    public void menu_opensTheList() throws IOException {
        FakeTransportSite.answer(200, readFile());

        Intent intent = chooseFromTheMenu();

        assertNotNull("The list is not opened", intent);
        assertEquals(RouteChanges.class.getName(), intent.getComponent().getClassName());
        assertEquals(1, Collections.frequency(FakeTransportSite.REQUESTS, "alerts"));
        ListView list = Robolectric.buildActivity(RouteChanges.class, intent).setup().get()
                .findViewById(android.R.id.list);
        assertEquals("6 notices and the source of the data", 7, list.getAdapter().getCount());
    }

    @Test
    @Config(qualifiers = "bg-sw600dp-w600dp-h960dp")
    public void menu_opensAWindowOnATablet() throws IOException {
        FakeTransportSite.answer(200, readFile());

        assertEquals(RouteChangesDialog.class.getName(), chooseFromTheMenu().getComponent().getClassName());
    }

    @Test
    public void menu_noAnswerShowsAMessage() {
        FakeTransportSite.answer(new SocketTimeoutException());
        assertMessage(SITE_ERROR);
        FakeTransportSite.reset();
        FakeTransportSite.answer(500, "error");
        assertMessage(SITE_ERROR);
        FakeTransportSite.reset();
        FakeTransportSite.answer(200, "");
        assertMessage(SITE_ERROR);
        FakeTransportSite.reset();
        FakeTransportSite.answer(200, "<html>error</html>");
        assertMessage(SITE_ERROR);
        FakeTransportSite.reset();
        FakeTransportSite.answer(new UnknownHostException());
        assertMessage("проверете вашата интернет връзка");
        FakeTransportSite.reset();
        FakeTransportSite.answer(200, NO_NOTICES);
        assertMessage("няма обявени промени");
    }

    /**
     * The sign of the refresh must stop after every answer
     */
    @Test
    public void refresh_errorKeepsTheOldList() {
        FakeTransportSite.answer(new SocketTimeoutException());
        RouteChanges activity = open(notice("Автобус 9", "01.12.2026"));

        refresh(activity);

        assertTrue(ShadowToast.getTextOfLatestToast(), ShadowToast.getTextOfLatestToast().contains(SITE_ERROR));
        assertEquals(1, activity.getListAdapter().getCount());
    }

    @Test
    public void refresh_noNoticesAnyMore() {
        FakeTransportSite.answer(200, NO_NOTICES);
        RouteChanges activity = open(notice("Автобус 9", "01.12.2026"));

        refresh(activity);

        assertEquals(0, activity.getListAdapter().getCount());
        assertEquals(View.VISIBLE, activity.findViewById(android.R.id.empty).getVisibility());
    }

    @Test
    public void rotation_keepsTheListAndTheTime() {
        Bundle state = new Bundle();
        Robolectric.buildActivity(RouteChanges.class, listIntent(notice("Автобус 9", "01.12.2026")))
                .setup().saveInstanceState(state);
        state.putString("LOAD TIME", "01.12.2026, 10:00");

        RouteChanges activity = Robolectric.buildActivity(RouteChanges.class, new Intent())
                .setup(state).get();

        assertEquals("Автобус 9", ((RouteChangesEntity) activity.getListAdapter().getItem(0)).getTitle());
        assertEquals("01.12.2026, 10:00", activity.getActionBar().getSubtitle().toString());
    }

    @Test
    public void row_opensTheNotice_andTheSourceDoesNot() {
        RouteChanges activity = open(notice("Автобус 9", ""));
        ListView list = activity.getListView();

        list.performItemClick(null, 1, 1);
        assertNull(shadowOf(activity).getNextStartedActivity());

        list.performItemClick(null, 0, 0);
        Activity news = Robolectric.buildActivity(RouteChangesNews.class,
                shadowOf(activity).getNextStartedActivity()).setup().get();
        assertEquals("Автобус 9", getText(news, R.id.route_changes_news_title));
        assertEquals("Спирка А < Б", getText(news, R.id.route_changes_news_article_body).trim());
        assertEquals(View.GONE, news.findViewById(R.id.route_changes_news_valid_from).getVisibility());
        assertTrue(news.findViewById(R.id.route_changes_credit).isShown());
    }

    @Test
    public void date_canBeRead() {
        for (int themeId : new int[]{R.style.AppThemeLight, R.style.AppThemeDark, R.style.AppThemeAmoled}) {
            Activity activity = Robolectric.buildActivity(Activity.class).get();
            activity.setTheme(themeId);
            int back = themeId == R.style.AppThemeLight ? 0xFFFFFFFF
                    : activity.getColor(themeId == R.style.AppThemeDark
                    ? R.color.app_dark_theme_background : R.color.app_amoled_theme_background);
            for (int[] ids : new int[][]{
                    {R.layout.activity_route_changes_list_item, R.id.route_changes_item_valid_from_date},
                    {R.layout.activity_route_changes_news, R.id.route_changes_news_valid_from_date}}) {
                TextView date = activity.getLayoutInflater().inflate(ids[0], null).findViewById(ids[1]);
                double contrast = androidx.core.graphics.ColorUtils.calculateContrast(
                        date.getCurrentTextColor(), back);
                assertTrue(themeId + ": " + Integer.toHexString(back) + " " + contrast, contrast >= 4.5);
            }
        }
    }

    @Test
    public void source_hasALinkToTheLicence() {
        assertSource(open(notice("Автобус 9", "")), "Център за градска мобилност и Столична община, CC\u00a0BY\u00a04.0");
    }

    private static void assertSource(RouteChanges activity, String source) {
        ListView list = activity.getListView();
        TextView credit = (TextView) list.getAdapter().getView(1, null, list);
        assertTrue(credit.getText().toString(), credit.getText().toString().endsWith(source));
        URLSpan[] links = ((Spanned) credit.getText()).getSpans(0, credit.length(), URLSpan.class);
        assertEquals(1, links.length);
        assertEquals("https://creativecommons.org/licenses/by/4.0/", links[0].getURL());
    }

    private static void assertMessage(String message) {
        ShadowToast.reset();
        assertNull("A list is opened", chooseFromTheMenu());
        String text = ShadowToast.getTextOfLatestToast();
        assertTrue(text, text != null && text.contains(message));
    }

    private static Intent chooseFromTheMenu() {
        Activity activity = Robolectric.buildActivity(Sofbus24.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        FakeTransportSite.REQUESTS.clear();
        while (shadowOf(activity).getNextStartedActivity() != null) {
            // The activities that are started before the click
        }

        ListView menu = activity.findViewById(R.id.navigation_drawer_listview);
        menu.performItemClick(null, ROUTE_CHANGES, ROUTE_CHANGES);
        shadowOf(Looper.getMainLooper()).idle();

        return shadowOf(activity).getNextStartedActivity();
    }

    private static void refresh(RouteChanges activity) {
        activity.onOptionsItemSelected(new RoboMenuItem(R.id.action_route_changes_refresh));
        shadowOf(Looper.getMainLooper()).idle();

        SwipeRefreshLayout sign = activity.findViewById(R.id.route_changes_swipe_refresh);
        assertFalse("The refresh does not stop", sign.isRefreshing());
    }

    private static RouteChanges open(RouteChangesEntity notice) {
        return Robolectric.buildActivity(RouteChanges.class, listIntent(notice)).setup().get();
    }

    private static Intent listIntent(RouteChangesEntity notice) {
        return new Intent().putExtra(RouteChanges.BUNDLE_ROUTE_CHANGES_NEWS_LIST,
                new ArrayList<>(Collections.singletonList(notice)));
    }

    private static RouteChangesEntity notice(String title, String date) {
        return new RouteChangesEntity(title, date, "<p>Спирка А &lt; Б</p>");
    }

    private static String getText(Activity activity, int id) {
        return ((TextView) activity.findViewById(id)).getText().toString();
    }

    private static byte[] readFile() throws IOException {
        try (InputStream in = RouteChangesTest.class.getResourceAsStream("/route/changes/alerts.pb")) {
            return in.readAllBytes();
        }
    }
}
