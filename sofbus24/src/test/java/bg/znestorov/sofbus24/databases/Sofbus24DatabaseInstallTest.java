package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * A new database with the stops takes the place of the old one only when it is complete
 */
@RunWith(RobolectricTestRunner.class)
public class Sofbus24DatabaseInstallTest {

    private static final int BUNDLED_VERSION = Sofbus24DatabaseUtils.DB_STATIONS_VERSION;
    private static final String APPLICATION_VERSION_KEY = "Sofbus24DBApplicationVersion";
    private static final String OLD_STOP = "Old stop";
    private static final String DOWNLOADED_STOP = "Downloaded stop";
    // About a half of the bundled database
    private static final int BREAK_AFTER_BYTES = 900_000;

    /**
     * Indicates if the reading of the new database fails in the middle
     */
    private static boolean isBroken;

    private Activity activity;
    private String bundledStop;

    @Before
    public void setUp() {
        isBroken = false;
        activity = Robolectric.buildActivity(InstallActivity.class).get();
        Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(activity);
        bundledStop = readStop();
        assertNotEquals(OLD_STOP, bundledStop);
    }

    @Test
    @Config(shadows = BreakingAsset.class)
    public void brokenCopyOfTheBundledDatabase_keepsTheOldOne() {
        installOldStops(BUNDLED_VERSION - 1);

        isBroken = true;
        start();
        assertEquals(OLD_STOP, readStop());
        assertEquals(BUNDLED_VERSION - 1, savedVersion());
        assertNoTemporaryFile();

        isBroken = false;
        start();
        assertEquals(bundledStop, readStop());
        assertEquals(BUNDLED_VERSION, savedVersion());
        assertNoTemporaryFile();
    }

    @Test
    public void brokenCopyOfTheDownloadedDatabase_keepsTheOldOne() throws IOException {
        saveDownloadedStops(BUNDLED_VERSION + 1);
        installOldStops(BUNDLED_VERSION + 1);

        isBroken = true;
        start();
        assertEquals(OLD_STOP, readStop());
        assertEquals(BUNDLED_VERSION + 1, savedVersion());
        assertTrue(downloadedFile().exists());
        assertNoTemporaryFile();

        isBroken = false;
        start();
        assertEquals(DOWNLOADED_STOP, readStop());
        assertEquals(BUNDLED_VERSION + 1, savedVersion());
        assertFalse(downloadedFile().exists());
        assertNoTemporaryFile();
    }

    @Test
    @Config(shadows = BreakingAsset.class)
    public void brokenCopyWithoutAnOldDatabase_leavesNoHalfFile() {
        assertTrue(activity.deleteDatabase(Sofbus24SQLite.DB_NAME));

        isBroken = true;
        assertThrows(Error.class, this::start);
        assertFalse(databaseFile("").exists());
        assertNoTemporaryFile();

        isBroken = false;
        start();
        assertEquals(bundledStop, readStop());
    }

    /**
     * The older versions of the application saved the version of the stops before they downloaded them
     */
    @Test
    public void firstStartOfTheApplication_replacesTheOldStopsWithTheSameVersion() throws IOException {
        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        favourites.createStation(stations.getStation("1287"));
        stations.close();
        favourites.close();
        File favouritesFile = activity.getDatabasePath("favourites.db");
        byte[] favouritesBytes = Files.readAllBytes(favouritesFile.toPath());
        installOldStops(BUNDLED_VERSION);
        forgetTheApplicationVersion();

        start();

        assertEquals(bundledStop, readStop());
        assertEquals(BUNDLED_VERSION, savedVersion());
        assertArrayEquals(favouritesBytes, Files.readAllBytes(favouritesFile.toPath()));
        favourites = new FavouritesDataSource(activity);
        favourites.open();
        assertNotNull(favourites.getStation("1287"));
        favourites.close();
    }

    @Test
    public void nextStart_copiesNothing() {
        forgetTheApplicationVersion();
        start();
        installOldStops(BUNDLED_VERSION);

        start();

        assertEquals(OLD_STOP, readStop());
    }

    @Test
    public void nextVersionOfTheApplication_copiesOnceMore() {
        installOldStops(BUNDLED_VERSION);
        preferences().edit().putInt(APPLICATION_VERSION_KEY, new ConfigEntity(activity).getVersionCode() - 1).commit();

        start();
        assertEquals(bundledStop, readStop());

        installOldStops(BUNDLED_VERSION);
        start();
        assertEquals(OLD_STOP, readStop());
    }

