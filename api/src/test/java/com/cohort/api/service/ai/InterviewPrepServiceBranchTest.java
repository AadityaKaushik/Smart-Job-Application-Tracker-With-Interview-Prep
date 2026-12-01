package com.cohort.api.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.AiDraftResponse;
import com.cohort.api.dto.PrepPackResponse;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewFeedback;
import com.cohort.api.entity.InterviewQuestion;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.exception.AiUnavailableException;
import com.cohort.api.exception.ApplicationNotFoundException;
import com.cohort.api.exception.InterviewNotFoundException;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.InterviewFeedbackRepository;
import com.cohort.api.repository.InterviewQuestionRepository;
import com.cohort.api.repository.InterviewRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link InterviewPrepService}. */
class InterviewPrepServiceBranchTest {
    private InterviewRepository interviews;
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private InterviewQuestionRepository questions;
    private InterviewFeedbackRepository feedbacks;
    private ResumeContent resumeContent;
    private SkillExtractor skills;
    private AiService ai;
    private InterviewPrepService service;

    private final UUID userId = UUID.randomUUID();
    private Company company;
    private Application application;
    private Interview current;

    @BeforeEach
    void setUp() {
        interviews = mock(InterviewRepository.class);
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        questions = mock(InterviewQuestionRepository.class);
        feedbacks = mock(InterviewFeedbackRepository.class);
        resumeContent = mock(ResumeContent.class);
        skills = mock(SkillExtractor.class);
        ai = mock(AiService.class);
        service = new InterviewPrepService(interviews, applications, companies, questions, feedbacks, resumeContent, skills, ai);

        company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        application = application("Backend Engineer");
        current = interview(application, (short) 3, Interview.Outcome.pending, null);
        when(interviews.findByIdAndUserId(current.getId(), userId)).thenReturn(Optional.of(current));
        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.of(company));
        when(applications.findAllByUserIdAndCompanyId(userId, company.getId())).thenReturn(List.of(application));
        when(interviews.findAllByUserIdAndApplicationIdOrderByRoundNumberAsc(userId, application.getId()))
                .thenReturn(List.of(current));
        when(feedbacks.findAllByUserIdAndInterviewIdIn(any(), anyCollection())).thenReturn(List.of());
        when(questions.findAllByUserIdAndInterviewIdOrderByCreatedAtAsc(any(), any())).thenReturn(List.of());
        when(skills.skillsIn(anyString())).thenReturn(List.of());
        when(resumeContent.forApplication(any(), any())).thenReturn(Optional.empty());
    }

    private Application application(String title) {
        Application created = new Application(userId, company.getId(), title, LocalDate.of(2026, 1, 1), ApplicationStatus.INTERVIEW);
        set(created, "id", UUID.randomUUID());
        return created;
    }

    private Interview interview(Application owner, short round, Interview.Outcome outcome, Instant completedAt) {
        Interview created = new Interview(owner.getId(), userId, round, InterviewRoundType.TECHNICAL);
        created.setOutcome(outcome);
        created.setCompletedAt(completedAt);
        set(created, "id", UUID.randomUUID());
        return created;
    }

    // --- pack -----------------------------------------------------------------------------------------------------

    @Test
    void packRejectsAnUnknownInterviewApplicationOrCompany() {
        assertThatThrownBy(() -> service.pack(userId, UUID.randomUUID())).isInstanceOf(InterviewNotFoundException.class);

        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.pack(userId, current.getId())).isInstanceOf(ApplicationNotFoundException.class);

        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.pack(userId, current.getId())).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void packCollectsEarlierRoundsWithTheirDebriefsAndEveryQuestionAsked() {
        Application other = application("Platform Engineer");
        Interview completedRound = interview(application, (short) 1, Interview.Outcome.passed, Instant.parse("2026-02-01T10:00:00Z"));
        Interview decidedWithoutDate = interview(other, (short) 1, Interview.Outcome.failed, null);
        Interview stillPending = interview(other, (short) 2, Interview.Outcome.pending, null);
        when(applications.findAllByUserIdAndCompanyId(userId, company.getId())).thenReturn(List.of(application, other));
        when(interviews.findAllByUserIdAndApplicationIdOrderByRoundNumberAsc(userId, application.getId()))
                .thenReturn(List.of(completedRound, current));
        when(interviews.findAllByUserIdAndApplicationIdOrderByRoundNumberAsc(userId, other.getId()))
                .thenReturn(List.of(decidedWithoutDate, stillPending));

        InterviewFeedback debrief = new InterviewFeedback(completedRound.getId(), userId);
        debrief.setWhatWentWell("Clear answers");
        debrief.setWhatWentPoorly("Ran out of time");
        debrief.setImprovementAreas("Pacing");
        when(feedbacks.findAllByUserIdAndInterviewIdIn(any(), anyCollection())).thenReturn(List.of(debrief));

        InterviewQuestion categorised = new InterviewQuestion(completedRound.getId(), userId, "Reverse a list",
                InterviewQuestion.Category.dsa);
        InterviewQuestion uncategorised = new InterviewQuestion(current.getId(), userId, "Tell me about yourself", null);
        when(questions.findAllByUserIdAndInterviewIdOrderByCreatedAtAsc(userId, completedRound.getId())).thenReturn(List.of(categorised));
        when(questions.findAllByUserIdAndInterviewIdOrderByCreatedAtAsc(userId, current.getId())).thenReturn(List.of(uncategorised));

        PrepPackResponse pack = service.pack(userId, current.getId());

        assertThat(pack.pastRounds()).hasSize(2); // the pending round is not "past"
        PrepPackResponse.PastRound withNotes = pack.pastRounds().stream().filter(r -> r.outcome().equals("passed")).findFirst().orElseThrow();
        assertThat(withNotes.improvementAreas()).isEqualTo("Pacing");
        PrepPackResponse.PastRound withoutNotes = pack.pastRounds().stream().filter(r -> r.outcome().equals("failed")).findFirst().orElseThrow();
        assertThat(withoutNotes.wentWell()).isNull();
        assertThat(withoutNotes.jobTitle()).isEqualTo("Platform Engineer");
        assertThat(pack.questionsAsked()).extracting(PrepPackResponse.AskedQuestion::category).containsExactlyInAnyOrder("dsa", null);
    }

    // --- resume highlights ----------------------------------------------------------------------------------------

    private ResumeContent.Content content(String... lines) {
        List<ResumeContent.Line> resumeLines = java.util.Arrays.stream(lines).map(text -> new ResumeContent.Line(text, "Experience")).toList();
        return new ResumeContent.Content("full text", resumeLines);
    }

    @Test
    void highlightsPreferResumeLinesThatMentionWantedSkills() {
        application.setJobDescription("We use Java and Spring");
        when(skills.skillsIn(org.mockito.ArgumentMatchers.contains("Backend Engineer"))).thenReturn(List.of("java"));
        when(skills.skillsIn("Built services in Java")).thenReturn(List.of("java"));
        when(skills.skillsIn("Organised the office party")).thenReturn(List.of());
        when(resumeContent.forApplication(userId, application))
                .thenReturn(Optional.of(content("Built services in Java", "Organised the office party")));

        assertThat(service.pack(userId, current.getId()).resumeHighlights()).containsExactly("Built services in Java");
    }

    @Test
    void highlightsFallBackToTheFirstThreeLinesWhenNothingMatches() {
        when(resumeContent.forApplication(userId, application)).thenReturn(Optional.of(
                content("Line number one here", "Line number two here", "Line number three here", "Line number four here")));

        assertThat(service.pack(userId, current.getId()).resumeHighlights())
                .containsExactly("Line number one here", "Line number two here", "Line number three here");
    }

    @Test
    void highlightsAreEmptyWithoutAResume() {
        assertThat(service.pack(userId, current.getId()).resumeHighlights()).isEmpty();
    }

    // --- summary --------------------------------------------------------------------------------------------------

    private PrepPackResponse richPack() {
        return new PrepPackResponse(UUID.randomUUID(), "Acme", "Backend Engineer", 3, "TECHNICAL", Instant.now(), "Sam Lee",
                "Lead", List.of("Ask about on-call"),
                List.of(new PrepPackResponse.PastRound(1, "OA", "Backend Engineer", "passed", "Good", "Slow", "Pacing"),
                        new PrepPackResponse.PastRound(2, "HR", "Backend Engineer", "failed", null, null, null)),
                List.of(new PrepPackResponse.AskedQuestion("Reverse a list", "dsa", 1)),
                List.of(new PrepPackResponse.WeakTopic("Graphs", true, 30), new PrepPackResponse.WeakTopic("Caching", false, 0)),
                List.of(), 0.72, "72%");
    }

    private PrepPackResponse barePack() {
        return new PrepPackResponse(UUID.randomUUID(), "Acme", "Backend Engineer", 1, "OA", null, null, null, List.of(),
                List.of(), List.of(), List.of(), List.of(), null, null);
    }

    @Test
    void aGoodModelReplyIsUsedAsTheSummary() {
        InterviewPrepService spied = spy(service);
        doReturn(richPack()).when(spied).pack(userId, current.getId());
        String reply = "Round 3 at Acme is a technical interview with Sam Lee. Review graphs and caching, and revisit pacing "
                + "from your earlier rounds before you go in.";
        doReturn(reply).when(ai).complete(any(), anyString(), any());

        AiDraftResponse response = spied.summary(userId, current.getId());

        assertThat(response.source()).isEqualTo("model");
        assertThat(response.draft()).isEqualTo(reply);
    }

    @Test
    void anUnusableReplyFallsBackToTheTemplateDescribingEverythingKnown() {
        InterviewPrepService spied = spy(service);
        doReturn(richPack()).when(spied).pack(userId, current.getId());
        doReturn("nope").when(ai).complete(any(), anyString(), any());

        AiDraftResponse response = spied.summary(userId, current.getId());

        assertThat(response.source()).isEqualTo("template");
        assertThat(response.aiAvailable()).isTrue();
        assertThat(response.draft()).contains("Readiness for this role is 72%").contains("Spend time on Graphs, Caching")
                .contains("2 earlier round(s)");
    }

    @Test
    void anUnavailableModelFallsBackToTheBareTemplate() {
        InterviewPrepService spied = spy(service);
        doReturn(barePack()).when(spied).pack(userId, current.getId());
        doThrow(new AiUnavailableException()).when(ai).complete(any(), anyString(), any());

        AiDraftResponse response = spied.summary(userId, current.getId());

        assertThat(response.aiAvailable()).isFalse();
        assertThat(response.draft()).isEqualTo("Round 1 at Acme for Backend Engineer.");
    }

    @Test
    void summaryWorksEndToEndThroughPack() {
        doThrow(new AiUnavailableException()).when(ai).complete(any(), anyString(), any());

        assertThat(service.summary(userId, current.getId()).draft()).startsWith("Round 3 at Acme");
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
