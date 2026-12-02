package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CreateInterviewQuestionRequest;
import com.cohort.api.dto.CreateInterviewRequest;
import com.cohort.api.dto.InterviewFeedbackRequest;
import com.cohort.api.dto.InterviewSummary;
import com.cohort.api.dto.PagedResponse;
import com.cohort.api.dto.UpdateInterviewQuestionRequest;
import com.cohort.api.dto.UpdateInterviewRequest;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewFeedback;
import com.cohort.api.entity.InterviewQuestion;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.exception.ApplicationNotFoundException;
import com.cohort.api.exception.DuplicateRoundNumberException;
import com.cohort.api.exception.InterviewFeedbackNotFoundException;
import com.cohort.api.exception.InterviewNotFoundException;
import com.cohort.api.exception.InterviewQuestionNotFoundException;
import com.cohort.api.mapper.InterviewMapper;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.InterviewFeedbackRepository;
import com.cohort.api.repository.InterviewQuestionRepository;
import com.cohort.api.repository.InterviewRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** White-box tests for every branch of {@link InterviewService}. */
class InterviewServiceBranchTest {
    private InterviewRepository interviews;
    private InterviewQuestionRepository questions;
    private InterviewFeedbackRepository feedbacks;
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private InterviewMapper mapper;
    private InterviewService service;

    private final UUID userId = UUID.randomUUID();
    private Application application;
    private Company company;
    private Interview interview;