    @Test
    public void firstStartOfTheApplication_keepsNewerStops() {
        installOldStops(BUNDLED_VERSION + 1);
        forgetTheApplicationVersion();

        start();

        assertEquals(OLD_STOP, readStop());
        assertEquals(BUNDLED_VERSION + 1, savedVersion());
    }

    @Test
    public void firstStartOfTheApplication_installsNewerDownloadedStops() throws IOException {
        saveDownloadedStops(BUNDLED_VERSION + 1);
        forgetTheApplicationVersion();

        start();

        assertEquals(DOWNLOADED_STOP, readStop());
        assertEquals(BUNDLED_VERSION + 1, savedVersion());
    }

    @Test
    public void olderStops_areReplaced() {
        installOldStops(BUNDLED_VERSION - 1);

        start();

        assertEquals(bundledStop, readStop());
        assertEquals(BUNDLED_VERSION, savedVersion());
    }

    /**
     * The older versions of the application left a half file, when the download was interrupted
     */
    @Test
    public void firstStartOfTheApplication_ignoresTheInterruptedDownload() throws IOException {
        saveDownloadedStops(BUNDLED_VERSION);
        byte[] bytes = Files.readAllBytes(downloadedFile().toPath());
        Files.write(downloadedFile().toPath(), Arrays.copyOf(bytes, BREAK_AFTER_BYTES));
        installOldStops(BUNDLED_VERSION);
        forgetTheApplicationVersion();

        start();

        assertFalse(downloadedFile().exists());
        assertEquals(bundledStop, readStop());
        assertEquals(0, TestSupport.count(activity, "pragma_quick_check WHERE quick_check <> 'ok'"));
    }

    @Test
    @Config(shadows = BreakingAsset.class)
    public void brokenCopyOnTheFirstStartOfTheApplication_isTriedAgain() {
        installOldStops(BUNDLED_VERSION);
        forgetTheApplicationVersion();

        isBroken = true;
        start();
        assertEquals(OLD_STOP, readStop());

        isBroken = false;
        start();
        assertEquals(bundledStop, readStop());
    }

    @Test
    public void newInstallation_savesTheBundledStops() {
        assertTrue(activity.deleteDatabase(Sofbus24SQLite.DB_NAME));
        preferences().edit().clear().commit();

        start();
        assertEquals(bundledStop, readStop());
        assertEquals(BUNDLED_VERSION, savedVersion());

        renameStop(databaseFile(""), OLD_STOP);
        start();
        assertEquals(OLD_STOP, readStop());
    }

    /**
     * For example the settings are restored from another phone, which has newer stops
     */
    @Test
    public void missingDatabase_theVersionOfTheBundledOneIsSaved() {
        assertTrue(activity.deleteDatabase(Sofbus24SQLite.DB_NAME));
        saveVersion(BUNDLED_VERSION + 1);

        start();

        assertEquals(bundledStop, readStop());
        assertEquals(BUNDLED_VERSION, savedVersion());
    }

    /**
     * The process was killed during the copy
     */
    @Test
    public void interruptedCopy_startsAgain() throws IOException {
        installOldStops(BUNDLED_VERSION - 1);
        Files.write(databaseFile(".tmp").toPath(), new byte[BREAK_AFTER_BYTES * 3]);

        start();

        assertEquals(bundledStop, readStop());
        assertEquals(BUNDLED_VERSION, savedVersion());
        assertNoTemporaryFile();
    }

