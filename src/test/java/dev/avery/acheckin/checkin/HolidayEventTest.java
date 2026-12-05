package dev.avery.acheckin.checkin;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HolidayEventTest {

    private static HolidayEvent createEvent(boolean enabled, String startDate, String endDate, boolean oncePerEvent) {
        return new HolidayEvent(
                "test_holiday",
                enabled,
                "<red>Test Holiday</red>",
                startDate,
                endDate,
                oncePerEvent,
                List.of(),
                List.of(),
                List.of(),
                List.of()
        );
    }

    @Test
    void sameYearRangeChecksBoundariesAndDisabledState() {
        HolidayEvent christmas = createEvent(true, "12-24", "12-26", true);

        assertFalse(christmas.isActiveOn(LocalDate.of(2026, 12, 23)));
        assertTrue(christmas.isActiveOn(LocalDate.of(2026, 12, 24)));
        assertTrue(christmas.isActiveOn(LocalDate.of(2026, 12, 25)));
        assertTrue(christmas.isActiveOn(LocalDate.of(2026, 12, 26)));
        assertFalse(christmas.isActiveOn(LocalDate.of(2026, 12, 27)));

        HolidayEvent disabled = createEvent(false, "12-24", "12-26", true);
        assertFalse(disabled.isActiveOn(LocalDate.of(2026, 12, 25)));

        HolidayEvent singleDay = createEvent(true, "05-01", "05-01", false);
        assertFalse(singleDay.isActiveOn(LocalDate.of(2026, 4, 30)));
        assertTrue(singleDay.isActiveOn(LocalDate.of(2026, 5, 1)));
        assertFalse(singleDay.isActiveOn(LocalDate.of(2026, 5, 2)));
    }

    @Test
    void crossYearRangeChecksDecemberAndJanuary() {
        HolidayEvent newYear = createEvent(true, "12-25", "01-02", true);

        assertFalse(newYear.isActiveOn(LocalDate.of(2026, 12, 24)));
        assertTrue(newYear.isActiveOn(LocalDate.of(2026, 12, 25)));
        assertTrue(newYear.isActiveOn(LocalDate.of(2026, 12, 31)));
        assertTrue(newYear.isActiveOn(LocalDate.of(2027, 1, 1)));
        assertTrue(newYear.isActiveOn(LocalDate.of(2027, 1, 2)));
        assertFalse(newYear.isActiveOn(LocalDate.of(2027, 1, 3)));
    }

    @Test
    void invalidDatesReturnNullAndDeactivateEvent() {
        assertNull(HolidayEvent.parseMonthDay(null));
        assertNull(HolidayEvent.parseMonthDay(""));
        assertNull(HolidayEvent.parseMonthDay("   "));
        assertNull(HolidayEvent.parseMonthDay("02-30"));
        assertNull(HolidayEvent.parseMonthDay("13-01"));
        assertNull(HolidayEvent.parseMonthDay("12/25"));
        assertEquals(MonthDay.of(2, 29), HolidayEvent.parseMonthDay(" 02-29 "));

        HolidayEvent invalidStart = createEvent(true, "02-30", "03-05", true);
        HolidayEvent invalidEnd = createEvent(true, "12-24", "13-01", true);
        assertFalse(invalidStart.isActiveOn(LocalDate.of(2026, 3, 1)));
        assertFalse(invalidEnd.isActiveOn(LocalDate.of(2026, 12, 25)));
    }

    @Test
    void resolveCycleKeyHandlesOncePerEventAndDailyModes() {
        HolidayEvent sameYearOnce = createEvent(true, "12-24", "12-26", true);
        assertEquals("2026", sameYearOnce.resolveCycleKey(LocalDate.of(2026, 12, 24)));
        assertEquals("2026", sameYearOnce.resolveCycleKey(LocalDate.of(2026, 12, 26)));

        HolidayEvent crossYearOnce = createEvent(true, "12-25", "01-02", true);
        assertEquals("2026", crossYearOnce.resolveCycleKey(LocalDate.of(2026, 12, 25)));
        assertEquals("2026", crossYearOnce.resolveCycleKey(LocalDate.of(2026, 12, 31)));
        assertEquals("2026", crossYearOnce.resolveCycleKey(LocalDate.of(2027, 1, 1)));
        assertEquals("2026", crossYearOnce.resolveCycleKey(LocalDate.of(2027, 1, 2)));

        HolidayEvent dailyHoliday = createEvent(true, "12-25", "01-02", false);
        assertEquals("2026-12-25", dailyHoliday.resolveCycleKey(LocalDate.of(2026, 12, 25)));
        assertEquals("2027-01-01", dailyHoliday.resolveCycleKey(LocalDate.of(2027, 1, 1)));
    }
}
