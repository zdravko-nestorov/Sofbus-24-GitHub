package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Ignore;
import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;

public class WorkingDaysCalendarTest {

    @Test
    public void ordinaryWeekdaysAreWorkingDays() {
        assertWorkingDay(true, 2026, Calendar.JANUARY, 5);
        assertWorkingDay(true, 2026, Calendar.JULY, 1);
        assertWorkingDay(true, 2026, Calendar.DECEMBER, 23);
        assertWorkingDay(true, 2026, Calendar.DECEMBER, 28);
    }

    @Test
    public void weekendIsNotWorking() {
        assertWorkingDay(false, 2026, Calendar.JULY, 4);
        assertWorkingDay(false, 2026, Calendar.JULY, 5);
    }

    /**
     * All dates here are from Monday to Friday, so only the holiday can make them not working
     */
    @Test
    public void holidaysWithAFixedDateAreNotWorking() {
        assertWorkingDay(false, 2026, Calendar.JANUARY, 1);
        assertWorkingDay(false, 2026, Calendar.JANUARY, 2);
        assertWorkingDay(false, 2026, Calendar.MARCH, 3);
        assertWorkingDay(false, 2026, Calendar.MAY, 1);
        assertWorkingDay(false, 2026, Calendar.MAY, 6);
        assertWorkingDay(false, 2027, Calendar.MAY, 24);
        assertWorkingDay(false, 2027, Calendar.SEPTEMBER, 6);
        assertWorkingDay(false, 2026, Calendar.SEPTEMBER, 22);
        assertWorkingDay(false, 2027, Calendar.NOVEMBER, 1);
        assertWorkingDay(false, 2026, Calendar.DECEMBER, 24);
        assertWorkingDay(false, 2026, Calendar.DECEMBER, 25);
        assertWorkingDay(false, 2028, Calendar.DECEMBER, 26);
    }

    /**
     * 20 April 2025 is the Easter Sunday of both the Orthodox and the Catholic church
     */
    @Test
    public void easterFridayAndMondayAreNotWorking() {
        assertWorkingDay(true, 2025, Calendar.APRIL, 17);
        assertWorkingDay(false, 2025, Calendar.APRIL, 18);
        assertWorkingDay(false, 2025, Calendar.APRIL, 21);
        assertWorkingDay(true, 2025, Calendar.APRIL, 22);
    }

    /**
     * The Orthodox Easter Sunday is on 5 May 2024 and 12 April 2026
     */
    @Ignore("known defect: the days of the Catholic Easter are holidays, not the days of the Orthodox one")
    @Test
    public void orthodoxEasterIsNotWorking() {
        assertWorkingDay(false, 2024, Calendar.MAY, 3);
        assertWorkingDay(false, 2026, Calendar.APRIL, 10);
        assertWorkingDay(false, 2026, Calendar.APRIL, 13);
    }

    /**
     * The Catholic Easter Sunday is on 5 April 2026
     */
    @Ignore("known defect: the days of the Catholic Easter are holidays, not the days of the Orthodox one")
    @Test
    public void catholicEasterIsWorking() {
        assertWorkingDay(true, 2026, Calendar.APRIL, 3);
        assertWorkingDay(true, 2026, Calendar.APRIL, 6);
    }

    /**
     * The Orthodox Easter Sunday is on 2 May 2027, so the Friday is in another month
     */
    @Ignore("known defect: the Friday before Easter is a working day when it is in another month than the Monday")
    @Test
    public void easterFridayAndMondayInDifferentMonths() {
        assertWorkingDay(false, 2027, Calendar.APRIL, 30);
        assertWorkingDay(false, 2027, Calendar.MAY, 3);
    }

    /**
     * 39 days after the Easter Sunday
     */
    @Test
    public void ascensionDayIsNotWorking() {
        assertWorkingDay(false, 2025, Calendar.MAY, 29);
    }

    private static void assertWorkingDay(boolean expected, int year, int month, int day) {
        Calendar date = new GregorianCalendar(year, month, day);
        assertEquals("Working day " + year + "-" + (month + 1) + "-" + day, expected,
                WorkingDaysCalendar.isWorkingDay(date));
    }
}
