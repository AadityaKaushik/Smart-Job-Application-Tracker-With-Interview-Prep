package com.cohort.api.service.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import com.cohort.api.entity.Resume;
import com.cohort.api.entity.ResumeSection;
import com.cohort.api.entity.ResumeSection.SectionType;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.pdf.PdfWriter;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class ResumePdfBuilderTest {
    private final ResumePdfBuilder builder = new ResumePdfBuilder();
    private final UUID resumeId = UUID.randomUUID();

    private ResumeSection section(SectionType type, String title, String organisation, LocalDate start, LocalDate end, String description) {
        ResumeSection section = new ResumeSection(resumeId, type);
        section.setTitle(title);
        section.setOrganisation(organisation);
        section.setStartDate(start);
        section.setEndDate(end);
        section.setDescription(description);
        return section;
    }

    private void assertIsPdf(byte[] bytes) {
        assertThat(new String(bytes, 0, 5)).isEqualTo("%PDF-");
    }

    @Test
    void aFullResumeWithEverySectionTypeRendersAPdf() {
        Resume resume = new Resume(UUID.randomUUID(), "Asha Rao");
        resume.setTargetRole("Backend Engineer");
        resume.setSummary("Builds reliable services.");

        byte[] pdf = builder.build(resume, List.of(
                section(SectionType.achievement, "Award", null, null, null, "Won a hackathon"),
                section(SectionType.education, "B.Tech", "DAU", LocalDate.of(2022, 8, 1), LocalDate.of(2026, 5, 1), null),
                section(SectionType.skill, "Skills", null, null, null, "Java, SQL"),
                section(SectionType.project, "Cohort", "Team project", null, null, "A job tracker"),
                section(SectionType.experience, "Intern", "Acme", LocalDate.of(2025, 6, 1), null, "Built an API")));

        assertIsPdf(pdf);
    }

    @Test
    void aBareResumeWithNoRoleSummaryOrSectionsStillRenders() {
        assertIsPdf(builder.build(new Resume(UUID.randomUUID(), "Bare"), List.of()));
        Resume blank = new Resume(UUID.randomUUID(), "Blank");
        blank.setTargetRole("   ");
        blank.setSummary("");
        assertIsPdf(builder.build(blank, List.of()));
    }

    @Test
    void entriesDescribeDatesInEveryShape() {
        Resume resume = new Resume(UUID.randomUUID(), "Dates");
        assertIsPdf(builder.build(resume, List.of(
                section(SectionType.experience, null, null, LocalDate.of(2024, 1, 1), null, null),
                section(SectionType.experience, null, null, null, LocalDate.of(2024, 6, 1), null),
                section(SectionType.experience, null, null, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 1), "Both"),
                section(SectionType.experience, "Titled", null, LocalDate.of(2024, 1, 1), null, null),
                section(SectionType.experience, null, null, null, null, null))));
    }

    @Test
    void aFailureInThePdfLibraryIsReportedAsAnIllegalState() {
        Resume resume = new Resume(UUID.randomUUID(), "Broken");

        try (MockedStatic<PdfWriter> writer = mockStatic(PdfWriter.class)) {
            writer.when(() -> PdfWriter.getInstance(any(Document.class), any(OutputStream.class)))
                    .thenThrow(new DocumentException("boom"));

            assertThatThrownBy(() -> builder.build(resume, List.of())).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("resume PDF");
        }
    }
}
