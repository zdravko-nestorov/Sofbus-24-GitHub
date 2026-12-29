package bg.znestorov.sofbus24.backup;

import android.app.Activity;
import android.net.Uri;
import android.util.Base64;
import android.util.Base64InputStream;
import android.util.Base64OutputStream;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.AesKeyStrength;
import net.lingala.zip4j.model.enums.CompressionLevel;
import net.lingala.zip4j.model.enums.CompressionMethod;
import net.lingala.zip4j.model.enums.EncryptionMethod;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * The method in the class are used to save/load the user information in case of reinstall the application, delete the data and etc.
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
class BackupData {

    /**
     * Locations of the files that MUST be excluded when making the backup:
     * -> "/data/data/bg.znestorov.sofbus24.main/databases"
     * -> "/data/data/bg.znestorov.sofbus24.main/databases/sofbus24.db"
     * -> "/data/data/bg.znestorov.sofbus24.main/databases/sofbus24.db-journal"
     * -> "/data/data/bg.znestorov.sofbus24.main/shared_prefs/application_gcm.xml"
     */
    private static final String SOFBUS_24_DB_FOLDER_NAME = "databases";
    private static final String SOFBUS_24_DB_FILE = "sofbus24.db";
    private static final String SOFBUS_24_DB_JOURNAL_FILE = "sofbus24.db-journal";
    private static final String FAVOURITES_DB_FILE = "favourites.db";
    /**
     * Some versions of Android (for example 9) keep the last changes of an open database in these files
     */
    private static final String[] DB_WAL_ENDINGS = {"-wal", "-shm"};
    private static final String SOFBUS_24_PREF_FOLDER_NAME = "shared_prefs";
    private static final String SOFBUS_24_PREF_GCM_FILE = "application_gcm.xml";
    private static final String SOFBUS_24_PREF_WIDGET_FILE = "arrivals_widget.xml";
    private static final char[] SOFBUS_24_BACKUP_PASSWORD = "U09GQlVTXzI0X0JBQ0tVUF9QQVNTV09SRF9aRFJBVktPX05FU1RPUk9W".toCharArray();
    private final Activity context;
    private final String sofbus24Path;
    private final String zipFilePath;

    public BackupData(Activity context) {
        this.context = context;
        this.sofbus24Path = context.getFilesDir().getParent() + File.separator;
        this.zipFilePath = context.getCacheDir() + File.separator + "backup.zip";
    }

    /**
     * Export the Sofbus 24 data to a zip file, encrypted with a password. The data contains all user data
     * (favourites, settings and etc) except the stations database
     *
     * @param targetLocation this is the location, where the encrypted zip file will be stored
     * @return if the export of the data is successful or not
     */
    public boolean exportSofbus24Data(Uri targetLocation) {

        boolean exportResult = true;
        try {
            new File(zipFilePath).delete();
            createPasswordProtectedZipFile(sofbus24Path, zipFilePath);

            // Create the Backup file as a Base64-encoded ZipFile
            copyStream(new FileInputStream(zipFilePath), new Base64OutputStream(
                    context.getContentResolver().openOutputStream(targetLocation, "wt"), Base64.DEFAULT));
        } catch (Exception e) {
            exportResult = false;
        } finally {
            new File(zipFilePath).delete();
        }

        return exportResult;
    }

    /**
     * Import the Sofbus 24 data from a zip file, encrypted with a password. The data contains all user data
     * (favourites, settings and etc) except the stations database
     *
     * @param sourceLocation this is the location, where the encrypted zip file is stored
     * @return if the import of the data is successful or not
     */
    public boolean importSofbus24Data(Uri sourceLocation) {

        boolean importResult = true;
        try {
            copyPasswordProtectedZipFileContent(sourceLocation);
        } catch (Exception e) {
            importResult = false;
        }

        return importResult;
    }

    /**
     * Create password protected zip file (zip entire directory)
     *
     * @param sourceLocation the source file/directory location (will be zipped)
     * @param targetLocation the target location (location of the zip file)
     * @throws ZipException signals that a Zip exception of some sort has occurred.
     */
    private void createPasswordProtectedZipFile(String sourceLocation, String targetLocation) throws Exception {

        // Create ZipParameters and configure them
        ZipParameters zipParameters = new ZipParameters();
        zipParameters.setCompressionMethod(CompressionMethod.DEFLATE);
        zipParameters.setCompressionLevel(CompressionLevel.NORMAL);
        zipParameters.setEncryptFiles(true);
        zipParameters.setEncryptionMethod(EncryptionMethod.AES);
        zipParameters.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);

        // Create the ZIP file
        ZipFile zipFile = new ZipFile(targetLocation);
        zipFile.setPassword(SOFBUS_24_BACKUP_PASSWORD);

        // Add only the folders with the user data (the others are caches or belong to this device)
        zipFile.addFolder(new File(sourceLocation, SOFBUS_24_DB_FOLDER_NAME), zipParameters);
        zipFile.addFolder(new File(sourceLocation, SOFBUS_24_PREF_FOLDER_NAME), zipParameters);

        // Remove the stations database from the ZIP file
        removeZipEntryFile(zipFile, SOFBUS_24_DB_FILE);
        removeZipEntryFile(zipFile, SOFBUS_24_DB_JOURNAL_FILE);
        for (String ending : DB_WAL_ENDINGS) {
            removeZipEntryFile(zipFile, SOFBUS_24_DB_FILE + ending);
        }

