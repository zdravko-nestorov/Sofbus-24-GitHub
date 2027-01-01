package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.os.Build;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.IOException;
import java.util.Arrays;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import bg.znestorov.sofbus24.virtualboards.FakeTransportSite;

/**
 * Tests with the connection to the site of the city on Android 7.0
 */
@RunWith(RobolectricTestRunner.class)
public class RsaSocketFactoryTest {

    private static final String[] CITY_URLS = {Constants.VB_URL_COOKIES_API, Constants.VB_URL_VIRTUAL_TABLE_API,
            Constants.ROUTE_CHANGES_API_URL_ADDRESS, "https://sofiatraffic.bg/", "https://WWW.SofiaTraffic.BG/"};

    private static final String[] OTHER_URLS = {Constants.CONFIGURATION_URL, Constants.CONFIGURATION_SOFBUS_24_DB_URL,
            "https://sofiatraffic.bg.example.com/", "https://notsofiatraffic.bg/", "https://example.com/sofiatraffic.bg"};

    @Before
    public void setUp() {
        FakeTransportSite.setUsualConnection(true);
    }

    @After
    public void tearDown() {
        FakeTransportSite.setUsualConnection(false);
    }

    private static HttpsURLConnection open(String url) throws Exception {
        return (HttpsURLConnection) Utils.openConnection(url);
    }

    private static void assertOldWay(String... urls) throws Exception {
        for (String url : urls) {
            assertSame(url, HttpsURLConnection.getDefaultSSLSocketFactory(), open(url).getSSLSocketFactory());
        }
    }

    @Test
    @Config(sdk = 24)
    public void androidSeven_cityHasNoEcdsa() throws Exception {
        for (String url : CITY_URLS) {
            SSLSocketFactory factory = open(url).getSSLSocketFactory();
            assertTrue(url, factory instanceof RsaSocketFactory);
            assertNoEcdsa(factory.getDefaultCipherSuites());
            assertNoEcdsa(factory.getSupportedCipherSuites());
            try (SSLSocket socket = (SSLSocket) factory.createSocket();
                 SSLSocket usual = (SSLSocket) HttpsURLConnection.getDefaultSSLSocketFactory().createSocket()) {
                assertNoEcdsa(socket.getEnabledCipherSuites());
                assertTrue(Arrays.toString(usual.getEnabledCipherSuites()).contains("ECDSA"));
                assertEquals(Arrays.asList(usual.getEnabledProtocols()), Arrays.asList(socket.getEnabledProtocols()));
            }
        }
    }

    @Test
    @Config(sdk = 24)
    public void androidSeven_nameCheckIsTheUsualOne() throws Exception {
        assertSame(HttpsURLConnection.getDefaultHostnameVerifier(), open(CITY_URLS[0]).getHostnameVerifier());
    }

    @Test
    @Config(sdk = 24)
    public void androidSeven_otherServersGoTheOldWay() throws Exception {
        assertOldWay(OTHER_URLS);
    }

    @Test
    @Config(sdk = 24)
    public void androidSevenOne_goesTheOldWay() throws Exception {
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 25);
        try {
            assertOldWay(CITY_URLS);
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 24);
        }
    }

    @Test
    @Config(sdk = {26, 35})
    public void newerAndroid_goesTheOldWay() throws Exception {
        assertOldWay(CITY_URLS);
        assertOldWay(OTHER_URLS);
    }

    /**
     * The other tests have no network, also after the tests here
     */
    @Test
    public void afterTheseTests_networkIsStopped() {
        FakeTransportSite.install();
        FakeTransportSite.setUsualConnection(false);
        assertThrows(IOException.class, () -> Utils.openConnection(Constants.CONFIGURATION_URL));
    }

    private static void assertNoEcdsa(String[] ciphers) {
        assertNotEquals(0, ciphers.length);
        assertFalse(Arrays.toString(ciphers), Arrays.toString(ciphers).contains("ECDSA"));
        assertTrue(Arrays.toString(ciphers), Arrays.toString(ciphers).contains("ECDHE_RSA"));
    }
}
