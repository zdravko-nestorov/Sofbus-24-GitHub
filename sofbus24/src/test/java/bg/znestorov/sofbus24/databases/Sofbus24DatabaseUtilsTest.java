package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.util.concurrent.atomic.AtomicReference;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.virtualboards.FakeTransportSite;

/**
 * The database with the stops is created and changed while the widget may read it
 */
@RunWith(RobolectricTestRunner.class)
public class Sofbus24DatabaseUtilsTest {

    private static final long WAIT_MS = 1000;

    /**
     * What another thread does at the most dangerous moment
     */
    private static Runnable other;
    private static Thread otherThread;
    private static boolean isOtherFinishedTooEarly;

    @Before
    public void setUp() {
        other = null;
        otherThread = null;
        isOtherFinishedTooEarly = false;
        FakeTransportSite.install();
        FakeTransportSite.reset();
    }

    @Test
    public void create_theWidgetWaitsForTheWholeDatabase() throws Exception {
        AtomicReference<StationEntity> found = new AtomicReference<>();
        Activity widget = TestSupport.createActivity();
        other = () -> {
            StationsDataSource stations = new StationsDataSource(widget);
            stations.open();
            found.set(stations.getStation("1287"));
            stations.close();
        };

        Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(createActivity(OnOpenActivity.class));
        otherThread.join();

        assertFalse("The database is read before it is ready", isOtherFinishedTooEarly);
        assertNotNull(found.get());
    }

    /**
     * Otherwise the new file is deleted after the old one is installed, and the version is changed
     */
    @Test
    public void download_waitsForTheCreationOfTheDatabase() throws Exception {
        FakeTransportSite.answer(200, "new database");
        Activity screen = TestSupport.createActivityWithStationsDb();
        other = () -> Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(screen);

        ConfigEntity newConfig = new ConfigEntity();
        newConfig.setSofbus24DbVersion(Sofbus24DatabaseUtils.DB_STATIONS_VERSION + 1);
        Sofbus24DatabaseUtils.downloadSofbus24Database(createActivity(OnRenameActivity.class), newConfig);
        otherThread.join();

        assertFalse("The database is created during the change of the file", isOtherFinishedTooEarly);
        assertEquals(Sofbus24DatabaseUtils.DB_STATIONS_VERSION + 1,
                new ConfigEntity(screen).getSofbus24DbVersion());
    }

    private static Activity createActivity(Class<? extends Activity> type) {
        return Robolectric.buildActivity(type).get();
    }

    private static void startOther() {
        if (otherThread != null) {
            return;
        }

        otherThread = new Thread(other);
        otherThread.start();
        try {
            otherThread.join(WAIT_MS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        isOtherFinishedTooEarly = !otherThread.isAlive();
    }

    /**
     * The other thread starts when the creation of the database looks for a downloaded one
     */
    public static class OnOpenActivity extends Activity {

        @Override
        public FileInputStream openFileInput(String name) throws FileNotFoundException {
            startOther();
            return super.openFileInput(name);
        }
    }

    /**
     * The other thread starts before the downloaded file gets its name
     */
    public static class OnRenameActivity extends Activity {

        @Override
        public File getFileStreamPath(String name) {
            if (Sofbus24SQLite.DB_NAME.equals(name)) {
                startOther();
            }
            return super.getFileStreamPath(name);
        }
    }

}
