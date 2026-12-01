package com.cohort.api.service.fl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Difficulty;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewFeedback;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.entity.PracticeAttempt;
import com.cohort.api.entity.PreparationTask;
import com.cohort.api.entity.Question;
import com.cohort.api.entity.Resume;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.InterviewFeedbackRepository;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.PracticeAttemptRepository;
import com.cohort.api.repository.PreparationTaskRepository;
import com.cohort.api.repository.QuestionRepository;
import com.cohort.api.repository.ResumeRepository;
import com.cohort.api.repository.TopicRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link FlFeatureExtractionService}. */
class FlFeatureExtractionServiceBranchTest {
    private static final Instant AS_OF = Instant.parse("2026-06-01T12:00:00Z");

    private PracticeAttemptRepository practiceAttempts;
    private QuestionRepository questions;
    private TopicRepository topics;
    private PreparationTaskRepository tasks;
    private ApplicationRepository applications;
    private ResumeRepository resumes;
    private InterviewRepository interviews;
    private InterviewFeedbackRepository feedback;
    private FlFeatureExtractionService service;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        practiceAttempts = mock(PracticeAttemptRepository.class);
        questions = mock(QuestionRepository.class);
        topics = mock(TopicRepository.class);
        tasks = mock(PreparationTaskRepository.class);
        applications = mock(ApplicationRepository.class);
        resumes = mock(ResumeRepository.class);
        interviews = mock(InterviewRepository.class);
        feedback = mock(InterviewFeedbackRepository.class);
        service = new FlFeatureExtractionService(
                practiceAttempts, questions, topics, tasks, applications, resumes, interviews, feedback);

