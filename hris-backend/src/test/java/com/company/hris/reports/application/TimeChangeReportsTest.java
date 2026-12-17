package com.company.hris.reports.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TimeChangeReportsTest {

    @Test
    void manualPunchShowsTheTypedLocalTimeAndType() {
        assertThat(TimeChangeReports.affects("PUNCH_ADDED_MANUALLY", "2024-11-04T08:20", "IN", null, null))
                .isEqualTo("Nov 4, 2024 8:20 AM, IN");
    }

    @Test
    void voidedPunchStoredAsUtcIsShownInManilaTime() {
        assertThat(TimeChangeReports.affects("PUNCH_VOIDED", "2024-11-04T09:05:00Z", null, null, null))
                .isEqualTo("Nov 4, 2024 5:05 PM");
    }

    @Test
    void overtimeShowsTheDayAndHours() {
        assertThat(TimeChangeReports.affects("OVERTIME_APPROVAL_REVOKED", null, null, "2024-11-05", "90"))
                .isEqualTo("Nov 5, 2024, 1:30");
    }
}
