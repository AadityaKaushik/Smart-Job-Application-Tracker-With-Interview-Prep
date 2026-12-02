package com.cohort.api.service.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.DwellTimesResponse;
import com.cohort.api.dto.RejectionDistributionResponse;
import com.cohort.api.entity.ApplicationStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Branch coverage for the report builder, its labels and the CSV renderer. */
class ReportBranchTest {
    private final ReportFixtures.Case fixture = ReportFixtures.load("case1");
    private final CsvReportRenderer csv = new CsvReportRenderer();

    private ReportBuilder builder() {
        return ReportBuilder.forOwner(fixture.owner(), fixture.applications()).generatedAt(fixture.generatedAt(), ZoneOffset.UTC);
    }

    private String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    // --- builder --------------------------------------------------------------------------------------------------

    @Test
    void aMissingOrBlankOwnerNameFallsBackToADefault() {
        assertThat(ReportBuilder.forOwner(null, fixture.applications()).withApplications().build().ownerName()).isEqualTo("Cohort user");
        assertThat(ReportBuilder.forOwner("   ", fixture.applications()).withApplications().build().ownerName()).isEqualTo("Cohort user");
        assertThat(ReportBuilder.forOwner("Asha", fixture.applications()).withApplications().build().ownerName()).isEqualTo("Asha");
    }

