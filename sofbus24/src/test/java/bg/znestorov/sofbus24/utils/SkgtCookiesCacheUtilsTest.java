package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

import bg.znestorov.sofbus24.virtualboards.FakeTransportSite;

/**
 * The cookies of the transport site, which the screens and the widget use at the same time
 */
@RunWith(RobolectricTestRunner.class)
public class SkgtCookiesCacheUtilsTest {

    private static final String URL = Constants.VB_URL_VIRTUAL_TABLE_API;

    @Before
    public void setUp() {
        FakeTransportSite.install();
        FakeTransportSite.reset();
        FakeTransportSite.cookies("XSRF-TOKEN=token#; path=/", "sofia_traffic_session=session#; path=/");
        SkgtCookiesCacheUtils.clearCookiesCache();
    }

    @Test
    public void bothCookiesAreSent() throws Exception {
        assertEquals("XSRF-TOKEN=token1; sofia_traffic_session=session1", getSentCookies());
        assertEquals("XSRF-TOKEN=token1; sofia_traffic_session=session1", getSentCookies());
        assertEquals(Collections.singletonList("cookies"), FakeTransportSite.REQUESTS);

        SkgtCookiesCacheUtils.clearCookiesCache();
        assertEquals("XSRF-TOKEN=token2; sofia_traffic_session=session2", getSentCookies());
    }

    /**
     * After an error a widget forgets the cookies while a screen sends its request
     */
    @Test
    public void clearedMeanwhile_bothCookiesAreFromTheSameAnswer() throws Exception {
        AtomicBoolean isStopped = new AtomicBoolean();
        Thread widget = new Thread(() -> {
            while (!isStopped.get()) {
                SkgtCookiesCacheUtils.clearCookiesCache();
            }
        });
        widget.start();
        try {
            for (int i = 0; i < 3000; i++) {
                String cookies = getSentCookies();
                String number = cookies.substring("XSRF-TOKEN=token".length(), cookies.indexOf(';'));
                assertEquals("XSRF-TOKEN=token" + number + "; sofia_traffic_session=session" + number, cookies);
            }
        } finally {
            isStopped.set(true);
            widget.join();
        }
    }

    /**
     * The site may be slow, so nobody should wait for a request of another screen
     */
    @Test
    public void slowSite_theCookiesAreNotLocked() throws Exception {
        AtomicBoolean isWaiting = new AtomicBoolean();
        FakeTransportSite.beforeAnswer(() -> {
            Thread other = new Thread(SkgtCookiesCacheUtils::clearCookiesCache);
            other.start();
            try {
                other.join(2000);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            isWaiting.set(other.isAlive());
        });
        getSentCookies();

        assertFalse("The other thread waits for the site", isWaiting.get());
    }

    private static String getSentCookies() throws Exception {
        return Utils.openUrlPostConnection(URL, "{}").getRequestProperty("cookie");
    }

}
