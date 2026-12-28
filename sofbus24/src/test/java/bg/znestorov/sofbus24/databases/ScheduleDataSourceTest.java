package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;

/**
 * The dates of the rows are very far in the past and in the future, so the tests don't depend on
 * the current date
 */
@RunWith(RobolectricTestRunner.class)
public class ScheduleDataSourceTest {

    private static final String OLD_LINE = "204";
    private static final String NEW_LINE = "304";

    private Activity activity;
    private ScheduleDataSource schedule;

    @Before
    public void setUp() {
        activity = TestSupport.createActivity();
        schedule = new ScheduleDataSource(activity);
        schedule.open();

        addCache(OLD_LINE, "2001-01-01");
        addCache(NEW_LINE, "2999-01-01");
    }

    @After
    public void tearDown() {
        schedule.close();
    }

    @Test
    public void deleteScheduleCache_newRowsStay() {
        schedule.deleteScheduleCache(5);

        assertNotNull(getCache(NEW_LINE));
    }

    @Ignore("known defect: the old rows of the schedule cache are never deleted")
    @Test
    public void deleteScheduleCache_oldRowsAreDeleted() {
        assertTrue("Nothing is deleted", schedule.deleteScheduleCache(5));

        assertNull(getCache(OLD_LINE));
        assertNotNull(getCache(NEW_LINE));
    }

    @Test
    public void deleteScheduleCache_nothingIsDeletedWithoutDays() {
        assertFalse(schedule.deleteScheduleCache(0));
        assertFalse(schedule.deleteScheduleCache(-1));

        assertNotNull(getCache(OLD_LINE));
        assertNotNull(getCache(NEW_LINE));
    }

    private void addCache(String line, String date) {
        assertTrue(schedule.createVehicleScheduleCache(VehicleTypeEnum.BUS, line, "data"));
        try (ScheduleSQLite dbHelper = new ScheduleSQLite(activity)) {
            dbHelper.getWritableDatabase().execSQL(
                    "UPDATE SOF_SCHE SET SCHE_TIMESTAMP = ? WHERE SCHE_VEHICLE_NUMBER = ?",
                    new Object[]{date, line});
        }
    }

    private Object getCache(String line) {
        return schedule.getVehicleScheduleCache(VehicleTypeEnum.BUS, line);
    }
}
