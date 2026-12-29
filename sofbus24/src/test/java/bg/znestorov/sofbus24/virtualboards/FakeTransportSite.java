package bg.znestorov.sofbus24.virtualboards;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Answers the requests to the transport site, so the tests do not need a network
 */
final class FakeTransportSite extends HttpURLConnection {

    /**
     * The requests that were sent: "cookies" or "arrivals"
     */
    static final List<String> REQUESTS = new ArrayList<>();

    /**
     * The body of the last request
     */
    static ByteArrayOutputStream lastBody;

    /**
     * The answers with arrivals: a code and a body, or an error of the network. The last one is
     * repeated
     */
    private static final Deque<Object[]> ANSWERS = new ArrayDeque<>();

    private static List<String> cookies;

    /**
     * The error in the place of the cookies (if any). It comes when the latch is opened
     */
    private static IOException cookiesError;
    private static CountDownLatch cookiesLatch;
    private static CountDownLatch cookiesRequest;

    private final boolean isForCookies;
    private Object[] answer;

    private FakeTransportSite(URL url) {
        super(url);
        isForCookies = url.getPath().endsWith("/get-envs");
    }

    /**
     * It can be called only once
     */
    static void install() {
        URL.setURLStreamHandlerFactory(protocol -> !"https".equals(protocol) ? null : new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) throws IOException {
                if (!"www.sofiatraffic.bg".equals(url.getHost())) {
                    throw new IOException("No network in the tests: " + url);
                }
                return new FakeTransportSite(url);
            }
        });
    }

    static void reset() {
        REQUESTS.clear();
        ANSWERS.clear();
        cookiesError = null;
        cookies("XSRF-TOKEN=token%3D; path=/", "sofia_traffic_session=session%3D; path=/");
    }

    static void answer(int code, String body) {
        ANSWERS.add(new Object[]{code, body});
    }

    static void answer(IOException error) {
        ANSWERS.add(new Object[]{error});
    }

    static void cookies(String... cookies) {
        FakeTransportSite.cookies = Arrays.asList(cookies);
    }

    static void cookies(IOException error, CountDownLatch latch) {
        cookiesError = error;
        cookiesLatch = latch;
        cookiesRequest = new CountDownLatch(1);
    }

    static void waitForTheCookiesRequest() throws InterruptedException {
        if (!cookiesRequest.await(10, TimeUnit.SECONDS)) {
            throw new AssertionError("The cookies are not requested");
        }
    }

    private static Object[] answerCookies() {
        if (cookiesError == null) {
            return new Object[]{200, ""};
        }
        try {
            cookiesRequest.countDown();
            cookiesLatch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        return new Object[]{cookiesError};
    }

    /**
     * Send the request, if it is not sent yet
     */
    private Object[] send() throws IOException {
        if (answer == null) {
            REQUESTS.add(isForCookies ? "cookies" : "arrivals");
            answer = isForCookies ? answerCookies() : ANSWERS.size() > 1 ? ANSWERS.poll() : ANSWERS.peek();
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
        return new ByteArrayInputStream(((String) send()[1]).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Map<String, List<String>> getHeaderFields() {
        try {
            send();
        } catch (IOException e) {
            return Collections.emptyMap();
        }
        return Collections.singletonMap("Set-Cookie", cookies);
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
