package bg.znestorov.sofbus24.route.changes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.VehiclesDataSource;
import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * Tests with the notices for the passengers. The file alerts.pb is a real answer of the site
 */
@RunWith(RobolectricTestRunner.class)
public class ProcessRouteChangesTest {

    // 29.12.2026, 12:00 in Sofia
    private static final long NOW = 1798538400000L;
    private static final long DAY = 24 * 60 * 60;

    private Activity activity;
    private List<VehicleEntity> vehicles;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        VehiclesDataSource vehiclesDataSource = new VehiclesDataSource(activity);
        vehiclesDataSource.open();
        vehicles = vehiclesDataSource.getAllVehicles();
        vehiclesDataSource.close();
    }

    /**
     * 17 notices, one for each line, have only 6 different texts
     */
    @Test
    public void realAnswer_oneRowForEachText() throws IOException {
        List<RouteChangesEntity> notices = process(readFile());

        assertEquals(6, notices.size());
        assertEquals("Градски транспорт", notices.get(0).getTitle());
        assertEquals("29.12.2026", notices.get(0).getValidFromDate());
        assertTrue(titles(notices).toString(), titles(notices).contains("Автобус 72, 75, 213"));
        assertTrue(titles(notices).toString(), titles(notices).contains("Автобус 21, 22"));
        for (RouteChangesEntity notice : notices) {
            assertFalse(notice.getArticleBody(), notice.getArticleBody().isEmpty());
        }
    }

    @Test
    public void realAnswer_linesOfTwoTypes() throws IOException {
        List<String> titles = titles(process(readFile()));

        assertTrue(titles.toString(), titles.stream().anyMatch(
                title -> title.startsWith("Автобус ") && title.contains("; Трамвай 3, 4, 12, 27")));
    }

    /**
     * The row has the icon of the lines, or the one of all when they are of several types or not known
     */
    @Test
    public void type_isTheOneOfAllLines() throws IOException {
        String tram = getLine(VehicleTypeEnum.TRAM);
        String metro = getLine(VehicleTypeEnum.METRO1);

        assertEquals(VehicleTypeEnum.BUS, getType("A2"));
        assertEquals(VehicleTypeEnum.BUS, getType("A2", "A9"));
        assertEquals(VehicleTypeEnum.TRAM, getType(tram));
        assertEquals(VehicleTypeEnum.TROLLEY, getType(getLine(VehicleTypeEnum.TROLLEY)));
        assertEquals(VehicleTypeEnum.METRO, getType(metro));
        assertEquals(VehicleTypeEnum.METRO, getType(metro, getLine(VehicleTypeEnum.METRO2)));
        assertEquals(VehicleTypeEnum.BTT, getType("A2", tram));
        assertEquals(VehicleTypeEnum.BTT, getType("A2", metro));
        assertEquals(VehicleTypeEnum.BTT, getType("NEW1"));
        assertEquals(VehicleTypeEnum.BUS, getType("A2", "NEW1"));
        assertEquals(VehicleTypeEnum.BTT, getType(""));
    }

    @Test
    public void realAnswer_types() throws IOException {
        for (RouteChangesEntity notice : process(readFile())) {
            String title = notice.getTitle();
            assertEquals(title, title.equals("Градски транспорт") || title.contains(";")
                    ? VehicleTypeEnum.BTT : VehicleTypeEnum.BUS, notice.getType());
        }
    }

    @Test
    public void realAnswer_english() throws IOException {
        useEnglish();

        for (RouteChangesEntity notice : process(readFile())) {
            assertTrue(notice.getArticleBody(), notice.getArticleBody().matches("(?s).*(From|Public) .*"));
        }
    }

    /**
     * The end in the data is often earlier than the one in the text, so it does not hide a notice. A change of
     * tomorrow is useful today, and the list shows its date.
     */
    @Test
    public void theNewestStartIsFirst_alsoInTheFuture() throws IOException {
        long now = NOW / 1000;
        List<RouteChangesEntity> notices = process(feed(
                alert(now - 3 * DAY, now - DAY, "past end", "bg", "A2"),
                alert(now + DAY, now + 2 * DAY, "tomorrow", "bg", "A2")));

        assertEquals(2, notices.size());
        assertEquals("tomorrow", notices.get(0).getArticleBody());
        assertEquals("30.12.2026", notices.get(0).getValidFromDate());
        assertEquals("past end", notices.get(1).getArticleBody());
        assertEquals("26.12.2026", notices.get(1).getValidFromDate());
    }

    @Test
    public void unknownLine_missingTimeAndOtherLanguage() throws IOException {
        useEnglish();
        List<RouteChangesEntity> notices = process(feed(
                alert(0, 0, "само на български", "bg", "NEW1"),
                alert(0, 0, "", "bg", "A2")));

        assertEquals(1, notices.size());
        assertEquals("само на български", notices.get(0).getArticleBody());
        assertEquals("", notices.get(0).getValidFromDate());
        assertFalse(notices.get(0).getTitle(), notices.get(0).getTitle().contains("NEW1"));
    }

    @Test
    public void noNotices_emptyList() throws IOException {
        assertTrue(process(feed()).isEmpty());
    }

    @Test
    public void damagedAnswer_isAnError() throws IOException {
        byte[] answer = readFile();

        assertDamaged(new byte[0]);
        assertDamaged("<html>error</html>".getBytes(StandardCharsets.UTF_8));
        assertDamaged("{}".getBytes(StandardCharsets.UTF_8));
        assertDamaged(Arrays.copyOf(answer, answer.length / 2));
        byte[] longNumber = new byte[20];
        Arrays.fill(longNumber, (byte) 0xFF);
        assertDamaged(longNumber);
    }

    /**
     * Whatever is damaged, there is a list or an error for the user, and never a crash
     */
    @Test
    public void everyChangedByte_neverCrashes() throws IOException {
        byte[] answer = feed(alert(1, 2, "text", "bg", "A2"));
        for (int i = 0; i < answer.length; i++) {
            for (int value = 0; value < 256; value++) {
                byte[] changed = answer.clone();
                changed[i] = (byte) value;
                try {
                    process(changed);
                } catch (IOException e) {
                    // The user sees that the site has an error
                }
            }
        }
    }

    private String getLine(VehicleTypeEnum type) {
        for (VehicleEntity vehicle : vehicles) {
            if (vehicle.getType() == type) {
                return vehicle.getSkgtExtId();
            }
        }
        throw new IllegalArgumentException(type.toString());
    }

    /**
     * Get the type of a notice that the site sends once for every line
     */
    private VehicleTypeEnum getType(String... lines) throws IOException {
        byte[][] alerts = new byte[lines.length][];
        for (int i = 0; i < lines.length; i++) {
            alerts[i] = alert(1, 2, "text", "bg", lines[i]);
        }
        List<RouteChangesEntity> notices = process(feed(alerts));
        assertEquals(1, notices.size());
        return notices.get(0).getType();
    }

    private void assertDamaged(byte[] answer) {
        assertThrows(IOException.class, () -> process(answer));
    }

    private void useEnglish() {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
    }

    private List<RouteChangesEntity> process(byte[] answer) throws IOException {
        return new ProcessRouteChanges(activity, answer, vehicles).getRouteChangesList();
    }

    private static List<String> titles(List<RouteChangesEntity> notices) {
        List<String> titles = new ArrayList<>();
        for (RouteChangesEntity notice : notices) {
            titles.add(notice.getTitle());
        }
        return titles;
    }

    static byte[] readFile() throws IOException {
        try (InputStream in = ProcessRouteChangesTest.class.getResourceAsStream("/route/changes/alerts.pb")) {
            return in.readAllBytes();
        }
    }

    static byte[] feed(byte[]... alerts) throws IOException {
        ByteArrayOutputStream feed = new ByteArrayOutputStream();
        feed.write(field(1, field(1, "2.0")));
        for (byte[] alert : alerts) {
            feed.write(field(2, join(field(1, "id"), field(5, alert))));
        }
        return feed.toByteArray();
    }

    private static byte[] alert(long start, long end, String text, String language, String line)
            throws IOException {
        byte[] translation = join(field(1, text), field(2, language));
        return join(start == 0 ? new byte[0] : field(1, join(number(1, start), number(2, end))),
                field(5, field(2, line)), field(11, field(1, translation)));
    }

    private static byte[] join(byte[]... parts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part);
        }
        return out.toByteArray();
    }

    private static byte[] field(int number, String text) throws IOException {
        return field(number, text.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] field(int number, byte[] value) throws IOException {
        return join(varint(number << 3 | 2), varint(value.length), value);
    }

    private static byte[] number(int number, long value) throws IOException {
        return join(varint(number << 3), varint(value));
    }

    private static byte[] varint(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (value > 0x7F) {
            out.write((int) (value & 0x7F | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
        return out.toByteArray();
    }
}
