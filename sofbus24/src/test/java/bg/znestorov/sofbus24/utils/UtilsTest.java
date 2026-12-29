package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.net.HttpURLConnection;
import java.util.Locale;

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

    /**
     * The numbers of the stops are keys for the database and for the site, so they always have
     * the same digits
     */
    @Test
    public void formatNumberOfDigits_doesNotDependOnTheLanguageOfThePhone() {
        Locale defaultLocale = Locale.getDefault();
        try {
            for (String language : new String[]{"bg-BG", "en-US", "ar-EG-u-nu-arab", "fa-IR-u-nu-arabext"}) {
                Locale.setDefault(Locale.forLanguageTag(language));
                assertEquals(language, "0682", Utils.formatNumberOfDigits("682", 4));
                assertEquals(language, "100007", Utils.formatNumberOfDigits("100007", 4));
                assertEquals(language, "ГРЕШКА", Utils.formatNumberOfDigits("ГРЕШКА", 4));
            }
        } finally {
            Locale.setDefault(defaultLocale);
        }
    }

    @Test
    public void openConnection_hasTimeLimits() throws Exception {
        HttpURLConnection connection = Utils.openConnection("http://localhost/");

        assertEquals(10000, connection.getConnectTimeout());
        assertEquals(15000, connection.getReadTimeout());
    }

    @Test
    public void getTimeDifference_overMidnightAfterOneOClock() {
        assertEquals("~1ч 40м", Utils.getTimeDifference(activity, "01:10", "23:30"));
        assertEquals("~1ч 20м", Utils.getTimeDifference(activity, "01:10", "23:50"));
        assertEquals("~1ч 20м", Utils.getTimeDifference(activity, "1:10", "23:50"));
        assertEquals("~2ч 43м", Utils.getTimeDifference(activity, "02:13", "23:30"));
    }

    /**
     * The next arrival can be the first vehicle in the morning
     */
    @Test
    public void getTimeDifference_overMidnightInTheMorning() {
        assertEquals("~5ч 20м", Utils.getTimeDifference(activity, "05:10", "23:50"));
        assertEquals("~8ч 27м", Utils.getTimeDifference(activity, "07:57", "23:30"));
        assertEquals("~10ч 30м", Utils.getTimeDifference(activity, "04:30", "18:00"));
    }

    /**
     * The next arrival of a night bus is known during the whole day
     */
    @Test
    public void getTimeDifference_nightBusSeenDuringTheDay() {
        assertEquals("~16ч 16м", Utils.getTimeDifference(activity, "00:16", "08:00"));
        assertEquals("~17ч 16м", Utils.getTimeDifference(activity, "01:16", "08:00"));
        assertEquals("~18ч 16м", Utils.getTimeDifference(activity, "02:16", "08:00"));
    }

    @Test
    public void getTimeDifference_lateVehicleIsInThePast() {
        assertEquals("---", Utils.getTimeDifference(activity, "23:49", "23:50"));
        assertEquals("---", Utils.getTimeDifference(activity, "00:59", "01:00"));
        assertEquals("---", Utils.getTimeDifference(activity, "01:08", "01:10"));
        assertEquals("---", Utils.getTimeDifference(activity, "00:08", "00:10"));
        assertEquals("---", Utils.getTimeDifference(activity, "23:59", "00:01"));
        assertEquals("---", Utils.getTimeDifference(activity, "23:59", "0:01"));
    }

    @Test
    public void getTimeDifference_limitBetweenALateVehicleAndTheNextDay() {
        assertEquals("---", Utils.getTimeDifference(activity, "13:00", "14:00"));
        assertEquals("~22ч 59м", Utils.getTimeDifference(activity, "12:59", "14:00"));
        assertEquals("---", Utils.getTimeDifference(activity, "23:30", "00:29"));
        assertEquals("~23ч 0м", Utils.getTimeDifference(activity, "23:30", "00:30"));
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