    /**
     * The last changes of the old database are in a file next to it. Together with the new database they
     * would bring back the old rows
     */
    @Test
    public void changesOfTheOldDatabase_areNotReadWithTheNewOne() throws IOException {
        installOldStops(BUNDLED_VERSION - 1);
        File copy = new File(activity.getCacheDir(), "copy.db");
        Files.copy(databaseFile("").toPath(), copy.toPath());
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(copy.getPath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)) {
            database.execSQL("UPDATE SOF_STAT SET STAT_NAME = 'Not saved yet'");
            for (String suffix : new String[]{"", "-wal"}) {
                Files.copy(new File(copy.getPath() + suffix).toPath(), databaseFile(suffix).toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.write(databaseFile("-shm").toPath(), new byte[0]);
        Files.write(databaseFile("-journal").toPath(), new byte[0]);

        start();

        for (String suffix : new String[]{"-wal", "-shm", "-journal"}) {
            assertFalse(suffix, databaseFile(suffix).exists());
        }
        assertEquals(bundledStop, readStop());
    }

    /**
     * The widget can be in the middle of the opening of the database
     */
    @Test
    public void damagedDatabase_isDeletedOnlyWhenNobodyOpensIt() throws InterruptedException {
        installOldStops(BUNDLED_VERSION + 1);
        Thread delete = new Thread(() -> Sofbus24DatabaseUtils.deleteSofbus24Database(activity));

        synchronized (ReflectionHelpers.<Object>getStaticField(Sofbus24DatabaseUtils.class, "DB_LOCK")) {
            delete.start();
            delete.join(500);
            assertTrue(databaseFile("").exists());
            assertEquals(BUNDLED_VERSION + 1, savedVersion());
        }
        delete.join();
        assertFalse(databaseFile("").exists());
        assertEquals(BUNDLED_VERSION, savedVersion());

        start();
        assertEquals(bundledStop, readStop());
    }

    private void start() {
        Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(activity);
    }

    /**
     * The phone has other stops than the bundled ones, and this version of them is saved
     */
    private void installOldStops(int version) {
        renameStop(databaseFile(""), OLD_STOP);
        saveVersion(version);
    }

    /**
     * A downloaded database waits for the next start
     */
    private void saveDownloadedStops(int version) throws IOException {
        File file = downloadedFile();
        Files.createDirectories(file.getParentFile().toPath());
        Files.copy(databaseFile("").toPath(), file.toPath());
        renameStop(file, DOWNLOADED_STOP);
        saveVersion(version);
    }

    private static void renameStop(File file, String name) {
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(file.getPath(), null,
                SQLiteDatabase.OPEN_READWRITE)) {
            database.execSQL("UPDATE SOF_STAT SET STAT_NAME = ? WHERE STAT_NUMBER = '1287'",
                    new Object[]{name});
        }
    }

    private String readStop() {
        return TestSupport.query(activity, "SELECT STAT_NAME FROM SOF_STAT WHERE STAT_NUMBER = '1287'").get(0);
    }

    private void saveVersion(int version) {
        preferences().edit().putString(Constants.CONFIGURATION_PREF_SOFBUS24_KEY, String.valueOf(version)).commit();
    }

    /**
     * The older versions of the application did not save it
     */
    private void forgetTheApplicationVersion() {
        preferences().edit().remove(APPLICATION_VERSION_KEY).commit();
    }

    private SharedPreferences preferences() {
        return activity.getSharedPreferences(Constants.CONFIGURATION_PREF_NAME, Context.MODE_PRIVATE);
    }

    private int savedVersion() {
        return new ConfigEntity(activity).getSofbus24DbVersion();
    }

    private void assertNoTemporaryFile() {
        assertFalse(databaseFile(".tmp").exists());
    }

    private File databaseFile(String suffix) {
        return new File(activity.getDatabasePath(Sofbus24SQLite.DB_NAME).getPath() + suffix);
    }

    private File downloadedFile() {
        return activity.getFileStreamPath(Sofbus24SQLite.DB_NAME);
    }

    /**
     * Reads the downloaded database
     */
    public static class InstallActivity extends Activity {

        @Override
        public FileInputStream openFileInput(String name) throws FileNotFoundException {
            return new FileInputStream(getFileStreamPath(name)) {

                private int readBytes;

                @Override
                public int read(byte[] buffer) throws IOException {
                    readBytes += buffer.length;
                    breakInTheMiddle(readBytes);
                    return super.read(buffer);
                }
            };
        }
    }

    /**
     * Reads the bundled database
     */
    @Implements(AssetManager.AssetInputStream.class)
    public static class BreakingAsset {

        @RealObject
        private AssetManager.AssetInputStream asset;
        private int readBytes;

        @Implementation
        protected int read(byte[] buffer) throws IOException {
            readBytes += buffer.length;
            breakInTheMiddle(readBytes);
            return Shadow.directlyOn(asset, AssetManager.AssetInputStream.class, "read",
                    ClassParameter.from(byte[].class, buffer));
        }
    }

    private static void breakInTheMiddle(int readBytes) throws IOException {
        if (isBroken && readBytes > BREAK_AFTER_BYTES) {
            throw new IOException("No space left on device");
        }
    }
}
