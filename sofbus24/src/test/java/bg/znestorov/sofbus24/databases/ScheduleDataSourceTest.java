package bg.znestorov.sofbus24.databases;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.time.LocalDate;
import java.time.ZoneOffset;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;

/**
 * The dates of the first rows are very far in the past and in the future, so most tests don't depend
 * on the current date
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

    @Test
    public void deleteScheduleCache_onlyTheRowsBeforeTheLimitAreDeleted() {
        addCache("1", daysAgo(0));
        addCache("5", daysAgo(5));
        addCache("20", daysAgo(20));
        addCache("21", daysAgo(21));
        addCache("40", daysAgo(40));

        assertTrue(schedule.deleteScheduleCache(20));

        assertNotNull(getCache("1"));
        assertNotNull(getCache("5"));
        assertNotNull(getCache("20"));
        assertNull(getCache("21"));
        assertNull(getCache("40"));
    }

    @Test
    public void deleteScheduleCache_rowsWithAnUnknownDateStay() {
        String[] dates = {"", "unknown", "01.02.2001", "2001-13-45", "2001", "20", "12:00", "now"};
        for (String date : dates) {
            addCache("line " + date, date);
        }

        assertTrue(schedule.deleteScheduleCache(5));

        for (String date : dates) {
            assertNotNull("The row with the date '" + date + "' is deleted", getCache("line " + date));
        }
        assertNull(getCache(OLD_LINE));
    }

    @Test
    public void deleteOldScheduleCache_limitFromTheSettings() {
        addCache("5", daysAgo(5));
        addCache("40", daysAgo(40));

        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(activity);
        settings.edit().putBoolean(Constants.PREFERENCE_KEY_CACHE_STATE, false).commit();
        ScheduleDatabaseUtils.deleteOldScheduleCache(activity);
        assertNotNull(getCache("40"));

        settings.edit().putBoolean(Constants.PREFERENCE_KEY_CACHE_STATE, true).commit();
        ScheduleDatabaseUtils.deleteOldScheduleCache(activity);
        assertNotNull(getCache("5"));
        assertNull(getCache("40"));
        assertNull(getCache(OLD_LINE));
    }

    @Test
    public void isVehiclesScheduleCacheAvailable() {
        addCache("1'2", daysAgo(0));

        assertTrue(schedule.isVehiclesScheduleCacheAvailable(VehicleTypeEnum.BUS, OLD_LINE));
        assertTrue(schedule.isVehiclesScheduleCacheAvailable(VehicleTypeEnum.BUS, "1'2"));
        assertFalse(schedule.isVehiclesScheduleCacheAvailable(VehicleTypeEnum.TRAM, OLD_LINE));
        assertFalse(schedule.isVehiclesScheduleCacheAvailable(VehicleTypeEnum.BUS, "999"));
    }

    private static String daysAgo(int days) {
        return LocalDate.now(ZoneOffset.UTC).minusDays(days).toString();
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
