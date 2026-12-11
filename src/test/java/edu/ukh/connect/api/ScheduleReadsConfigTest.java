package edu.ukh.connect.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests verifying academic semester date and holiday configuration validation in {@link ScheduleReads}.
 */
class ScheduleReadsConfigTest {

    @Test
    void acceptsBlankOrValidSemesterDatesAndHolidays() {
        assertDoesNotThrow(() -> new ScheduleReads(null, "", "", ""));
        assertDoesNotThrow(() -> new ScheduleReads(null, "2026-09-20", "2027-01-15", "2026-12-25, 2027-01-01"));
    }

    @Test
    void rejectsInvertedSemesterDateRangeAndMalformedDates() {
        IllegalArgumentException inverted = assertThrows(
                IllegalArgumentException.class,
                () -> new ScheduleReads(null, "2027-02-01", "2026-09-20", ""));
        assertTrue(inverted.getMessage().contains("must not be after"));

        assertThrows(
                IllegalArgumentException.class,
                () -> new ScheduleReads(null, "20-09-2026", "2027-01-15", ""));

        assertThrows(
                IllegalArgumentException.class,
                () -> new ScheduleReads(null, "2026-09-20", "2027-01-15", "not-a-date"));
    }
}
