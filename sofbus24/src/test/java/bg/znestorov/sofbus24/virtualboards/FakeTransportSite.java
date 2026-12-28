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

/**
 * Answers the requests to the transport site, so the tests do not need a network
 */
final class FakeTransportSite extends HttpURLConnection {

    /**
     * The requests that were sent: "cookies" or "arrivals"
     */
    static final List<String> REQUESTS = new ArrayList<>();

    /**
     * The answers with arrivals: a code and a body, or an error of the network. The last one is
     * repeated
     */
    private static final Deque<Object[]> ANSWERS = new ArrayDeque<>();

    /**
     * The cookies of each next answer. The last ones are repeated
     */
    private static final Deque<List<String>> COOKIES = new ArrayDeque<>();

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
        COOKIES.clear();
        cookies("XSRF-TOKEN=token%3D; path=/", "sofia_traffic_session=session%3D; path=/");
    }

    static void answer(int code, String body) {
        ANSWERS.add(new Object[]{code, body});
    }

    static void answer(IOException error) {
        ANSWERS.add(new Object[]{error});
    }

    static void cookies(String... cookies) {
        COOKIES.add(Arrays.asList(cookies));
    }

    private static <T> T next(Deque<T> queue) {
        return queue.size() > 1 ? queue.poll() : queue.peek();
    }

    /**
     * Send the request, if it is not sent yet
     */
    private Object[] send() throws IOException {
        if (answer == null) {
            REQUESTS.add(isForCookies ? "cookies" : "arrivals");
            answer = isForCookies ? new Object[]{200, ""} : next(ANSWERS);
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
        return Collections.singletonMap("Set-Cookie", next(COOKIES));
    }

    @Override
    public OutputStream getOutputStream() {
        return new ByteArrayOutputStream();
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
