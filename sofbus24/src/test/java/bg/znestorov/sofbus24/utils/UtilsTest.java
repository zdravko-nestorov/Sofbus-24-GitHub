package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.net.HttpURLConnection;

import bg.znestorov.sofbus24.TestSupport;

@RunWith(RobolectricTestRunner.class)
public class UtilsTest {

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivity();
    }

    @Test
    public void getTimeDifference_laterInTheSameDay() {
        assertEquals("~20м", Utils.getTimeDifference(activity, "10:25", "10:05"));
        assertEquals("~2ч 5м", Utils.getTimeDifference(activity, "12:05", "10:00"));
        assertEquals("~1ч 0м", Utils.getTimeDifference(activity, "11:00", "10:00"));
    }

    @Test
    public void getTimeDifference_sameMinute() {
        assertEquals("~0м", Utils.getTimeDifference(activity, "10:05", "10:05"));
        assertEquals("~0м", Utils.getTimeDifference(activity, "00:00", "00:00"));
    }

    @Test
    public void getTimeDifference_pastTime() {
        assertEquals("---", Utils.getTimeDifference(activity, "10:04", "10:05"));
    }

    @Test
    public void getTimeDifference_overMidnight() {
        assertEquals("~25м", Utils.getTimeDifference(activity, "00:15", "23:50"));
        assertEquals("~25м", Utils.getTimeDifference(activity, "0:15", "23:50"));
        assertEquals("~1ч 29м", Utils.getTimeDifference(activity, "00:59", "23:30"));
    }

    @Test
    public void getTimeDifference_bothAfterMidnight() {
        assertEquals("~20м", Utils.getTimeDifference(activity, "00:30", "00:10"));
        assertEquals("~20м", Utils.getTimeDifference(activity, "01:10", "00:50"));
    }

    @Test
    public void openConnection_hasTimeLimits() throws Exception {
        HttpURLConnection connection = Utils.openConnection("http://localhost/");

        assertEquals(10000, connection.getConnectTimeout());
        assertEquals(15000, connection.getReadTimeout());
    }

    @Ignore("known defect: an arrival after 01:00 is shown as passed when it is seen before midnight")
    @Test
    public void getTimeDifference_overMidnightAfterOneOClock() {
        assertEquals("~1ч 40м", Utils.getTimeDifference(activity, "01:10", "23:30"));
    }

    @Test
    public void getTimeDifference_ignoresTheTextAfterTheSeparator() {
        assertEquals("~20м", Utils.getTimeDifference(activity, "10:25|1", "10:05|2"));
    }

    @Test
    public void getTimeDifference_notATime() {
        assertEquals("", Utils.getTimeDifference(activity, "", "10:05"));
        assertEquals("", Utils.getTimeDifference(activity, "10:25", "now"));
    }

    @Test
    public void getTimeDifference_blindMode() {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putBoolean(Constants.PREFERENCE_KEY_BLIND_VIEW, true).commit();

        assertEquals("2ч. 5мин.", Utils.getTimeDifference(activity, "12:05", "10:00"));
    }
}
