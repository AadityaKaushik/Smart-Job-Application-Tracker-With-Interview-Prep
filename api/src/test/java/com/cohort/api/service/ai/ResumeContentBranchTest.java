package com.cohort.api.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Resume;
import com.cohort.api.entity.ResumeSection;
import com.cohort.api.entity.ResumeSection.SectionType;
import com.cohort.api.repository.ResumeRepository;
import com.cohort.api.repository.ResumeSectionRepository;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link ResumeContent}. */
class ResumeContentBranchTest {
    private ResumeRepository resumes;
    private ResumeSectionRepository sections;
    private ResumeContent content;

    private final UUID userId = UUID.randomUUID();
    private Application application;

    @BeforeEach
    void setUp() {
        resumes = mock(ResumeRepository.class);
        sections = mock(ResumeSectionRepository.class);
        content = new ResumeContent(resumes, sections);
        application = new Application(userId, UUID.randomUUID(), "Engineer", LocalDate.of(2026, 1, 1), ApplicationStatus.APPLIED);
    }

    private Resume attach(String role, String summary) {
        Resume resume = new Resume(userId, "Main");
        resume.setTargetRole(role);
        resume.setSummary(summary);
        UUID id = UUID.randomUUID();
        set(resume, "id", id);
        application.setResumeId(id);
        when(resumes.findByIdAndUserId(id, userId)).thenReturn(Optional.of(resume));
        return resume;
    }

    private ResumeSection section(SectionType type, String title, String organisation, String description) {
        ResumeSection section = new ResumeSection(UUID.randomUUID(), type);
        section.setTitle(title);
        section.setOrganisation(organisation);
        section.setDescription(description);
        return section;
    }

    @Test
    void anApplicationWithoutAResumeOrWithAMissingOneHasNoContent() {
        assertThat(content.forApplication(userId, application)).isEmpty();

        application.setResumeId(UUID.randomUUID());
        when(resumes.findByIdAndUserId(application.getResumeId(), userId)).thenReturn(Optional.empty());
        assertThat(content.forApplication(userId, application)).isEmpty();
    }

    @Test
    void theFullTextIncludesTheRoleSummaryAndEverySection() {
        Resume resume = attach("Backend Engineer", "Builds services");
        when(sections.findByResumeIdOrderBySortOrder(resume.getId())).thenReturn(List.of(
                section(SectionType.skill, "Skills", null, "Java, SQL"),
                section(SectionType.education, "B.Tech", "DAU", "Computer science")));

        ResumeContent.Content result = content.forApplication(userId, application).orElseThrow();

        assertThat(result.fullText()).contains("Backend Engineer").contains("Builds services").contains("Java, SQL").contains("DAU");
        assertThat(result.lines()).isEmpty(); // skill and education entries are not bullet material
    }

    @Test
    void blankRoleAndSummaryAreLeftOutOfTheText() {
        Resume resume = attach(null, "   ");
        when(sections.findByResumeIdOrderBySortOrder(resume.getId())).thenReturn(List.of());

        assertThat(content.forApplication(userId, application).orElseThrow().fullText()).isEmpty();
    }

    @Test
    void experienceAndProjectDescriptionsBecomeCleanedBulletLinesOfEnoughLength() {
        Resume resume = attach("Engineer", null);
        when(sections.findByResumeIdOrderBySortOrder(resume.getId())).thenReturn(List.of(
                section(SectionType.experience, "Acme", null, "- Built a payments API for merchants\n* short\n•   Reduced latency by half across services"),
                section(SectionType.project, null, null, "Wrote a job tracker with React and Spring"),
                section(SectionType.achievement, "Award", null, null)));

        List<ResumeContent.Line> lines = content.forApplication(userId, application).orElseThrow().lines();

        assertThat(lines).extracting(ResumeContent.Line::text).containsExactly("Built a payments API for merchants",
                "Reduced latency by half across services", "Wrote a job tracker with React and Spring");
        assertThat(lines).extracting(ResumeContent.Line::source).containsExactly("Acme", "Acme", "project");
    }

    private static void set(Object entity, String name, Object value) {
        try {
            Field field = entity.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(entity, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
