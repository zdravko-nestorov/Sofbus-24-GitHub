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
    private static String[] cookies;

    /**
     * Take the cookies before they are needed, so the first arrivals are shown faster
     */
    public static void prepareCookies() {
        new AsyncTask<Void, Void, Void>() {
            @Override
            protected Void doInBackground(Void... params) {
                try {
                    getCookies();
                } catch (IOException | RuntimeException e) {
                    // The user has not asked for anything yet, and the arrivals will try again
                }
                return null;
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    /**
     * Get the cookies for a request. Both are always from the same answer of the site, because the
     * widget may clear them at any time. Nobody waits for the network, so two requests at the same
     * time may take their own cookies.
     *
     * @return the XSRF token and the session
     */
    public static String[] getCookies() throws IOException {
        synchronized (SkgtCookiesCacheUtils.class) {
            if (cookies != null && new Date().before(expiresAt)) {
                return cookies;
            }
        }

        String[] newCookies = fetchCookies();
        if (newCookies[0] == null || newCookies[1] == null) {
            throw new IOException("The transport site did not send both cookies");
        }

        // Only good cookies can be used again
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.MINUTE, VB_COOKIES_EXPIRATION_API);
        synchronized (SkgtCookiesCacheUtils.class) {
            cookies = newCookies;
            expiresAt = calendar.getTime();
        }

        return newCookies;
    }

    /**
     * Forget the cookies, so the next request takes new ones
     */
    public static synchronized void clearCookiesCache() {
        cookies = null;
        expiresAt = null;
    }

    private static String[] fetchCookies(Object... params) throws IOException {
        // Create a new URL connection to download the cookies
        HttpURLConnection connection = Utils.openConnection(String.format(VB_URL_COOKIES_API, params));
        boolean isReadToTheEnd = false;

        // Retrieve the list of cookies
        try {
            // The method for the headers hides the network errors, so ask for the code first
            int code = connection.getResponseCode();

            String[] tokenAndSession = processCookies(connection.getHeaderFields().get("Set-Cookie"));

            // After that the request for the arrivals can use the same connection
            if (code == HttpURLConnection.HTTP_OK) {
                try (InputStream answer = connection.getInputStream()) {
                    while (answer.read() != -1) {
                        // The answer itself is not needed
                    }
                }
                isReadToTheEnd = true;
            }

            return tokenAndSession;
        } finally {
            if (!isReadToTheEnd) {
                connection.disconnect();
            }
        }
    }

    private static String[] processCookies(List<String> cookies) {
        String[] tokenAndSession = new String[2];
        if (cookies == null) {
            return tokenAndSession;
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
                    tokenAndSession[0] = cookieValue;
                    break;
                case VB_COOKIES_SOFIA_TRAFFIC_SESSION_API:
                    tokenAndSession[1] = cookieValue;
                    break;
                default:
                    // Handle unknown cookies if necessary
                    break;
            }
        }

        return tokenAndSession;
    }
}
