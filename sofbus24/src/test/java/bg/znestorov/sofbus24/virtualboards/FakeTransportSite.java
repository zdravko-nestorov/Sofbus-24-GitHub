package bg.znestorov.sofbus24.virtualboards;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import bg.znestorov.sofbus24.utils.Constants;

/**
 * Answers the requests to the transport site and for a new database, so the tests do not need a network
 */
public final class FakeTransportSite extends HttpURLConnection {

    /**
     * The requests that were sent: "cookies", "arrivals", "alerts" or "database"
     */
    public static final List<String> REQUESTS = Collections.synchronizedList(new ArrayList<>());

    /**
     * The body of the last request
     */
    public static ByteArrayOutputStream lastBody;

    /**
     * The answers with arrivals: a code and a body, or an error of the network. The last one is
     * repeated
     */
    private static final Deque<Object[]> ANSWERS = new ArrayDeque<>();

    /**
     * Every "#" in them is replaced with the number of the request for cookies
     */
    private static List<String> cookies;
    private static IOException cookiesError;

    /**
     * It is called before each answer, so a test can do something while a request is running
     */
    private static volatile Runnable beforeAnswer;

    /**
     * A property of Java and not a field: the tests load this class again for each Android version,
     * and the fake site is installed by only one of them
     */
    private static final String USUAL_CONNECTION = "sofbus24.tests.usualConnection";

    private static boolean isInstalled;
    private static int cookiesRequests;

    private final boolean isForCookies;
    private Object[] answer;

    private FakeTransportSite(URL url) {
        super(url);
        isForCookies = url.getPath().endsWith("/get-envs");
    }

    /**
     * Java allows it only once, so the next calls do nothing
     */
    public static synchronized void install() {
        if (isInstalled) {
            return;
        }
        isInstalled = true;
        // It keeps the real connection, because Robolectric downloads the Android versions with it
        URL maven;
        try {
            maven = new URL("https://repo1.maven.org/");
        } catch (MalformedURLException e) {
            throw new IllegalStateException(e);
        }
        URL.setURLStreamHandlerFactory(protocol -> !"https".equals(protocol) ? null : new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) throws IOException {
                if (Boolean.getBoolean(USUAL_CONNECTION) || maven.getHost().equals(url.getHost())) {
                    return new URL(maven, url.toString()).openConnection();
                }
                if (!"www.sofiatraffic.bg".equals(url.getHost())
                        && !Constants.ROUTE_CHANGES_API_URL_ADDRESS.equals(url.toString())
                        && !Constants.CONFIGURATION_SOFBUS_24_DB_URL.equals(url.toString())) {
                    throw new IOException("No network in the tests: " + url);
                }
                return new FakeTransportSite(url);
            }
        });
    }

    /**
     * Return the connection of Java, for a test that looks at it and sends nothing
     */
    public static void setUsualConnection(boolean isUsual) {
        System.setProperty(USUAL_CONNECTION, String.valueOf(isUsual));
    }

    public static void reset() {
        beforeAnswer = null;
        cookiesRequests = 0;
        REQUESTS.clear();
        ANSWERS.clear();
        cookies("XSRF-TOKEN=token%3D; path=/", "sofia_traffic_session=session%3D; path=/");
    }

    public static void clearAnswers() {
        ANSWERS.clear();
    }

    public static void answer(int code, String body) {
        ANSWERS.add(new Object[]{code, body});
    }

    public static void answer(int code, byte[] body) {
        ANSWERS.add(new Object[]{code, body});
    }

    public static void answer(IOException error) {
        ANSWERS.add(new Object[]{error});
    }

    public static void cookies(String... cookies) {
        FakeTransportSite.cookies = Arrays.asList(cookies);
        cookiesError = null;
    }

    public static void cookies(IOException error) {
        cookiesError = error;
    }

    public static void beforeAnswer(Runnable action) {
        beforeAnswer = action;
    }

    /**
     * Send the request, if it is not sent yet
     */
    private Object[] send() throws IOException {
        if (answer == null) {
            REQUESTS.add(isForCookies ? "cookies" : url.getPath().endsWith(".db") ? "database"
                    : url.getPath().endsWith("/alerts") ? "alerts" : "arrivals");
            cookiesRequests += isForCookies ? 1 : 0;
            if (beforeAnswer != null) {
                beforeAnswer.run();
            }
            answer = isForCookies ? new Object[]{cookiesError == null ? 200 : cookiesError, ""}
                    : ANSWERS.size() > 1 ? ANSWERS.poll() : ANSWERS.peek();
        }
        if (answer[0] instanceof IOException) {
            throw (IOException) answer[0];
        }
        return answer;
    }

    @Override
    public int getResponseCode() throws IOException {
        return (Integer) send()[0];
    }

    /**
     * Android throws this exception for all error codes
     */
    @Override
    public InputStream getInputStream() throws IOException {
        if (getResponseCode() >= 400) {
            throw new FileNotFoundException(url.toString());
        }
        Object body = send()[1];
        return new ByteArrayInputStream(body instanceof byte[]
                ? (byte[]) body : ((String) body).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Map<String, List<String>> getHeaderFields() {
        try {
            send();
        } catch (IOException e) {
            return Collections.emptyMap();
        }
        List<String> numbered = new ArrayList<>();
        for (String cookie : cookies) {
            numbered.add(cookie.replace("#", String.valueOf(cookiesRequests)));
        }
        return Collections.singletonMap("Set-Cookie", numbered);
    }

    @Override
    public OutputStream getOutputStream() {
        lastBody = new ByteArrayOutputStream();
        return lastBody;
    }

    @Override
    public void connect() {
    }

    @Override
    public void disconnect() {
    }

    @Override
    public boolean usingProxy() {
        return false;
    }
}
