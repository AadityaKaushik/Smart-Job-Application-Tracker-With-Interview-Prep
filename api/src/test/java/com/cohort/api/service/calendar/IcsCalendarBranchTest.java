package com.cohort.api.service.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class IcsCalendarBranchTest {

    @Test
    void anEventWithoutAReminderLocationOrDescriptionOmitsThem() {
        IcsCalendar calendar = new IcsCalendar(Instant.parse("2026-06-01T10:00:00Z"));

        calendar.timedEvent("uid@cohort", "Interview", Instant.parse("2026-06-10T09:00:00Z"), Instant.parse("2026-06-10T10:00:00Z"),
                "   ", null, null);

        assertThat(calendar.render()).contains("SUMMARY:Interview").doesNotContain("LOCATION").doesNotContain("DESCRIPTION")
                .doesNotContain("BEGIN:VALARM");
    }

    @Test
    void anEventWithEveryOptionalFieldIncludesThem() {
        IcsCalendar calendar = new IcsCalendar(Instant.parse("2026-06-01T10:00:00Z"));

        calendar.timedEvent("uid@cohort", "Interview", Instant.parse("2026-06-10T09:00:00Z"), Instant.parse("2026-06-10T10:00:00Z"),
                "Office", "Notes", 30);

        assertThat(calendar.render()).contains("LOCATION:Office").contains("DESCRIPTION:Notes").contains("BEGIN:VALARM");
    }
}
