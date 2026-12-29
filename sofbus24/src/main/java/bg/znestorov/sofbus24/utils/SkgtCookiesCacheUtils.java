package bg.znestorov.sofbus24.utils;

import static bg.znestorov.sofbus24.utils.Constants.VB_COOKIES_EXPIRATION_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_COOKIES_SOFIA_TRAFFIC_SESSION_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_COOKIES_XSRF_TOKEN_API;
import static bg.znestorov.sofbus24.utils.Constants.VB_URL_COOKIES_API;

import android.os.AsyncTask;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

public class SkgtCookiesCacheUtils {

    private static Date expiresAt;
    private static String xsrfToken;
    private static String sofiaTrafficSession;
    // Why the last cookies were not taken and when
    private static IOException lastError;
    private static long lastErrorTime;

    /**
     * Take the cookies before they are needed, so the first arrivals are shown faster
     */
    public static void prepareCookies() {
        long startTime = System.nanoTime();
        new AsyncTask<Void, Void, Void>() {
            @Override
            protected Void doInBackground(Void... params) {
                try {
                    getXsrfToken(startTime);
                } catch (IOException | RuntimeException e) {
                    // The user has not asked for anything yet, and the arrivals will try again
                }
                return null;
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    public static String getXsrfToken() throws IOException {
        return getXsrfToken(System.nanoTime());
    }

    private static synchronized String getXsrfToken(long startTime) throws IOException {
        if (isCookieValid(xsrfToken)) {
            return xsrfToken;
        }

        // The site did not answer while this request was waiting, so do not ask it again
        if (lastError != null && lastErrorTime - startTime > 0) {
            throw lastError;
        }

        try {
            resetCookiesCache();
        } catch (IOException e) {
            lastError = e;
            lastErrorTime = System.nanoTime();
            throw e;
        }
        return xsrfToken;
    }

    public static synchronized String getSofiaTrafficSession() throws IOException {
        if (isCookieValid(sofiaTrafficSession)) {
            return sofiaTrafficSession;
        }
        resetCookiesCache();
        return sofiaTrafficSession;
    }

    /**
     * Forget the cookies, so the next request takes new ones
     */
    public static synchronized void clearCookiesCache() {
        expiresAt = null;
        xsrfToken = null;
        sofiaTrafficSession = null;
    }

    private static boolean isCookieValid(String cookie) {
        return cookie != null && expiresAt != null && new Date().before(expiresAt);
    }

    private static synchronized void resetCookiesCache() throws IOException {
        clearCookiesCache();
        fetchCookies();

        if (xsrfToken == null || sofiaTrafficSession == null) {
            throw new IOException("The transport site did not send both cookies");
        }

        // Only good cookies can be used again
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.MINUTE, VB_COOKIES_EXPIRATION_API);
        expiresAt = calendar.getTime();
    }

    private static void fetchCookies(Object... params) throws IOException {
        // Create a new URL connection to download the cookies
        HttpURLConnection connection = Utils.openConnection(String.format(VB_URL_COOKIES_API, params));
        boolean isReadToTheEnd = false;

        // Retrieve the list of cookies
        try {
            // The method for the headers hides the network errors, so ask for the code first
            int code = connection.getResponseCode();

            List<String> cookies = connection.getHeaderFields().get("Set-Cookie");
            if (cookies != null) {
                processCookies(cookies);
            }

            // After that the request for the arrivals can use the same connection
            if (code == HttpURLConnection.HTTP_OK) {
                try (InputStream answer = connection.getInputStream()) {
                    while (answer.read() != -1) {
                        // The answer itself is not needed
                    }
                }
                isReadToTheEnd = true;
            }
        } finally {
            if (!isReadToTheEnd) {
                connection.disconnect();
            }
        }
    }

    private static void processCookies(List<String> cookies) {
        if (cookies == null) {
            return;
        }

        for (String cookie : cookies) {
            if (Utils.isEmpty(cookie)) {
                continue;
            }

            // Null-safe split operation
            String[] cookieSegments = cookie.split(";");
            if (cookieSegments.length == 0 || Utils.isEmpty(cookieSegments[0])) {
                continue;
            }

            // Cookies "name=value" split operation
            String[] cookieParts = cookieSegments[0].split("=");
            if (cookieParts.length != 2 || Utils.isEmpty(cookieParts[0])) {
                continue;
            }

            String cookieName = cookieParts[0];
            String cookieValue = cookieParts[1];

            switch (cookieName) {
                case VB_COOKIES_XSRF_TOKEN_API:
                    xsrfToken = cookieValue;
                    break;
                case VB_COOKIES_SOFIA_TRAFFIC_SESSION_API:
                    sofiaTrafficSession = cookieValue;
                    break;
                default:
                    // Handle unknown cookies if necessary
                    break;
            }
        }
    }
}
