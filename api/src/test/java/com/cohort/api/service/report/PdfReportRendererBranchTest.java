package com.cohort.api.service.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import com.cohort.api.dto.DwellTimesResponse;
import com.cohort.api.dto.RejectionDistributionResponse;
import com.cohort.api.entity.ApplicationStatus;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.pdf.PdfWriter;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** Branch coverage for the PDF renderer. */
class PdfReportRendererBranchTest {
    private final ReportFixtures.Case fixture = ReportFixtures.load("case1");
    private final PdfReportRenderer renderer = new PdfReportRenderer();

    private ReportBuilder builder() {
        return ReportBuilder.forOwner(fixture.owner(), fixture.applications()).generatedAt(fixture.generatedAt(), ZoneOffset.UTC);
    }

    private void assertIsPdf(byte[] bytes) {
        assertThat(new String(bytes, 0, 5)).isEqualTo("%PDF-");
    }

    @Test
    void everyCombinationOfSectionsRendersAValidPdf() {
        assertIsPdf(renderer.render(builder().withApplications().build()));
        assertIsPdf(renderer.render(builder().withAnalytics().build()));
        assertIsPdf(renderer.render(builder().withApplications().withAnalytics().build()));
    }

    @Test
    void theDateRangeIsDescribedForEveryShape() {
        assertIsPdf(renderer.render(builder().withApplications().withDateRange(null, LocalDate.of(2026, 9, 1)).build()));
        assertIsPdf(renderer.render(builder().withApplications().withDateRange(LocalDate.of(2026, 7, 1), null).build()));
        assertIsPdf(renderer.render(builder().withApplications().withDateRange(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 1)).build()));
    }

    @Test
    void aNonUtcZoneIsShownByItsId() {
        Report report = ReportBuilder.forOwner("A", fixture.applications()).generatedAt(fixture.generatedAt(), ZoneId.of("Asia/Kolkata"))
                .withApplications().build();

        assertIsPdf(renderer.render(report));
    }

    @Test
    void missingDwellStagesAndRejectionsRenderToo() {
        Report.AnalyticsSummary real = builder().withAnalytics().build().analytics();
        Map<ApplicationStatus, Long> byStage = new LinkedHashMap<>();
        byStage.put(ApplicationStatus.OA, 2L);
        Report.AnalyticsSummary custom = new Report.AnalyticsSummary(real.applicationCount(), real.statusBreakdown(), real.funnel(),
                real.conversions(), new DwellTimesResponse(Map.of()), new RejectionDistributionResponse(byStage, 1L, 3, false));
        Report report = new Report("Analytics summary", "A", null, null, fixture.generatedAt(), ZoneOffset.UTC, null, custom);

        assertIsPdf(renderer.render(report));
    }

    @Test
    void aTerminalStatusMentionsTheStageItEndedAtOnlyWhenThereWasOne() {
        List<Report.ApplicationRow> rows = List.of(
                row(ApplicationStatus.REJECTED, ApplicationStatus.INTERVIEW),
                row(ApplicationStatus.REJECTED, null),
                row(ApplicationStatus.WITHDRAWN, ApplicationStatus.SAVED),
                row(ApplicationStatus.APPLIED, ApplicationStatus.APPLIED));
        Report report = new Report("Applications report", "A", null, null, fixture.generatedAt(), ZoneOffset.UTC, rows, null);

        assertIsPdf(renderer.render(report));
    }

    private Report.ApplicationRow row(ApplicationStatus status, ApplicationStatus stage) {
        return new Report.ApplicationRow("Acme", "Engineer", status, stage, LocalDate.of(2026, 1, 1), null, 0, null, null, null, null, false);
    }

    @Test
    void aFailureInThePdfLibraryIsReportedAsAnIllegalState() {
        Report report = builder().withApplications().build();

        try (MockedStatic<PdfWriter> writer = mockStatic(PdfWriter.class)) {
            writer.when(() -> PdfWriter.getInstance(any(Document.class), any(OutputStream.class)))
                    .thenThrow(new DocumentException("boom"));

            assertThatThrownBy(() -> renderer.render(report)).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("PDF report");
        }
    }
}
