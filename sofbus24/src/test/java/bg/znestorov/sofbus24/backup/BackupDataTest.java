package bg.znestorov.sofbus24.backup;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.util.Base64;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.databases.FavouritesDataSource;
import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.SortTypeEnum;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * The backup file is a normal file here. On a device it comes from the system file picker, which
 * can't be tested without a device
 */
@RunWith(RobolectricTestRunner.class)
public class BackupDataTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private Activity activity;
    private BackupData backupData;
    private File backupFile;

    @Before
    public void setUp() {
        activity = TestSupport.createActivityWithStationsDb();
        backupData = new BackupData(activity);
        backupFile = new File(folder.getRoot(), "test.sofbus24");

        addFavourite("1287", "ПЛ. ОРЛОВ МОСТ");
        savePreference("settings", "first");
        savePreference("application_gcm", "id of the device");
        savePreference("arrivals_widget", "station of a widget");
    }

    @Test
    public void export_isAnEncryptedZipInBase64WithOnlyTheUserData() throws Exception {
        assertTrue(backupData.exportSofbus24Data(Uri.fromFile(backupFile)));

        List<String> names = new ArrayList<>();
        for (FileHeader header : openBackupZip().getFileHeaders()) {
            if (!header.isDirectory()) {
                assertTrue(header.getFileName() + " is not encrypted", header.isEncrypted());
                names.add(header.getFileName());
            }
        }

        assertTrue("Files: " + names, names.containsAll(
                Arrays.asList("databases/favourites.db", "shared_prefs/settings.xml")));
        assertFalse("Files: " + names, names.contains("databases/sofbus24.db"));
        assertFalse("Files: " + names, names.contains("shared_prefs/application_gcm.xml"));
        assertFalse("Files: " + names, names.contains("shared_prefs/arrivals_widget.xml"));
    }

    @Test
    public void exportAndImport_bringBackTheUserData() throws Exception {
        assertTrue(backupData.exportSofbus24Data(Uri.fromFile(backupFile)));

        addFavourite("0682", "Ж.К. ОВЧА КУПЕЛ-2");
        savePreference("settings", "second");
        savePreference(Constants.CHECK_FOR_UPDATES_PREFERENCES_NAME, "136");
        assertTrue(backupData.importSofbus24Data(Uri.fromFile(backupFile)));

        assertEquals(Collections.singletonList("ПЛ. ОРЛОВ МОСТ"), getFavourites());
        assertTrue(readPreferences("settings").contains("first"));

        // The stations database is not in the backup, so the current one stays
        assertEquals(TestSupport.count(activity, "SOF_STAT"), getStationsCount());

        // The saved version of the stations database is removed, so it is checked again
        assertFalse(getPreferencesFile(Constants.CHECK_FOR_UPDATES_PREFERENCES_NAME).exists());
    }

    /**
     * The old versions had settings for the saved timetables
     */
    @Test
    public void import_theOldSettingsAreNotAProblem() throws Exception {
        activity.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("cacheState", false)
                .putString("numberOfDays", "60").putBoolean("showCacheToast", false).commit();
        assertTrue(backupData.exportSofbus24Data(Uri.fromFile(backupFile)));
        savePreference("settings", "second");

        assertTrue(backupData.importSofbus24Data(Uri.fromFile(backupFile)));
        assertEquals(Collections.singletonList("ПЛ. ОРЛОВ МОСТ"), getFavourites());
        assertTrue(readPreferences("settings").contains("first"));
    }

    /**
     * Some versions of Android keep the last changes of an open database in two more files. The ones of the old
     * file would damage the restored one, and the stations are not a part of the backup.
     */
    @Test
    public void exportAndImport_theOtherFilesOfTheDatabases() throws Exception {
        for (String name : new String[]{"sofbus24.db-wal", "sofbus24.db-shm"}) {
            Files.write(getDatabaseFile(name).toPath(), new byte[]{1});
        }
        assertTrue(backupData.exportSofbus24Data(Uri.fromFile(backupFile)));
        for (FileHeader header : openBackupZip().getFileHeaders()) {
            assertFalse(header.getFileName(), header.getFileName().contains("sofbus24.db"));
        }

        for (String name : new String[]{"favourites.db-wal", "favourites.db-shm"}) {
            Files.write(getDatabaseFile(name).toPath(), new byte[]{1});
        }
        assertTrue(backupData.importSofbus24Data(Uri.fromFile(backupFile)));
        assertFalse(getDatabaseFile("favourites.db-wal").exists());
        assertFalse(getDatabaseFile("favourites.db-shm").exists());
        assertTrue(getDatabaseFile("sofbus24.db-wal").exists());
    }

    /**
     * The new file takes the place of the old one only when all of it is written
     */
    @Test
    public void copy_afterAnErrorTheOldFileIsThere() throws Exception {
        File source = folder.newFile("new.db");
        File target = folder.newFile("old.db");
        Files.write(source.toPath(), new byte[]{1});
        Files.write(target.toPath(), new byte[]{2});
        assertTrue(source.setReadable(false));
        try {
            Utils.copyAndReplaceFileOrDirectory(source.getPath(), target.getPath());
            fail("The file can not be read");
        } catch (IOException expected) {
            assertArrayEquals(new byte[]{2}, Files.readAllBytes(target.toPath()));
        }

        // There is no space for the new file
        assertTrue(source.setReadable(true));
        File part = new File(target.getPath() + ".tmp");
        File partFile = new File(part, "file");
        assertTrue(part.mkdir() && partFile.createNewFile());
        try {
            Utils.copyAndReplaceFileOrDirectory(source.getPath(), target.getPath());
            fail("The file can not be written");
        } catch (IOException expected) {
            assertArrayEquals(new byte[]{2}, Files.readAllBytes(target.toPath()));
        }

        assertTrue(partFile.delete() && part.delete());
        Utils.copyAndReplaceFileOrDirectory(source.getPath(), target.getPath());
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(target.toPath()));
        assertFalse(part.exists());

        // The part must not stay, because the next backup would take it
        File folderWithAFile = folder.newFolder("folder.db");
        assertTrue(new File(folderWithAFile, "file").createNewFile());
        assertThrows(IOException.class, () -> Utils.copyAndReplaceFileOrDirectory(
                source.getPath(), folderWithAFile.getPath()));
        assertFalse(new File(folderWithAFile.getPath() + ".tmp").exists());
    }

    private File getDatabaseFile(String name) {
        return activity.getDatabasePath(name);
    }

    @Test
    public void import_brokenFileChangesNothing() throws Exception {
        Files.write(backupFile.toPath(), "this is not a backup".getBytes(StandardCharsets.UTF_8));

        assertFalse(backupData.importSofbus24Data(Uri.fromFile(backupFile)));
        assertUserDataIsNotChanged();
    }

    @Test
    public void import_cutFileChangesNothing() throws Exception {
        assertTrue(backupData.exportSofbus24Data(Uri.fromFile(backupFile)));
        byte[] backup = Files.readAllBytes(backupFile.toPath());
        Files.write(backupFile.toPath(), Arrays.copyOf(backup, backup.length / 2));

        assertFalse(backupData.importSofbus24Data(Uri.fromFile(backupFile)));
        assertUserDataIsNotChanged();
    }

    @Test
    public void import_missingFileChangesNothing() throws Exception {
        assertFalse(backupData.importSofbus24Data(Uri.fromFile(backupFile)));
        assertUserDataIsNotChanged();
    }

    private void assertUserDataIsNotChanged() throws Exception {
        assertEquals(Collections.singletonList("ПЛ. ОРЛОВ МОСТ"), getFavourites());
        assertTrue(readPreferences("settings").contains("first"));
        assertEquals(TestSupport.count(activity, "SOF_STAT"), getStationsCount());
        assertFalse(new File(activity.getCacheDir(), "backup").exists());
        assertFalse(new File(activity.getCacheDir(), "backup.zip").exists());
    }

    private ZipFile openBackupZip() throws Exception {
        File zipFile = folder.newFile("backup.zip");
        Files.write(zipFile.toPath(), Base64.decode(Files.readAllBytes(backupFile.toPath()), Base64.DEFAULT));
        return new ZipFile(zipFile);
    }

    private void addFavourite(String number, String name) {
        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        favourites.createStation(new StationEntity("1", number, name, "42.7", "23.3", VehicleTypeEnum.BTT, ""));
        favourites.close();
    }

    private List<String> getFavourites() {
        List<String> names = new ArrayList<>();
        FavouritesDataSource favourites = new FavouritesDataSource(activity);
        favourites.open();
        for (StationEntity station : favourites.getAllStationsSorted(SortTypeEnum.CUSTOM)) {
            names.add(station.getName());
        }
        favourites.close();
        return names;
    }

    private int getStationsCount() {
        StationsDataSource stations = new StationsDataSource(activity);
        stations.open();
        int count = stations.getAllStations().size();
        stations.close();
        return count;
    }

    private void savePreference(String fileName, String value) {
        activity.getSharedPreferences(fileName, Context.MODE_PRIVATE).edit().putString("key", value).commit();
    }

    private String readPreferences(String fileName) throws Exception {
        return new String(Files.readAllBytes(getPreferencesFile(fileName).toPath()), StandardCharsets.UTF_8);
    }

    private File getPreferencesFile(String fileName) {
        return new File(activity.getFilesDir().getParent(), "shared_prefs/" + fileName + ".xml");
    }
}
