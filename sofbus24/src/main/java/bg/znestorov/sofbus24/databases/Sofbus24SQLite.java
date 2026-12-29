package bg.znestorov.sofbus24.databases;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

import bg.znestorov.sofbus24.about.Configuration;
import bg.znestorov.sofbus24.entity.ConfigEntity;

/**
 * Sofbus24 SQLite helper class, responsible for DB life-cycle (keeping
 * Stations, Vehicles and VehiclesStations DBs)
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class Sofbus24SQLite extends SQLiteOpenHelper {

    // 'Stations' table and its columns
    public static final String TABLE_SOF_STAT = "SOF_STAT";
    public static final String COLUMN_PK_STAT_ID = "PK_STAT_ID";
    public static final String COLUMN_STAT_NUMBER = "STAT_NUMBER";
    public static final String COLUMN_STAT_NAME = "STAT_NAME";
    public static final String COLUMN_STAT_LATITUDE = "STAT_LATITUDE";
    public static final String COLUMN_STAT_LONGITUDE = "STAT_LONGITUDE";
    public static final String COLUMN_STAT_TYPE = "STAT_TYPE";
    public static final String COLUMN_STAT_SKGT_ID = "STAT_SKGT_ID";
    public static final String COLUMN_STAT_SKGT_TITLE = "STAT_SKGT_TITLE";
    public static final String COLUMN_STAT_SKGT_NAME = "STAT_SKGT_NAME";
    public static final String COLUMN_STAT_SKGT_CODE = "STAT_SKGT_CODE";
    public static final String COLUMN_STAT_SKGT_POSITION = "STAT_SKGT_POSITION";
    public static final String COLUMN_STAT_SKGT_TYPE = "STAT_SKGT_TYPE";
    public static final String COLUMN_STAT_SKGT_EXT_ID = "STAT_SKGT_EXT_ID";

    // 'Vehicle' table and its columns
    public static final String TABLE_SOF_VEHI = "SOF_VEHI";
    public static final String COLUMN_PK_VEHI_ID = "PK_VEHI_ID";
    public static final String COLUMN_VEHI_NUMBER = "VEHI_NUMBER";
    public static final String COLUMN_VEHI_TYPE = "VEHI_TYPE";
    public static final String COLUMN_VEHI_DIRECTION = "VEHI_DIRECTION";
    public static final String COLUMN_VEHI_SKGT_LINE_ID = "VEHI_SKGT_LINE_ID";
    public static final String COLUMN_VEHI_SKGT_NAME = "VEHI_SKGT_NAME";
    public static final String COLUMN_VEHI_SKGT_EXT_ID = "VEHI_SKGT_EXT_ID";
    public static final String COLUMN_VEHI_SKGT_TYPE = "VEHI_SKGT_TYPE";

    // 'VehiclesStations' table and its columns
    public static final String TABLE_SOF_VEST = "SOF_VEST";
    public static final String COLUMN_PK_VEST_ID = "PK_VEST_ID";
    public static final String COLUMN_FK_VEST_VEHI_ID = "FK_VEST_VEHI_ID";
    public static final String COLUMN_FK_VEST_STAT_ID = "FK_VEST_STAT_ID";
    public static final String COLUMN_VEST_DIRECTION = "VEST_DIRECTION";
    public static final String COLUMN_VEST_SKGT_ROUTE_ID = "VEST_SKGT_ROUTE_ID";
    public static final String COLUMN_VEST_SKGT_LINE_ID = "VEST_SKGT_LINE_ID";
    public static final String COLUMN_VEST_SKGT_NAME = "VEST_SKGT_NAME";
    public static final String COLUMN_VEST_SKGT_ROUTE_REF = "VEST_SKGT_ROUTE_REF";

    // The Android's default system path of the database
    public static final String DB_NAME = "sofbus24.db";
    private static final int DATABASE_VERSION = 1;
    private final Context context;
    private SQLiteDatabase dbSofbus24;

    /**
     * The constructor takes and keeps a reference of the passed context in
     * order to access to the application assets and resources.
     *
     * @param context the current context
     */
    public Sofbus24SQLite(Context context) {
        super(context, DB_NAME, null, DATABASE_VERSION);
        this.context = context;
    }

    @Override
    public void onCreate(SQLiteDatabase database) {
        /*
         * Not needed as the database is copied from the assets folder
         */
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        /*
         * Not needed as the application is taking care of the database update
         * (to prevent any bugs when the database is updated internally or with
         * the application update)
         */
    }

    @Override
    public void onDowngrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        /*
         * Not needed anymore, because there was a bug when trying to put a new
         * version of the database in the configuration data folder. The new
         * version of the db was '2'. which is causing the problem 'Can't
         * downgrade database from version 2 to 1'. Because of this we need to
         * override the method if you want to be able to run the application
         * with a database on the device with a higher version than your code
         * can handle.
         *
         * GooglePlay error: "Caused by:
         * android.database.sqlite.SQLiteException: Can't downgrade database
         * from version 2 to 1"
         */
    }

    @Override
    public synchronized void close() {
        if (dbSofbus24 != null) {
            try {
                dbSofbus24.setTransactionSuccessful();
                dbSofbus24.endTransaction();
            } catch (Exception e) {
                dbSofbus24.close();
            }
        }

        super.close();
    }

    /**
     * Create or upgrade (if needed) the database. The old database and its
     * version stay, if the new one can't be copied
     *
     * @param is           the database file input stream (or null if the app will use
     *                     the internal embedded database)
     * @param newDbVersion the new version of the database
     * @return false - if the new database can't be copied, true - otherwise
     */
    public boolean createOrUpgradeDataBase(InputStream is, int newDbVersion) {

        try {
            // Update the configuration file only in case the upgrade of the
            // database is because of a new version of the application (not in case
            // of application database update)
            if (is != null) {
                copyDataBase(is);
            } else if (!checkDataBase() || checkDataBaseForUpgrade(newDbVersion)) {
                copyDataBase(context.getAssets().open(DB_NAME));
                Configuration.editBundledDbConfigurationFields(context,
                        newDbVersion);
            }
        } catch (IOException e) {
            if (!checkDataBase()) {
                throw new Error("Error copying database", e);
            }

            return false;
        }

        return true;
    }

    /**
     * Check if the database need to be upgraded. The old versions of the
     * application saved the new version even if the download failed, so the first
     * start of a new version of the application doesn't trust an equal one
     *
     * @param newDbVersion the new database version
     * @return true - if the database needs to be upgraded), false - otherwise
     */
    boolean checkDataBaseForUpgrade(int newDbVersion) {

        ConfigEntity config = new ConfigEntity(context);
        int currentDbVersion = config.getSofbus24DbVersion();

        return newDbVersion > currentDbVersion
                || (newDbVersion == currentDbVersion && !Configuration.isBundledDbInstalled(context));
    }

    /**
     * Check if the database already exist to avoid re-copying the file each
     * time the application is opened
     *
     * @return if the DB exists or not
     */
    private boolean checkDataBase() {
        File dbFile = context.getDatabasePath(DB_NAME);

        return dbFile.exists();
    }

    /**
     * Copies the stations database to the system folder, from where it can be
     * accessed and handled. It takes the place of the old one only when it is
     * complete, so an interrupted copy changes nothing
     *
     * @param is the database file input stream
     * @throws IOException if the database can't be copied
     */
    private void copyDataBase(InputStream is) throws IOException {

        File dbFile = context.getDatabasePath(DB_NAME);
        File tempDbFile = new File(dbFile.getPath() + ".tmp");

        // The folder doesn't exist before the first database is created
        dbFile.getParentFile().mkdirs();

        try {
            // Transfer the bytes from the InputFile to the OutputFile
            try (InputStream myInput = is;
                 FileOutputStream myOutput = new FileOutputStream(tempDbFile)) {
                byte[] buffer = new byte[1024];
                int length;

                while ((length = myInput.read(buffer)) > 0) {
                    myOutput.write(buffer, 0, length);
                }

                // Some devices report that the disk is full only here
                myOutput.getFD().sync();
            }

            // The last changes of the old database may be in the files next to it, and
            // they must not be read together with the new one
            for (String suffix : new String[]{"-journal", "-wal", "-shm"}) {
                new File(dbFile.getPath() + suffix).delete();
            }

            if (!tempDbFile.renameTo(dbFile)) {
                throw new IOException("The copied DB can't be saved");
            }
        } finally {
            tempDbFile.delete();
        }
    }

}
