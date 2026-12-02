package com.cohort.api.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.Difficulty;
import com.cohort.api.entity.InterviewQuestion;
import com.cohort.api.entity.PracticeAttempt;
import com.cohort.api.entity.Question;
import com.cohort.api.entity.Topic;
import com.cohort.api.repository.InterviewQuestionRepository;
import com.cohort.api.repository.PracticeAttemptRepository;
import com.cohort.api.repository.QuestionRepository;
import com.cohort.api.repository.TopicRepository;
import com.cohort.api.service.preparation.MasteryEngine;
import com.cohort.api.service.preparation.MasteryResult;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link TopicMasteryLoader}. */
class TopicMasteryLoaderBranchTest {
    private TopicRepository topics;
    private QuestionRepository questions;
    private PracticeAttemptRepository attempts;
    private InterviewQuestionRepository interviewQuestions;
    private MasteryEngine engine;
    private TopicMasteryLoader loader;

    private final UUID userId = UUID.randomUUID();
    private UUID topicId;
    private Topic topic;

    @BeforeEach
    void setUp() {
        topics = mock(TopicRepository.class);
        questions = mock(QuestionRepository.class);
        attempts = mock(PracticeAttemptRepository.class);
        interviewQuestions = mock(InterviewQuestionRepository.class);
        engine = mock(MasteryEngine.class);
        loader = new TopicMasteryLoader(topics, questions, attempts, interviewQuestions, engine);

        topic = mock(Topic.class);
        topicId = UUID.randomUUID();
        when(topic.getId()).thenReturn(topicId);
        when(topic.getName()).thenReturn("Graphs");
        when(topic.getDefaultDifficulty()).thenReturn(Difficulty.medium);
        when(topics.findAllByOrderByCategoryAscNameAsc()).thenReturn(List.of(topic));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of());
        when(interviewQuestions.findAllByUserIdAndTopicIdIsNotNullAndSelfRatingIsNotNull(userId)).thenReturn(List.of());
        when(engine.computeMastery(anyList(), anyList(), any(), any())).thenReturn(new MasteryResult(0.4, 0.3, 2, true));
    }

    @Test
    void aTopicWithNoEvidenceHasNoLastEvidenceTime() {
        List<TopicMasterySnapshot> snapshots = loader.loadAll(userId, Instant.now());

        assertThat(snapshots).hasSize(1);
        assertThat(snapshots.get(0).lastEvidenceAt()).isNull();
        verify(questions, never()).findAllById(any());
    }

    @Test
    void evidenceFromPracticeAndInterviewsIsGroupedByTopicAndTheLatestTimeWins() {
        Instant older = Instant.parse("2026-01-01T00:00:00Z");
        Instant newest = Instant.parse("2026-03-01T00:00:00Z");
        Instant middle = Instant.parse("2026-02-01T00:00:00Z");
        UUID questionId = UUID.randomUUID();
        Question question = Question.ownedByUser(userId, topicId, "Why?", Question.Category.dsa);
        set(question, "id", questionId);
        when(questions.findAllById(anyList())).thenReturn(List.of(question));

        PracticeAttempt first = new PracticeAttempt(userId, questionId, PracticeAttempt.Status.confident, older);
        first.setConfidence((short) 4);
        PracticeAttempt second = new PracticeAttempt(userId, questionId, PracticeAttempt.Status.confident, newest);
        second.setConfidence((short) 5);
        PracticeAttempt unrated = new PracticeAttempt(userId, questionId, PracticeAttempt.Status.confident, newest.plusSeconds(100));
        PracticeAttempt orphan = new PracticeAttempt(userId, UUID.randomUUID(), PracticeAttempt.Status.confident, newest.plusSeconds(200));
        orphan.setConfidence((short) 3);
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(first, second, unrated, orphan));

        InterviewQuestion rated = new InterviewQuestion(UUID.randomUUID(), userId, "Q", InterviewQuestion.Category.dsa);
        rated.setTopicId(topicId);
        rated.setSelfRating((short) 4);
        set(rated, "createdAt", middle);
        InterviewQuestion later = new InterviewQuestion(UUID.randomUUID(), userId, "Q2", InterviewQuestion.Category.dsa);
        later.setTopicId(topicId);
        later.setSelfRating((short) 2);
        set(later, "createdAt", Instant.parse("2026-04-01T00:00:00Z"));
        when(interviewQuestions.findAllByUserIdAndTopicIdIsNotNullAndSelfRatingIsNotNull(userId)).thenReturn(List.of(rated, later));

        TopicMasterySnapshot snapshot = loader.loadAll(userId, Instant.now()).get(0);

        assertThat(snapshot.lastEvidenceAt()).isEqualTo(Instant.parse("2026-04-01T00:00:00Z"));
        assertThat(snapshot.masteryScore()).isEqualTo(0.3);
        assertThat(snapshot.topicName()).isEqualTo("Graphs");
    }

    @Test
    void anOlderInterviewRatingDoesNotReplaceANewerPracticeTime() {
        UUID questionId = UUID.randomUUID();
        Question question = Question.ownedByUser(userId, topicId, "Why?", Question.Category.dsa);
        set(question, "id", questionId);
        when(questions.findAllById(anyList())).thenReturn(List.of(question));
        PracticeAttempt recent = new PracticeAttempt(userId, questionId, PracticeAttempt.Status.confident, Instant.parse("2026-05-01T00:00:00Z"));
        recent.setConfidence((short) 4);
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(recent));
        InterviewQuestion old = new InterviewQuestion(UUID.randomUUID(), userId, "Q", InterviewQuestion.Category.dsa);
        old.setTopicId(topicId);
        old.setSelfRating((short) 3);
        set(old, "createdAt", Instant.parse("2026-01-01T00:00:00Z"));
        when(interviewQuestions.findAllByUserIdAndTopicIdIsNotNullAndSelfRatingIsNotNull(userId)).thenReturn(List.of(old));

        assertThat(loader.loadAll(userId, Instant.now()).get(0).lastEvidenceAt()).isEqualTo(Instant.parse("2026-05-01T00:00:00Z"));
    }

    @Test
    void theLatestTimeSurvivesOlderEvidenceListedAfterIt() {
        UUID questionId = UUID.randomUUID();
        Question question = Question.ownedByUser(userId, topicId, "Why?", Question.Category.dsa);
        set(question, "id", questionId);
        when(questions.findAllById(anyList())).thenReturn(List.of(question));
        PracticeAttempt newer = new PracticeAttempt(userId, questionId, PracticeAttempt.Status.confident, Instant.parse("2026-05-01T00:00:00Z"));
        newer.setConfidence((short) 4);
        PracticeAttempt older = new PracticeAttempt(userId, questionId, PracticeAttempt.Status.confident, Instant.parse("2026-02-01T00:00:00Z"));
        older.setConfidence((short) 4);
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(newer, older));

        assertThat(loader.loadAll(userId, Instant.now()).get(0).lastEvidenceAt()).isEqualTo(Instant.parse("2026-05-01T00:00:00Z"));
    }

    @Test
    void interviewOnlyEvidenceKeepsTheLatestRatingTimeEvenWhenAnOlderOneComesLater() {
        InterviewQuestion newer = new InterviewQuestion(UUID.randomUUID(), userId, "Q", InterviewQuestion.Category.dsa);
        newer.setTopicId(topicId);
        newer.setSelfRating((short) 3);
        set(newer, "createdAt", Instant.parse("2026-06-01T00:00:00Z"));
        InterviewQuestion older = new InterviewQuestion(UUID.randomUUID(), userId, "Q2", InterviewQuestion.Category.dsa);
        older.setTopicId(topicId);
        older.setSelfRating((short) 3);
        set(older, "createdAt", Instant.parse("2026-01-01T00:00:00Z"));
        when(interviewQuestions.findAllByUserIdAndTopicIdIsNotNullAndSelfRatingIsNotNull(userId)).thenReturn(List.of(newer, older));

        assertThat(loader.loadAll(userId, Instant.now()).get(0).lastEvidenceAt()).isEqualTo(Instant.parse("2026-06-01T00:00:00Z"));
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