    @BeforeEach
    void setUp() {
        interviews = mock(InterviewRepository.class);
        questions = mock(InterviewQuestionRepository.class);
        feedbacks = mock(InterviewFeedbackRepository.class);
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        mapper = mock(InterviewMapper.class);
        service = new InterviewService(interviews, questions, feedbacks, applications, companies, mapper);

        UUID companyId = UUID.randomUUID();
        company = new Company("Acme", "acme", userId);
        set(company, "id", companyId);
        application = new Application(userId, companyId, "Engineer", LocalDate.now(), ApplicationStatus.APPLIED);
        set(application, "id", UUID.randomUUID());
        interview = new Interview(application.getId(), userId, (short) 2, InterviewRoundType.TECHNICAL);
        set(interview, "id", UUID.randomUUID());

        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(companies.findByIdAndUserId(companyId, userId)).thenReturn(Optional.of(company));
        when(interviews.findByIdAndUserId(interview.getId(), userId)).thenReturn(Optional.of(interview));
        when(interviews.save(any(Interview.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    // --- create ---------------------------------------------------------------------------------------------------

    @Test
    void createStoresEveryFieldIncludingAnExplicitOutcome() {
        Instant scheduled = Instant.parse("2026-05-01T10:00:00Z");
        CreateInterviewRequest request = new CreateInterviewRequest(application.getId(), scheduled, null, (short) 3,
                InterviewRoundType.HR, 45, Interview.Mode.video, "  Sam   Lee ", "Manager", Interview.Outcome.passed,
                (short) 4, "Went fine");
        when(interviews.existsByApplicationIdAndRoundNumber(application.getId(), (short) 3)).thenReturn(false);

        service.create(userId, request);

        ArgumentCaptor<Interview> saved = ArgumentCaptor.forClass(Interview.class);
        verify(interviews).save(saved.capture());
        assertThat(saved.getValue().getOutcome()).isEqualTo(Interview.Outcome.passed);
        assertThat(saved.getValue().getInterviewerName()).isEqualTo("Sam Lee");
        assertThat(saved.getValue().getScheduledAt()).isEqualTo(scheduled);
        verify(mapper).toDetail(any(Interview.class), eq(company), eq("Engineer"), eq(false));
    }

    @Test
    void createWithoutAnOutcomeKeepsTheDefault() {
        CreateInterviewRequest request = new CreateInterviewRequest(application.getId(), null, null, (short) 3,
                InterviewRoundType.OA, null, null, null, null, null, null, null);

        service.create(userId, request);

        ArgumentCaptor<Interview> saved = ArgumentCaptor.forClass(Interview.class);
        verify(interviews).save(saved.capture());
        assertThat(saved.getValue().getOutcome()).isEqualTo(new Interview(application.getId(), userId, (short) 1,
                InterviewRoundType.OA).getOutcome());
    }

    @Test
    void createRejectsAnUnknownApplicationAndADuplicateRound() {
        CreateInterviewRequest unknown = new CreateInterviewRequest(UUID.randomUUID(), null, null, (short) 1,
                InterviewRoundType.OA, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.create(userId, unknown)).isInstanceOf(ApplicationNotFoundException.class);

        CreateInterviewRequest duplicate = new CreateInterviewRequest(application.getId(), null, null, (short) 2,
                InterviewRoundType.OA, null, null, null, null, null, null, null);
        when(interviews.existsByApplicationIdAndRoundNumber(application.getId(), (short) 2)).thenReturn(true);
        assertThatThrownBy(() -> service.create(userId, duplicate)).isInstanceOf(DuplicateRoundNumberException.class);
        verify(interviews, never()).save(any());
    }

    @Test
    void createFailsLoudlyIfTheApplicationPointsAtACompanyTheUserDoesNotOwn() {
        when(companies.findByIdAndUserId(any(), any())).thenReturn(Optional.empty());
        CreateInterviewRequest request = new CreateInterviewRequest(application.getId(), null, null, (short) 9,
                InterviewRoundType.OA, null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(userId, request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("company");
    }

    // --- list -----------------------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private Pageable listWith(String sort, String direction) {
        when(interviews.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 5), 0));
        service.list(userId, null, null, null, 0, 5, sort, direction);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(interviews, org.mockito.Mockito.atLeastOnce()).findAll(any(Specification.class), captor.capture());
        return captor.getValue();
    }

    @Test
    void listSortsByTheRequestedColumnAndDirection() {
        Sort roundAsc = listWith("round_number", "asc").getSort();
        assertThat(roundAsc.getOrderFor("roundNumber").getDirection()).isEqualTo(Sort.Direction.ASC);

        Sort createdDesc = listWith("created_at", "desc").getSort();
        assertThat(createdDesc.getOrderFor("createdAt").getDirection()).isEqualTo(Sort.Direction.DESC);

        Sort unknownDefaultsToScheduledAt = listWith("anything", null).getSort();
        assertThat(unknownDefaultsToScheduledAt.getOrderFor("scheduledAt").getDirection()).isEqualTo(Sort.Direction.DESC);

        Sort nullSort = listWith(null, "ASC").getSort();
        assertThat(nullSort.getOrderFor("scheduledAt").getDirection()).isEqualTo(Sort.Direction.ASC);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listMarksWhichInterviewsHaveFeedback() {
        Interview withFeedback = interview;
        Interview without = new Interview(application.getId(), userId, (short) 3, InterviewRoundType.HR);
        set(without, "id", UUID.randomUUID());
        when(interviews.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(withFeedback, without), org.springframework.data.domain.PageRequest.of(0, 5), 2));
        InterviewFeedback feedback = new InterviewFeedback(withFeedback.getId(), userId);
        when(feedbacks.findAllByUserIdAndInterviewIdIn(eq(userId), anyCollection())).thenReturn(List.of(feedback));

        PagedResponse<InterviewSummary> result = service.list(userId, null, true, InterviewRoundType.TECHNICAL, 0, 5, null, null);

        assertThat(result.total()).isEqualTo(2);
        verify(mapper).toSummary(withFeedback, company, "Engineer", true);
        verify(mapper).toSummary(without, company, "Engineer", false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listFailsLoudlyIfAnInterviewPointsAtAnApplicationTheUserDoesNotOwn() {
        Interview stray = new Interview(UUID.randomUUID(), userId, (short) 1, InterviewRoundType.OA);
        when(interviews.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(stray), org.springframework.data.domain.PageRequest.of(0, 5), 1));

        assertThatThrownBy(() -> service.list(userId, null, null, null, 0, 5, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("application");
    }

    // --- getById / delete -----------------------------------------------------------------------------------------

    @Test
    void getByIdReportsWhetherFeedbackExists() {
        when(feedbacks.findByUserIdAndInterviewId(userId, interview.getId()))
                .thenReturn(Optional.of(new InterviewFeedback(interview.getId(), userId)));

        service.getById(userId, interview.getId());

        verify(mapper).toDetail(interview, company, "Engineer", true);
        assertThatThrownBy(() -> service.getById(userId, UUID.randomUUID())).isInstanceOf(InterviewNotFoundException.class);
    }

    @Test
    void deleteChecksOwnershipFirst() {
        service.delete(userId, interview.getId());
        verify(interviews).deleteByIdAndUserId(interview.getId(), userId);

        assertThatThrownBy(() -> service.delete(userId, UUID.randomUUID())).isInstanceOf(InterviewNotFoundException.class);
    }

    // --- update ---------------------------------------------------------------------------------------------------

    @Test
    void updateAppliesEveryProvidedField() {
        Instant scheduled = Instant.parse("2026-05-01T10:00:00Z");
        Instant completed = Instant.parse("2026-05-01T11:00:00Z");
        UpdateInterviewRequest request = new UpdateInterviewRequest(scheduled, completed, (short) 5, InterviewRoundType.FINAL,
                30, Interview.Mode.onsite, "Pat", "Lead", Interview.Outcome.failed, (short) 2, "Notes here");
        when(interviews.existsByApplicationIdAndRoundNumberAndIdNot(application.getId(), (short) 5, interview.getId()))
                .thenReturn(false);

        service.update(userId, interview.getId(), request);

        assertThat(interview.getRoundNumber()).isEqualTo((short) 5);
        assertThat(interview.getScheduledAt()).isEqualTo(scheduled);
        assertThat(interview.getCompletedAt()).isEqualTo(completed);
        assertThat(interview.getRoundType()).isEqualTo(InterviewRoundType.FINAL);
        assertThat(interview.getDurationMinutes()).isEqualTo(30);
        assertThat(interview.getMode()).isEqualTo(Interview.Mode.onsite);
        assertThat(interview.getInterviewerName()).isEqualTo("Pat");
        assertThat(interview.getInterviewerRole()).isEqualTo("Lead");
        assertThat(interview.getOutcome()).isEqualTo(Interview.Outcome.failed);
        assertThat(interview.getPerceivedDifficulty()).isEqualTo((short) 2);
        assertThat(interview.getNotes()).isEqualTo("Notes here");
    }

    @Test
    void updateWithNothingChangesNothing() {
        short before = interview.getRoundNumber();

        service.update(userId, interview.getId(), new UpdateInterviewRequest(null, null, null, null, null, null, null, null,
                null, null, null));

        assertThat(interview.getRoundNumber()).isEqualTo(before);
        assertThat(interview.getNotes()).isNull();
        verify(interviews, never()).existsByApplicationIdAndRoundNumberAndIdNot(any(), anyShort(), any());
    }

    private static short anyShort() {
        return org.mockito.ArgumentMatchers.anyShort();
    }

    @Test
    void updateToTheSameRoundNumberSkipsTheDuplicateCheckAndADuplicateIsRejected() {
        service.update(userId, interview.getId(), new UpdateInterviewRequest(null, null, (short) 2, null, null, null, null,
                null, null, null, null));
        verify(interviews, never()).existsByApplicationIdAndRoundNumberAndIdNot(any(), anyShort(), any());

        when(interviews.existsByApplicationIdAndRoundNumberAndIdNot(application.getId(), (short) 7, interview.getId()))
                .thenReturn(true);
        assertThatThrownBy(() -> service.update(userId, interview.getId(), new UpdateInterviewRequest(null, null, (short) 7,
                null, null, null, null, null, null, null, null))).isInstanceOf(DuplicateRoundNumberException.class);
    }

    @Test
    void updateFailsLoudlyIfTheApplicationIsNotOwned() {
        Interview stray = new Interview(UUID.randomUUID(), userId, (short) 1, InterviewRoundType.OA);
        set(stray, "id", UUID.randomUUID());
        when(interviews.findByIdAndUserId(stray.getId(), userId)).thenReturn(Optional.of(stray));

        assertThatThrownBy(() -> service.update(userId, stray.getId(), new UpdateInterviewRequest(null, null, null, null,
                null, null, null, null, null, null, null))).isInstanceOf(IllegalStateException.class);
    }

    // --- questions ------------------------------------------------------------------------------------------------

    private InterviewQuestion question() {
        InterviewQuestion question = new InterviewQuestion(interview.getId(), userId, "Why?", InterviewQuestion.Category.technical);
        set(question, "id", UUID.randomUUID());
        return question;
    }

    @Test
    void listQuestionsMapsEachOne() {
        InterviewQuestion q = question();
        when(questions.findAllByUserIdAndInterviewIdOrderByCreatedAtAsc(userId, interview.getId())).thenReturn(List.of(q));

        assertThat(service.listQuestions(userId, interview.getId())).hasSize(1);
        verify(mapper).toQuestionResponse(q);
        assertThatThrownBy(() -> service.listQuestions(userId, UUID.randomUUID())).isInstanceOf(InterviewNotFoundException.class);
    }

    @Test
    void addQuestionCopiesEveryField() {
        UUID topic = UUID.randomUUID();
        when(questions.save(any(InterviewQuestion.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.addQuestion(userId, interview.getId(), new CreateInterviewQuestionRequest("Explain TCP", topic,
                InterviewQuestion.Category.technical, InterviewQuestion.Difficulty.hard, (short) 3, 12, "Notes"));

        ArgumentCaptor<InterviewQuestion> saved = ArgumentCaptor.forClass(InterviewQuestion.class);
        verify(questions).save(saved.capture());
        assertThat(saved.getValue().getTopicId()).isEqualTo(topic);
        assertThat(saved.getValue().getTimeTakenMinutes()).isEqualTo(12);
    }

    @Test
    void updateQuestionAppliesOnlyTheProvidedFields() {
        InterviewQuestion q = question();
        when(questions.findByIdAndUserId(q.getId(), userId)).thenReturn(Optional.of(q));
        UUID topic = UUID.randomUUID();

        service.updateQuestion(userId, q.getId(), new UpdateInterviewQuestionRequest("New text", topic,
                InterviewQuestion.Category.behavioural, InterviewQuestion.Difficulty.easy, (short) 5, 9, "More notes"));

        assertThat(q.getQuestionText()).isEqualTo("New text");
        assertThat(q.getTopicId()).isEqualTo(topic);
        assertThat(q.getCategory()).isEqualTo(InterviewQuestion.Category.behavioural);
        assertThat(q.getDifficulty()).isEqualTo(InterviewQuestion.Difficulty.easy);
        assertThat(q.getSelfRating()).isEqualTo((short) 5);
        assertThat(q.getTimeTakenMinutes()).isEqualTo(9);
        assertThat(q.getNotes()).isEqualTo("More notes");

        service.updateQuestion(userId, q.getId(), new UpdateInterviewQuestionRequest(null, null, null, null, null, null, null));
        assertThat(q.getQuestionText()).isEqualTo("New text");
        assertThatThrownBy(() -> service.updateQuestion(userId, UUID.randomUUID(),
                new UpdateInterviewQuestionRequest(null, null, null, null, null, null, null)))
                .isInstanceOf(InterviewQuestionNotFoundException.class);
    }

    @Test
    void deleteQuestionChecksOwnershipFirst() {
        InterviewQuestion q = question();
        when(questions.findByIdAndUserId(q.getId(), userId)).thenReturn(Optional.of(q));

        service.deleteQuestion(userId, q.getId());

        verify(questions).deleteByIdAndUserId(q.getId(), userId);
        assertThatThrownBy(() -> service.deleteQuestion(userId, UUID.randomUUID()))
                .isInstanceOf(InterviewQuestionNotFoundException.class);
    }

    // --- feedback -------------------------------------------------------------------------------------------------

    @Test
    void getFeedbackReturnsItOrThrows() {
        InterviewFeedback feedback = new InterviewFeedback(interview.getId(), userId);
        when(feedbacks.findByUserIdAndInterviewId(userId, interview.getId())).thenReturn(Optional.of(feedback));

        service.getFeedback(userId, interview.getId());
        verify(mapper).toFeedbackResponse(feedback);

        when(feedbacks.findByUserIdAndInterviewId(userId, interview.getId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getFeedback(userId, interview.getId()))
                .isInstanceOf(InterviewFeedbackNotFoundException.class);
    }

    @Test
    void aSubmittedDebriefGetsASubmissionTimeButADraftDoesNot() {
        when(feedbacks.findByUserIdAndInterviewId(userId, interview.getId())).thenReturn(Optional.empty());
        when(feedbacks.save(any(InterviewFeedback.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.upsertFeedback(userId, interview.getId(),
                new InterviewFeedbackRequest((short) 4, "Good", "Bad", "Improve", "External", true));
        service.upsertFeedback(userId, interview.getId(),
                new InterviewFeedbackRequest((short) 4, "Good", "Bad", "Improve", "External", false));

        ArgumentCaptor<InterviewFeedback> saved = ArgumentCaptor.forClass(InterviewFeedback.class);
        verify(feedbacks, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getSubmittedAt()).isNull();
        assertThat(saved.getAllValues().get(1).getSubmittedAt()).isNotNull();
    }

    @Test
    void resubmittingAnAlreadySubmittedDebriefKeepsTheOriginalSubmissionTime() {
        Instant original = Instant.parse("2026-01-01T00:00:00Z");
        InterviewFeedback existing = new InterviewFeedback(interview.getId(), userId);
        existing.setSubmittedAt(original);
        when(feedbacks.findByUserIdAndInterviewId(userId, interview.getId())).thenReturn(Optional.of(existing));
        when(feedbacks.save(any(InterviewFeedback.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.upsertFeedback(userId, interview.getId(),
                new InterviewFeedbackRequest((short) 2, null, null, null, null, false));

        assertThat(existing.getSubmittedAt()).isEqualTo(original);
        assertThat(existing.getSelfRating()).isEqualTo((short) 2);
        verify(mapper, org.mockito.Mockito.atLeastOnce()).toFeedbackResponse(any(InterviewFeedback.class));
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
