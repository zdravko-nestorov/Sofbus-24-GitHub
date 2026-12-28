package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;

import java.net.URL;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the rules for the network, read with the code of Android
 */
@RunWith(RobolectricTestRunner.class)
public class NetworkSecurityConfigTest {

    private static final String ISRG_ROOT_X1 = "96BCEC06264976F37460779ACF28C5A7CFE8A3C0AAE11A8FFCEE05C0BDDF08C6";

    private Object config;

    @Before
    public void setUp() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        Object source = ReflectionHelpers.callConstructor(
                Class.forName("android.security.net.config.XmlConfigSource"),
                from(Context.class, context),
                from(int.class, R.xml.network_security_config),
                from(ApplicationInfo.class, context.getApplicationInfo()));
        config = ReflectionHelpers.callConstructor(
                Class.forName("android.security.net.config.ApplicationConfig"),
                from(Class.forName("android.security.net.config.ConfigSource"), source));
    }

    /**
     * Android 7 does not have this certificate, and the newer stops are on this server
     */
    @Test
    public void serverWithTheStops_isKnown() throws Exception {
        assertEquals(Collections.singletonList(ISRG_ROOT_X1),
                getOwnCertificates(new URL(Constants.CONFIGURATION_URL).getHost()));
        assertEquals(Collections.singletonList(ISRG_ROOT_X1),
                getOwnCertificates(new URL(Constants.CONFIGURATION_SOFBUS_24_DB_URL).getHost()));
        assertTrue(hasSystemCertificates(new URL(Constants.CONFIGURATION_URL).getHost()));
    }

    @Test
    public void otherServers_haveOnlyTheSystemCertificates() throws Exception {
        for (String host : new String[]{"www.sofiatraffic.bg", "example.com"}) {
            assertEquals(Collections.emptyList(), getOwnCertificates(host));
            assertTrue(hasSystemCertificates(host));
        }
    }

    @Test
    public void onlyTheTransportSite_canBeOpenedWithoutEncryption() throws Exception {
        assertTrue(isCleartextPermitted("m.sofiatraffic.bg"));
        assertFalse(isCleartextPermitted(new URL(Constants.CONFIGURATION_URL).getHost()));
        assertFalse(isCleartextPermitted("example.com"));
    }

    private boolean isCleartextPermitted(String host) {
        return ReflectionHelpers.callInstanceMethod(config, "isCleartextTrafficPermitted", from(String.class, host));
    }

    private boolean hasSystemCertificates(String host) {
        for (Object source : getSources(host)) {
            if (source.getClass().getSimpleName().equals("SystemCertificateSource")) {
                return true;
            }
        }
        return false;
    }

    private List<String> getOwnCertificates(String host) throws Exception {
        List<String> fingerprints = new ArrayList<>();
        for (Object source : getSources(host)) {
            if (source.getClass().getSimpleName().equals("ResourceCertificateSource")) {
                Set<X509Certificate> certificates = ReflectionHelpers.callInstanceMethod(source, "getCertificates");
                for (X509Certificate certificate : certificates) {
                    StringBuilder fingerprint = new StringBuilder();
                    for (byte b : MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded())) {
                        fingerprint.append(String.format("%02X", b));
                    }
                    fingerprints.add(fingerprint.toString());
                }
            }
        }
        return fingerprints;
    }

    private List<Object> getSources(String host) {
        Object hostConfig = ReflectionHelpers.callInstanceMethod(config, "getConfigForHostname",
                from(String.class, host));
        List<Object> sources = new ArrayList<>();
        for (Object entry : (List<?>) ReflectionHelpers.getField(hostConfig, "mCertificatesEntryRefs")) {
            sources.add(ReflectionHelpers.getField(entry, "mSource"));
        }
        return sources;
    }
}
