package com.cohort.api.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.AiDraftResponse;
import com.cohort.api.dto.ResumeMatchResponse;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.exception.AiUnavailableException;
import com.cohort.api.exception.ApplicationNotFoundException;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link ResumeMatchService}. */
class ResumeMatchServiceBranchTest {
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private ResumeContent resumeContent;
    private SkillExtractor skills;
    private AiService ai;
    private ResumeMatchService service;

    private final UUID userId = UUID.randomUUID();
    private Application application;

    @BeforeEach
    void setUp() {
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        resumeContent = mock(ResumeContent.class);
        skills = mock(SkillExtractor.class);
        ai = mock(AiService.class);
        service = new ResumeMatchService(applications, companies, resumeContent, skills, ai);

        Company company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        application = new Application(userId, company.getId(), "Backend Engineer", LocalDate.of(2026, 1, 1), ApplicationStatus.APPLIED);
        set(application, "id", UUID.randomUUID());
        application.setJobDescription("We need Java, SQL and Docker experience");
        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.of(company));
        when(skills.skillsIn(anyString())).thenReturn(List.of());
        when(resumeContent.forApplication(any(), any())).thenReturn(Optional.empty());
    }

    private ResumeContent.Content content(String fullText, String... lines) {
        return new ResumeContent.Content(fullText, java.util.Arrays.stream(lines).map(text -> new ResumeContent.Line(text, "Experience")).toList());
    }

    private void resume(ResumeContent.Content content) {
        when(resumeContent.forApplication(userId, application)).thenReturn(Optional.of(content));
    }

    @Test
    void anUnknownApplicationIsNotFound() {
        assertThatThrownBy(() -> service.match(userId, UUID.randomUUID())).isInstanceOf(ApplicationNotFoundException.class);
    }

    @Test
    void withoutAJobDescriptionTheUserIsAskedToAddOne() {
        application.setJobDescription("   ");

        ResumeMatchResponse response = service.match(userId, application.getId());

        assertThat(response.hasJobDescription()).isFalse();
        assertThat(response.explanation()).contains("Add a job description");
        application.setJobDescription(null);
        assertThat(service.match(userId, application.getId()).hasJobDescription()).isFalse();
    }

    @Test
    void withoutAResumeTheUserIsAskedToAttachOne() {
        ResumeMatchResponse response = service.match(userId, application.getId());

        assertThat(response.hasJobDescription()).isTrue();
        assertThat(response.hasResume()).isFalse();
        assertThat(response.explanation()).contains("Attach a resume");
    }

    @Test
    void aPostingWithNoKnownSkillsHasNothingToCompare() {
        resume(content("some resume"));

        ResumeMatchResponse response = service.match(userId, application.getId());

        assertThat(response.score()).isNull();
        assertThat(response.explanation()).contains("nothing to compare");
    }

    @Test
    void theScoreIsTheShareOfRequiredSkillsTheResumeCovers() {
        when(skills.skillsIn(org.mockito.ArgumentMatchers.contains("Backend Engineer"))).thenReturn(List.of("java", "sql", "docker"));
        when(skills.skillsIn("resume full text")).thenReturn(List.of("java", "sql"));
        when(skills.skillsIn("Built Java services backed by SQL")).thenReturn(List.of("java", "sql"));
        when(skills.skillsIn("Wrote Java tests for the team")).thenReturn(List.of("java"));
        when(skills.skillsIn("Organised the office party")).thenReturn(List.of());
        resume(content("resume full text", "Built Java services backed by SQL", "Wrote Java tests for the team", "Organised the office party"));

        ResumeMatchResponse response = service.match(userId, application.getId());

        assertThat(response.score()).isEqualTo(67);
        assertThat(response.missing()).containsExactly("docker");
        assertThat(response.explanation()).contains("2 of 3").contains("Not found in your resume: docker");
        assertThat(response.bullets()).extracting(ResumeMatchResponse.TailoringBullet::text)
                .containsExactly("Built Java services backed by SQL", "Wrote Java tests for the team");
    }

    @Test
    void aFullMatchHasNoMissingSkillsAndNoMatchedSkillsMeansNoBullets() {
        when(skills.skillsIn(org.mockito.ArgumentMatchers.contains("Backend Engineer"))).thenReturn(List.of("java"));
        when(skills.skillsIn("full")).thenReturn(List.of("java"));
        resume(content("full", "Line that mentions nothing relevant"));
        ResumeMatchResponse full = service.match(userId, application.getId());
        assertThat(full.score()).isEqualTo(100);
        assertThat(full.explanation()).doesNotContain("Not found");
        assertThat(full.bullets()).isEmpty();

        when(skills.skillsIn("full")).thenReturn(List.of());
        ResumeMatchResponse none = service.match(userId, application.getId());
        assertThat(none.matched()).isEmpty();
        assertThat(none.bullets()).isEmpty();
    }

    // --- cover letter ---------------------------------------------------------------------------------------------

    @Test
    void theTemplateGreetsTheRecruiterAndListsMatchedSkillsAndBullets() {
        application.setRecruiterName("Rita Shah");
        when(skills.skillsIn(org.mockito.ArgumentMatchers.contains("Backend Engineer"))).thenReturn(List.of("java"));
        when(skills.skillsIn("full")).thenReturn(List.of("java"));
        when(skills.skillsIn("Built Java services for payments")).thenReturn(List.of("java"));
        resume(content("full", "Built Java services for payments"));
        doThrow(new AiUnavailableException()).when(ai).complete(any(), anyString(), any());

        AiDraftResponse response = service.coverLetter(userId, application.getId());

        assertThat(response.source()).isEqualTo("template");
        assertThat(response.aiAvailable()).isFalse();
        assertThat(response.draft()).startsWith("Dear Rita Shah,").contains("lines up with what you are asking for in java")
                .contains("- Built Java services for payments").contains("at Acme");
    }

    @Test
    void theTemplateFallsBackToGenericWordingWithoutARecruiterOrMatches() {
        application.setRecruiterName(" ");
        doThrow(new AiUnavailableException()).when(ai).complete(any(), anyString(), any());

        String draft = service.coverLetter(userId, application.getId()).draft();

        assertThat(draft).startsWith("Dear hiring team,").doesNotContain("lines up").doesNotContain("A few things");
    }

    @Test
    void aGoodModelReplyIsUsedAndAnUnusableOneFallsBackToTheTemplate() {
        application.setRecruiterName(null);
        application.setJobDescription("x".repeat(5000));
        String reply = "Dear hiring team, I am applying for the Backend Engineer role at Acme and I would be glad to talk through "
                + "how my experience fits the team. Thank you for your time. Kind regards, [Your name]";
        doReturn(reply).when(ai).complete(any(), anyString(), any());
        assertThat(service.coverLetter(userId, application.getId()).source()).isEqualTo("model");

        doReturn("too short").when(ai).complete(any(), anyString(), any());
        AiDraftResponse fallback = service.coverLetter(userId, application.getId());
        assertThat(fallback.source()).isEqualTo("template");
        assertThat(fallback.aiAvailable()).isTrue();
    }

    @Test
    void aCoverLetterCanBeDraftedEvenWithoutAJobDescription() {
        application.setJobDescription(null);
        doThrow(new AiUnavailableException()).when(ai).complete(any(), anyString(), any());

        assertThat(service.coverLetter(userId, application.getId()).source()).isEqualTo("template");
    }

    @Test
    void aMissingCompanyReadsAsYourCompany() {
        when(companies.findByIdAndUserId(any(), any())).thenReturn(Optional.empty());
        doThrow(new AiUnavailableException()).when(ai).complete(any(), anyString(), any());

        assertThat(service.coverLetter(userId, application.getId()).draft()).contains("at your company");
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