        lenient().when(practiceAttempts.findAllByUserId(userId)).thenReturn(List.of());
        lenient().when(tasks.findAllByUserId(userId)).thenReturn(List.of());
        lenient().when(applications.findAllByUserId(userId)).thenReturn(List.of());
        lenient().when(resumes.findAllByUserId(userId)).thenReturn(List.of());
        lenient().when(interviews.findAllByUserId(userId)).thenReturn(List.of());
        lenient().when(feedback.findAllByUserId(userId)).thenReturn(List.of());
        lenient().when(topics.count()).thenReturn(10L);
    }

    @Test
    void aBusyUserExercisesEveryAggregation() {
        UUID topicA = UUID.randomUUID();
        UUID topicB = UUID.randomUUID();
        Question dsaEasy = question(topicA, Question.Category.dsa, Difficulty.easy);
        Question technicalHard = question(topicB, Question.Category.technical, Difficulty.hard);
        Question behavioural = question(topicB, Question.Category.behavioural, Difficulty.medium);
        Question design = question(topicA, Question.Category.system_design, Difficulty.hard);
        when(questions.findAllById(anyIterable())).thenReturn(List.of(dsaEasy, technicalHard, behavioural, design));

        List<PracticeAttempt> attempts = new ArrayList<>();
        attempts.add(attempt(dsaEasy.getId(), AS_OF.minus(1, ChronoUnit.DAYS), (short) 8));
        attempts.add(attempt(technicalHard.getId(), AS_OF.minus(9, ChronoUnit.DAYS), (short) 4));
        attempts.add(attempt(behavioural.getId(), AS_OF.minus(16, ChronoUnit.DAYS), (short) 6));
        attempts.add(attempt(design.getId(), AS_OF.minus(40, ChronoUnit.DAYS), (short) 10));
        attempts.add(attempt(dsaEasy.getId(), AS_OF.minus(41, ChronoUnit.DAYS), null)); // no confidence: skipped for mastery
        attempts.add(attempt(UUID.randomUUID(), AS_OF.minus(2, ChronoUnit.DAYS), (short) 5)); // unknown question
        when(practiceAttempts.findAllByUserId(userId)).thenReturn(attempts);

        PreparationTask completedTask = task(topicA, PreparationTask.Status.completed, AS_OF.minus(5, ChronoUnit.DAYS),
                AS_OF.minus(30, ChronoUnit.DAYS));
        PreparationTask completedWithoutDate = task(topicB, PreparationTask.Status.completed, null,
                AS_OF.minus(30, ChronoUnit.DAYS));
        PreparationTask completedLater = task(UUID.randomUUID(), PreparationTask.Status.completed, AS_OF.plusSeconds(5),
                AS_OF.minus(30, ChronoUnit.DAYS));
        PreparationTask openTask = task(topicA, PreparationTask.Status.open, null, AS_OF.minus(20, ChronoUnit.DAYS));
        PreparationTask createdLater = task(topicA, PreparationTask.Status.open, null, AS_OF.plusSeconds(60));
        PreparationTask neverCreated = task(topicA, PreparationTask.Status.open, null, null);
        when(tasks.findAllByUserId(userId)).thenReturn(
                List.of(completedTask, completedWithoutDate, completedLater, openTask, createdLater, neverCreated));

        when(applications.findAllByUserId(userId)).thenReturn(List.of(
                application(AS_OF.minus(3, ChronoUnit.DAYS)), application(AS_OF.minus(4, ChronoUnit.DAYS)),
                application(AS_OF.plusSeconds(10)), application(null)));
        List<Resume> resumeList = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            resumeList.add(resume(AS_OF.minus(i + 1, ChronoUnit.DAYS)));
        }
        when(resumes.findAllByUserId(userId)).thenReturn(resumeList);

        UUID applicationOne = UUID.randomUUID();
        UUID applicationTwo = UUID.randomUUID();
        Interview completed = interview(applicationOne, InterviewRoundType.TECHNICAL, null, null);
        completed.setCompletedAt(AS_OF.minus(10, ChronoUnit.DAYS));
        Interview scheduledOnly = interview(applicationOne, InterviewRoundType.FINAL, AS_OF.minus(2, ChronoUnit.DAYS), null);
        Interview createdOnly = interview(applicationTwo, InterviewRoundType.OA, null, AS_OF.minus(50, ChronoUnit.DAYS));
        Interview future = interview(applicationTwo, InterviewRoundType.HR, AS_OF.plusSeconds(3600), null);
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(completed, scheduledOnly, createdOnly, future));

        List<InterviewFeedback> debriefs = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            debriefs.add(debrief((short) (1 + i % 5), AS_OF.minus(20 - i, ChronoUnit.DAYS)));
        }
        debriefs.add(debrief(null, AS_OF.minus(1, ChronoUnit.DAYS))); // not rated
        debriefs.add(debrief((short) 5, null)); // no submission time: ignored entirely
        when(feedback.findAllByUserId(userId)).thenReturn(debriefs);

        FlFeatureVector vector = service.extract(userId, AS_OF);

        // mastery: topicA = mean(0.8, 1.0) = 0.9, topicB = mean(0.4, 0.6) = 0.5
        assertThat(vector.masteryMean()).isCloseTo(0.7, within(1e-9));
        assertThat(vector.masteryMin()).isCloseTo(0.5, within(1e-9));
        assertThat(vector.masteryStd()).isCloseTo(0.2, within(1e-9));
        assertThat(vector.hardRatio()).isCloseTo(2.0 / 6.0, within(1e-9));
        assertThat(vector.shareDsa()).isCloseTo(2.0 / 6.0, within(1e-9));
        assertThat(vector.shareTechnical()).isCloseTo(1.0 / 6.0, within(1e-9));
        assertThat(vector.shareBehavioural()).isCloseTo(1.0 / 6.0, within(1e-9));
        assertThat(vector.shareSystemDesign()).isCloseTo(1.0 / 6.0, within(1e-9));
        assertThat(vector.topicBreadth()).isCloseTo(2.0 / 10.0, within(1e-9));
        // three of five countable tasks... completedTask counts; the other two completed ones do not
        assertThat(vector.taskCompletionRate()).isCloseTo(3.0 / 4.0 * (1.0 / 3.0), within(1e-9));
        assertThat(vector.resumeVariants()).isEqualTo(1.0);
        assertThat(vector.practiceConsistency()).isGreaterThan(0.0);
        assertThat(vector.confidenceMean()).isGreaterThan(0.0);
        assertThat(vector.recentSelfRating()).isBetween(0.0, 1.0);
        assertThat(vector.roundsPerApplication()).isGreaterThan(0.0);
        assertThat(vector.roundTypeOrdinal()).isEqualTo(InterviewRoundType.FINAL.ordinal() / 6.0);
    }

    @Test
    void anEmptyTopicTableFallsBackToTheDefaultTaxonomySize() {
        UUID topic = UUID.randomUUID();
        Question q = question(topic, Question.Category.dsa, Difficulty.easy);
        when(topics.count()).thenReturn(0L);
        when(questions.findAllById(anyIterable())).thenReturn(List.of(q));
        when(practiceAttempts.findAllByUserId(userId))
                .thenReturn(List.of(attempt(q.getId(), AS_OF.minus(1, ChronoUnit.DAYS), (short) 5)));

        FlFeatureVector vector = service.extract(userId, AS_OF);

        assertThat(vector.topicBreadth()).isCloseTo(1.0 / 40.0, within(1e-9));
    }

    @Test
    void aSingleConfidentAttemptHasNoTrendAndNoSpread() {
        UUID topic = UUID.randomUUID();
        Question q = question(topic, Question.Category.dsa, Difficulty.easy);
        when(questions.findAllById(anyIterable())).thenReturn(List.of(q));
        when(practiceAttempts.findAllByUserId(userId))
                .thenReturn(List.of(attempt(q.getId(), AS_OF.minus(1, ChronoUnit.DAYS), (short) 5)));

        FlFeatureVector vector = service.extract(userId, AS_OF);

        assertThat(vector.confidenceTrend()).isZero();
        assertThat(vector.masteryStd()).isZero();
    }

    @Test
    void aRisingConfidenceTrendIsPositiveAndAFallingOneIsNegative() {
        UUID topic = UUID.randomUUID();
        Question q = question(topic, Question.Category.dsa, Difficulty.easy);
        when(questions.findAllById(anyIterable())).thenReturn(List.of(q));
        List<PracticeAttempt> rising = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            rising.add(attempt(q.getId(), AS_OF.minus(30 - i, ChronoUnit.DAYS), (short) Math.min(10, 1 + i / 3)));
        }
        when(practiceAttempts.findAllByUserId(userId)).thenReturn(rising);
        assertThat(service.extract(userId, AS_OF).confidenceTrend()).isGreaterThan(0.0);

        List<PracticeAttempt> falling = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            falling.add(attempt(q.getId(), AS_OF.minus(10 - i, ChronoUnit.DAYS), (short) (9 - 2 * i)));
        }
        when(practiceAttempts.findAllByUserId(userId)).thenReturn(falling);
        assertThat(service.extract(userId, AS_OF).confidenceTrend()).isLessThan(0.0);
    }

    @Test
    void aFlatConfidenceHistoryHasZeroTrend() {
        UUID topic = UUID.randomUUID();
        Question q = question(topic, Question.Category.dsa, Difficulty.easy);
        when(questions.findAllById(anyIterable())).thenReturn(List.of(q));
        when(practiceAttempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(q.getId(), AS_OF.minus(3, ChronoUnit.DAYS), (short) 6),
                attempt(q.getId(), AS_OF.minus(2, ChronoUnit.DAYS), (short) 6)));

        assertThat(service.extract(userId, AS_OF).confidenceTrend()).isZero();
    }

    @Test
    void anAttemptWhoseTimestampVanishesAfterFilteringIsTreatedAsNeverHavingHappened() {
        // The first read (the as-of filter) sees a time; every later read sees none. This is the defensive
        // null handling in the recency, consistency, trend, and lead-time calculations.
        PracticeAttempt flaky = mock(PracticeAttempt.class);
        when(flaky.getAttemptedAt()).thenReturn(AS_OF.minusSeconds(60)).thenReturn(null);
        when(flaky.getQuestionId()).thenReturn(UUID.randomUUID());
        when(flaky.getConfidence()).thenReturn((short) 5);
        when(practiceAttempts.findAllByUserId(userId)).thenReturn(List.of(flaky));
        when(questions.findAllById(anyIterable())).thenReturn(List.of());

        FlFeatureVector vector = service.extract(userId, AS_OF);

        assertThat(vector.practiceRecency()).isZero();
        assertThat(vector.practiceConsistency()).isZero();
        assertThat(vector.confidenceMean()).isZero();
        assertThat(vector.confidenceTrend()).isZero();
    }

    @Test
    void anInterviewWithoutAnyTimestampIsNeverCountedAsHavingHappened() {
        Interview undated = interview(UUID.randomUUID(), InterviewRoundType.OA, null, null);
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(undated));

        FlFeatureVector vector = service.extract(userId, AS_OF);

        assertThat(vector.interviewExperience()).isZero();
        assertThat(vector.roundTypeOrdinal()).isZero();
    }

    @Test
    void trainingExamplesSkipUnratedDebriefsUnknownInterviewsAndStopAtTheCap() {
        Interview round = interview(UUID.randomUUID(), InterviewRoundType.TECHNICAL, AS_OF.minus(5, ChronoUnit.DAYS), null);
        setField(round, "id", UUID.randomUUID());
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(round));

        InterviewFeedback unrated = new InterviewFeedback(round.getId(), userId);
        InterviewFeedback orphan = new InterviewFeedback(UUID.randomUUID(), userId);
        orphan.setSelfRating((short) 3);
        List<InterviewFeedback> all = new ArrayList<>(List.of(unrated, orphan));
        for (int i = 0; i < 502; i++) {
            InterviewFeedback rated = new InterviewFeedback(round.getId(), userId);
            rated.setSelfRating((short) (i % 2 == 0 ? 4 : 2));
            all.add(rated);
        }
        when(feedback.findAllByUserId(userId)).thenReturn(all);

        List<FlTrainingExample> examples = service.trainingExamples(userId);

        assertThat(examples).hasSize(500);
        assertThat(examples.get(0).confident()).isTrue();
        assertThat(examples.get(1).confident()).isFalse();
    }

    @Test
    void aDebriefWhoseSubmissionTimeVanishesAfterFilteringIsIgnoredForTheSelfRating() {
        InterviewFeedback flaky = mock(InterviewFeedback.class);
        when(flaky.getSubmittedAt()).thenReturn(AS_OF.minusSeconds(60)).thenReturn(null);
        when(flaky.getSelfRating()).thenReturn((short) 4);
        when(feedback.findAllByUserId(userId)).thenReturn(List.of(flaky));

        assertThat(service.extract(userId, AS_OF).recentSelfRating()).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theTrendGuardsAgainstAZeroDenominator() throws Exception {
        // size() reports two entries for the early-exit check and one for the regression, which is the only
        // way the denominator can be zero.
        List<PracticeAttempt> window = mock(List.class);
        when(window.size()).thenReturn(2).thenReturn(1);
        PracticeAttempt only = mock(PracticeAttempt.class);
        when(only.getConfidence()).thenReturn((short) 5);
        when(window.get(0)).thenReturn(only);
        when(window.stream()).thenAnswer(invocation -> java.util.stream.Stream.of(only));
        java.lang.reflect.Method trend = FlFeatureExtractionService.class.getDeclaredMethod("trend", List.class);
        trend.setAccessible(true);

        assertThat((double) trend.invoke(service, window)).isZero();
    }

    // --- builders -------------------------------------------------------------------------------------------------

    private Question question(UUID topicId, Question.Category category, Difficulty difficulty) {
        Question question = Question.ownedByUser(userId, topicId, "Question?", category);
        question.setDifficulty(difficulty);
        setField(question, "id", UUID.randomUUID());
        return question;
    }

    private PracticeAttempt attempt(UUID questionId, Instant at, Short confidence) {
        PracticeAttempt attempt = new PracticeAttempt(userId, questionId, PracticeAttempt.Status.confident, at);
        attempt.setConfidence(confidence);
        return attempt;
    }

    private PreparationTask task(UUID topicId, PreparationTask.Status status, Instant completedAt, Instant createdAt) {
        PreparationTask task = new PreparationTask(userId, topicId, "Task");
        task.setStatus(status);
        task.setCompletedAt(completedAt);
        setField(task, "createdAt", createdAt);
        return task;
    }

    private Application application(Instant createdAt) {
        Application application = new Application(userId, UUID.randomUUID(), "Engineer", LocalDate.now(), ApplicationStatus.APPLIED);
        setField(application, "createdAt", createdAt);
        return application;
    }

    private Resume resume(Instant createdAt) {
        Resume resume = new Resume(userId, "Resume");
        setField(resume, "createdAt", createdAt);
        return resume;
    }

    private Interview interview(UUID applicationId, InterviewRoundType type, Instant scheduledAt, Instant createdAt) {
        Interview interview = new Interview(applicationId, userId, (short) 1, type);
        interview.setScheduledAt(scheduledAt);
        setField(interview, "createdAt", createdAt);
        return interview;
    }

    private InterviewFeedback debrief(Short rating, Instant submittedAt) {
        InterviewFeedback debrief = new InterviewFeedback(UUID.randomUUID(), userId);
        debrief.setSelfRating(rating);
        debrief.setSubmittedAt(submittedAt);
        return debrief;
    }

    private static void setField(Object entity, String name, Object value) {
        try {
            Field field = entity.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(entity, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
