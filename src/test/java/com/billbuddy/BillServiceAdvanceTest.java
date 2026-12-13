package com.billbuddy;

import com.billbuddy.service.BillService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Recurring-bill date arithmetic, including month-end and leap-year edges. */
class BillServiceAdvanceTest {

    @Test
    void advancesWeekly() {
        assertEquals("2026-12-20", BillService.advance("2026-12-13", "WEEKLY"));
    }

    @Test
    void advancesMonthly() {
        assertEquals("2027-01-13", BillService.advance("2026-12-13", "MONTHLY"));
    }

    @Test
    @DisplayName("31 January + 1 month clamps to the end of February")
    void clampsToShorterMonth() {
        assertEquals("2027-02-28", BillService.advance("2027-01-31", "MONTHLY"));
        assertEquals("2028-02-29", BillService.advance("2028-01-31", "MONTHLY"));
    }

    @Test
    void advancesYearly() {
        assertEquals("2027-12-13", BillService.advance("2026-12-13", "YEARLY"));
        assertEquals("2029-02-28", BillService.advance("2028-02-29", "YEARLY"));
    }

    @Test
    void defaultsToMonthlyForUnknownFrequency() {
        assertEquals("2027-01-13", BillService.advance("2026-12-13", null));
        assertEquals("2027-01-13", BillService.advance("2026-12-13", "FORTNIGHTLY"));
    }

    @Test
    void rejectsMalformedDates() {
        assertThrows(RuntimeException.class, () -> BillService.advance("13/12/2026", "MONTHLY"));
    }
}