    @Test
    void aMissingZoneMeansUtcAndAMissingGenerationTimeMeansNow() {
        Report noZone = ReportBuilder.forOwner("A", fixture.applications()).generatedAt(fixture.generatedAt(), null)
                .withApplications().build();
        Report noTime = ReportBuilder.forOwner("A", fixture.applications()).withApplications().build();

        assertThat(noZone.zone()).isEqualTo(ZoneOffset.UTC);
        assertThat(noTime.generatedAt()).isAfter(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void theTitleFollowsTheSectionsUnlessOverridden() {
        assertThat(builder().withApplications().withAnalytics().build().title()).isEqualTo("Job search progress report");
        assertThat(builder().withSectionsFor(ReportType.applications).build().title()).isEqualTo("Applications report");
        assertThat(builder().withSectionsFor(ReportType.analytics_summary).build().title()).isEqualTo("Analytics summary");
        assertThat(builder().withApplications().titled("My report").build().title()).isEqualTo("My report");
        assertThat(builder().withApplications().titled("   ").build().title()).isEqualTo("Applications report");
        assertThat(builder().withApplications().titled(null).build().title()).isEqualTo("Applications report");
    }

    @Test
    void aReportNeedsASectionAndAValidDateRange() {
        assertThatThrownBy(() -> builder().build()).isInstanceOf(IllegalStateException.class).hasMessageContaining("section");
        assertThatThrownBy(() -> builder().withApplications().withDateRange(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 8, 1)).build())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("after it ends");
    }

    @Test
    void aOneSidedDateRangeIsAccepted() {
        assertThat(builder().withApplications().withDateRange(LocalDate.of(2026, 8, 1), null).build().applications()).isNotNull();
        assertThat(builder().withApplications().withDateRange(null, LocalDate.of(2026, 8, 1)).build().applications()).isNotNull();
    }

    // --- labels ---------------------------------------------------------------------------------------------------

    @Test
    void everyStatusHasAReadableLabel() {
        assertThat(ReportLabels.status(null)).isEmpty();
        for (ApplicationStatus status : ApplicationStatus.values()) {
            assertThat(ReportLabels.status(status)).as(status.name()).isNotBlank();
        }
        assertThat(ReportLabels.status(ApplicationStatus.ACCEPTED)).isEqualTo("Accepted");
        assertThat(ReportLabels.status(ApplicationStatus.DECLINED)).isEqualTo("Declined");
    }

    @Test
    void capitalisedHandlesNullAndBlank() {
        assertThat(ReportLabels.capitalised(null)).isEmpty();
        assertThat(ReportLabels.capitalised("  ")).isEmpty();
        assertThat(ReportLabels.capitalised("hybrid")).isEqualTo("Hybrid");
    }

    // --- csv ------------------------------------------------------------------------------------------------------

    @Test
    void aCsvHoldsExactlyOneTable() {
        Report both = builder().withApplications().withAnalytics().build();

        assertThatThrownBy(() -> csv.render(both)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cellsAreQuotedAndNeutralisedAgainstFormulaInjection() {
        assertThat(CsvReportRenderer.cell(null)).isEmpty();
        assertThat(CsvReportRenderer.cell("plain")).isEqualTo("plain");
        assertThat(CsvReportRenderer.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvReportRenderer.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvReportRenderer.cell("line\nbreak")).isEqualTo("\"line\nbreak\"");
        assertThat(CsvReportRenderer.cell("carriage\rreturn")).isEqualTo("\"carriage\rreturn\"");
        assertThat(CsvReportRenderer.cell("=SUM(A1)")).isEqualTo("'=SUM(A1)");
        assertThat(CsvReportRenderer.cell("-5")).isEqualTo("'-5");
        assertThat(CsvReportRenderer.cell("@user")).isEqualTo("'@user");
    }

    @Test
    void theDateRangeNoteDescribesOpenEndedRanges() {
        String all = text(csv.render(builder().withAnalytics().build()));
        String fromOnly = text(csv.render(builder().withAnalytics().withDateRange(LocalDate.of(2026, 7, 1), null).build()));
        String toOnly = text(csv.render(builder().withAnalytics().withDateRange(null, LocalDate.of(2026, 9, 1)).build()));
        String both = text(csv.render(builder().withAnalytics().withDateRange(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 1)).build()));

        assertThat(all).contains("All dates");
        assertThat(fromOnly).contains("Applied 2026-07-01 to today");
        assertThat(toOnly).contains("Applied any time to 2026-09-01");
        assertThat(both).contains("Applied 2026-07-01 to 2026-09-01");
    }

    @Test
    void analyticsWithMissingStagesAndRejectionsStillRender() {
        Report.AnalyticsSummary real = builder().withAnalytics().build().analytics();
        Map<ApplicationStatus, Long> byStage = new java.util.LinkedHashMap<>();
        byStage.put(ApplicationStatus.OA, 3L);
        byStage.put(ApplicationStatus.INTERVIEW, 1L);
        Report.AnalyticsSummary custom = new Report.AnalyticsSummary(real.applicationCount(), real.statusBreakdown(), real.funnel(),
                real.conversions(), new DwellTimesResponse(Map.of()), new RejectionDistributionResponse(byStage, 2L, 4, true));
        Report report = new Report("Analytics summary", "A", null, null, fixture.generatedAt(), ZoneOffset.UTC, null, custom);

        String rendered = text(csv.render(report));

        assertThat(rendered).doesNotContain("Median days in stage");
        assertThat(rendered).contains("Rejected at stage,Online assessment,3");
        assertThat(rendered).contains("Rejected at stage,Interview,1");
    }

    @Test
    void anInsufficientRejectionSampleIsFlagged() {
        Report.AnalyticsSummary real = builder().withAnalytics().build().analytics();
        Report.AnalyticsSummary custom = new Report.AnalyticsSummary(real.applicationCount(), real.statusBreakdown(), real.funnel(),
                real.conversions(), real.dwellTimes(), new RejectionDistributionResponse(Map.of(ApplicationStatus.OA, 1L), 0L, 1, false));
        Report report = new Report("Analytics summary", "A", null, null, fixture.generatedAt(), ZoneOffset.UTC, null, custom);

        assertThat(text(csv.render(report))).contains("Rejected at stage,Online assessment,1,,,1,no,");
    }

    // --- expiry job -----------------------------------------------------------------------------------------------

    @Test
    void theExpiryJobAsksTheServiceToDeleteWhatHasExpired() {
        ReportService service = mock(ReportService.class);
        when(service.deleteExpired(org.mockito.ArgumentMatchers.any(Instant.class))).thenReturn(2, 0);
        ReportExpiryJob job = new ReportExpiryJob(service);

        job.deleteExpiredOnSchedule();
        job.deleteExpiredOnSchedule();

        verify(service, org.mockito.Mockito.times(2)).deleteExpired(org.mockito.ArgumentMatchers.any(Instant.class));
    }
}