        // Remove the GCM file, which contains the GCM ID and some other specific user information
        removeZipEntryFile(zipFile, SOFBUS_24_PREF_GCM_FILE);

        // Remove the settings of the widgets, because their ids are different on every device
        removeZipEntryFile(zipFile, SOFBUS_24_PREF_WIDGET_FILE);
    }

    /**
     * Remove a ZipEntry from a ZipFile using its name
     *
     * @param zipFile           the current zip file
     * @param zipFileHeaderName the name of the ZipEntry that will be deleted
     * @throws ZipException
     */
    private void removeZipEntryFile(ZipFile zipFile, String zipFileHeaderName) throws ZipException {

        FileHeader zipFileHeader = null;
        List zipFileHeaders = zipFile.getFileHeaders();

        // Look for the "zipFileHeaderName" (sofbus24.db or sofbus24.db-journal)
        for (int i = 0; i < zipFileHeaders.size(); i++) {
            FileHeader currentZipFileHeader = (FileHeader) zipFileHeaders.get(i);
            String currentZipFileHeaderName = currentZipFileHeader.getFileName();

            // Check if the file header for "zipFileHeaderName" file is found
            if (currentZipFileHeaderName.endsWith(zipFileHeaderName)) {
                zipFileHeader = currentZipFileHeader;
                break;
            }
        }

        // Remove the "zipFileHeaderName" file from the ZIP file (sofbus24.db or sofbus24.db-journal)
        if (zipFileHeader != null) {
            zipFile.removeFile(zipFileHeader);
        }
    }

    /**
     * Extract the password protected file to the cache directory, copies the current DB files, delete the current user configuration and
     * replace it with the one from the file
     *
     * @param backupSourceLocation the location of the backup file
     * @throws ZipException
     * @throws IOException
     */
    private void copyPasswordProtectedZipFileContent(Uri backupSourceLocation) throws Exception {

        // Get the name of the folder after extracting the ZipFile
        String zipExtractLocation = context.getCacheDir() + File.separator + "backup" + File.separator;

        try {
            // Decode the ZipFile with the backup and unzip it
            copyStream(new Base64InputStream(context.getContentResolver().openInputStream(backupSourceLocation), Base64.DEFAULT),
                    new FileOutputStream(zipFilePath));
            unzipPasswordProtectedZipFile(zipFilePath, zipExtractLocation);

            // Get the newly created directory (after extracting the ZipFile) and copy the current DB files into it
            copyCurrentDb(zipExtractLocation, SOFBUS_24_DB_FILE);
            copyCurrentDb(zipExtractLocation, SOFBUS_24_DB_JOURNAL_FILE);

            // The older backups may have these files of the stations DB from the other phone, and the ones of
            // the current favourites would damage the restored file
            for (String ending : DB_WAL_ENDINGS) {
                new File(zipExtractLocation + SOFBUS_24_DB_FOLDER_NAME, SOFBUS_24_DB_FILE + ending).delete();
                new File(sofbus24Path + SOFBUS_24_DB_FOLDER_NAME, FAVOURITES_DB_FILE + ending).delete();
            }

            // Copy the newly created directory (after extracting the ZipFile) with the current DBs into the Android data folder
            Utils.copyAndReplaceFileOrDirectory(zipExtractLocation, sofbus24Path);

            // The saved version of the stations DB is from the other phone, so force a new check
            new File(sofbus24Path + "shared_prefs/" + Constants.CHECK_FOR_UPDATES_PREFERENCES_NAME + ".xml").delete();

        } finally {
            // Delete the newly created ZipFile and directory
            Utils.deleteFileOrDirectory(zipFilePath);
            Utils.deleteFileOrDirectory(zipExtractLocation);
        }
    }

    /**
     * Unzip password protected zip file
     *
     * @param zipSourceLocation the source file/directory location (the location of the zip file)
     * @param targetLocation    the target location (location to unzip the file)
     * @throws ZipException signals that a Zip exception of some sort has occurred.
     */
    private void unzipPasswordProtectedZipFile(String zipSourceLocation, String targetLocation) throws ZipException {

        ZipFile zipFile = new ZipFile(zipSourceLocation);

        // Check if the file was encrypted. If so - decrypt it using using password
        if (zipFile.isEncrypted()) {
            zipFile.setPassword(SOFBUS_24_BACKUP_PASSWORD);
        }

        // Extract the ZIP file
        zipFile.extractAll(targetLocation);
    }

    /**
     * Copy the current DB files to a some location
     *
     * @param sourceLocation the source file/directory location
     * @param dbFilename     the name of the DB file
     * @throws IOException
     */
    private void copyCurrentDb(String sourceLocation, String dbFilename) throws IOException {

        String sofbus24SourceDbFilePath = sofbus24Path + SOFBUS_24_DB_FOLDER_NAME + File.separator + dbFilename;
        String sofbus24TargetDbFilePath = sourceLocation + SOFBUS_24_DB_FOLDER_NAME + File.separator + dbFilename;

        Utils.copyAndReplaceFileOrDirectory(sofbus24SourceDbFilePath, sofbus24TargetDbFilePath);
    }

    /**
     * Copy all bytes from the input to the output stream and close them
     */
    private void copyStream(InputStream input, OutputStream output) throws IOException {
        try (InputStream in = input; OutputStream out = output) {
            byte[] buffer = new byte[8192];
            int length;
            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }
        }
    }
}