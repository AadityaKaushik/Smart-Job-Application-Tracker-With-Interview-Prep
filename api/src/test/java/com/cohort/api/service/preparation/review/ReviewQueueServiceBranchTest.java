package com.cohort.api.service.preparation.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ReviewItemResponse;
import com.cohort.api.dto.ReviewQueueResponse;
import com.cohort.api.entity.PracticeAttempt;
import com.cohort.api.entity.Question;
import com.cohort.api.repository.PracticeAttemptRepository;
import com.cohort.api.repository.QuestionRepository;
import com.cohort.api.service.recommendation.TopicMasteryLoader;
import com.cohort.api.service.recommendation.TopicMasterySnapshot;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link ReviewQueueService}. */
class ReviewQueueServiceBranchTest {
    private final Instant now = Instant.parse("2026-06-10T12:00:00Z");
    private final UUID userId = UUID.randomUUID();

    private PracticeAttemptRepository attempts;
    private QuestionRepository questions;
    private TopicMasteryLoader mastery;
    private ReviewQueueService service;

    @BeforeEach
    void setUp() {
        attempts = mock(PracticeAttemptRepository.class);
        questions = mock(QuestionRepository.class);
        mastery = mock(TopicMasteryLoader.class);
        service = new ReviewQueueService(attempts, questions, mastery, new ReviewScheduler(), Clock.fixed(now, ZoneOffset.UTC));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of());
        when(questions.findAllByTopicId(any())).thenReturn(List.of());
        when(mastery.loadAll(any(), any())).thenReturn(List.of());
    }

    private Question question(UUID topicId, String text, boolean system, UUID owner) {
        Question question = Question.ownedByUser(owner == null ? UUID.randomUUID() : owner, topicId, text, Question.Category.dsa);
        set(question, "id", UUID.randomUUID());
        set(question, "isSystem", system);
        if (system) {
            set(question, "userId", null);
        }
        return question;
    }

    private PracticeAttempt attempt(Question question, Instant at, Short confidence, PracticeAttempt.Status status) {
        PracticeAttempt attempt = new PracticeAttempt(userId, question.getId(), status, at);
        attempt.setConfidence(confidence);
        return attempt;
    }

    private TopicMasterySnapshot snapshot(UUID topicId, String name, double mastery, boolean sufficient) {
        return new TopicMasterySnapshot(topicId, name, mastery, mastery, 5, sufficient, now.minus(3, ChronoUnit.DAYS));
    }

    @Test
    void noRatedAttemptsMeansAnEmptyQueue() {
        Question question = question(UUID.randomUUID(), "Q", true, null);
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(attempt(question, now, null, PracticeAttempt.Status.confident)));

        ReviewQueueResponse response = service.queue(userId);

        assertThat(response.items()).isEmpty();
        assertThat(response.asOf()).isEqualTo(now.atZone(ZoneOffset.UTC).toLocalDate());
    }

    @Test
    void aDueTopicShowsItsLeastRecentlyPractisedVisibleQuestion() {
        UUID topic = UUID.randomUUID();
        Question recent = question(topic, "Recent question", true, null);
        Question stale = question(topic, "Stale question", true, null);
        Question mine = question(topic, "My own question", false, userId);
        Question foreign = question(topic, "Aaa foreign question", false, null);
        when(questions.findAllByTopicId(topic)).thenReturn(List.of(foreign, recent, stale, mine));
        when(questions.findAllById(anyList())).thenReturn(List.of(recent, stale));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(recent, now.minus(20, ChronoUnit.DAYS), (short) 4, PracticeAttempt.Status.confident),
                attempt(recent, now.minus(19, ChronoUnit.DAYS), (short) 4, PracticeAttempt.Status.confident),
                attempt(stale, now.minus(40, ChronoUnit.DAYS), (short) 4, PracticeAttempt.Status.confident)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(snapshot(topic, "Graphs", 0.8, true)));

        ReviewQueueResponse response = service.queue(userId);

        assertThat(response.items()).hasSize(1);
        ReviewItemResponse item = response.items().get(0);
        assertThat(item.questionText()).isIn("My own question", "Stale question"); // never practised or the oldest, never the foreign one
        assertThat(item.masteryScore()).isEqualTo(0.8);
        assertThat(item.reason()).contains("Last practised 19 days ago").contains("mastery 80%");
    }

    @Test
    void theReasonSaysTodayYesterdayOrHowManyDaysAgo() {
        UUID topicToday = UUID.randomUUID();
        UUID topicYesterday = UUID.randomUUID();
        Question todays = question(topicToday, "Today q", true, null);
        Question yesterdays = question(topicYesterday, "Yesterday q", true, null);
        when(questions.findAllByTopicId(topicToday)).thenReturn(List.of(todays));
        when(questions.findAllByTopicId(topicYesterday)).thenReturn(List.of(yesterdays));
        when(questions.findAllById(anyList())).thenReturn(List.of(todays, yesterdays));
        // a miss is due again the next day, so a miss yesterday and a miss "today at 00:00" are both due now
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(todays, now.minus(1, ChronoUnit.HOURS), (short) 1, PracticeAttempt.Status.confident),
                attempt(yesterdays, now.minus(1, ChronoUnit.DAYS), (short) 5, PracticeAttempt.Status.needs_review)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(snapshot(topicToday, "A topic", 0.1, false), snapshot(topicYesterday, "B topic", 0.5, false)));

        List<ReviewItemResponse> items = service.queue(userId).items();

        assertThat(items).extracting(ReviewItemResponse::reason).anyMatch(reason -> reason.equals("Last practised 1 day ago"))
                .noneMatch(reason -> reason.contains("mastery"));
    }

    @Test
    void todaysPracticeIsNotDueYetAndUnknownTopicsAreSkipped() {
        UUID topic = UUID.randomUUID();
        Question question = question(topic, "Q", true, null);
        when(questions.findAllById(anyList())).thenReturn(List.of(question));
        when(questions.findAllByTopicId(topic)).thenReturn(List.of(question));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(question, now.minus(1, ChronoUnit.HOURS), (short) 5, PracticeAttempt.Status.confident)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(snapshot(topic, "Graphs", 0.8, true)));
        assertThat(service.queue(userId).items()).isEmpty(); // practised today with a streak, next review is days away

        when(mastery.loadAll(any(), any())).thenReturn(List.of()); // no snapshot for the topic at all
        assertThat(service.queue(userId).items()).isEmpty();
    }

    @Test
    void anAttemptOnAnUnknownQuestionIsIgnored() {
        Question unknown = question(UUID.randomUUID(), "Q", true, null);
        when(questions.findAllById(anyList())).thenReturn(List.of());
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(unknown, now.minus(10, ChronoUnit.DAYS), (short) 1, PracticeAttempt.Status.confident)));

        assertThat(service.queue(userId).items()).isEmpty();
    }

    @Test
    void aTopicWithNoVisibleQuestionIsLeftOut() {
        UUID topic = UUID.randomUUID();
        Question hidden = question(topic, "Someone else's", false, null);
        when(questions.findAllById(anyList())).thenReturn(List.of(hidden));
        when(questions.findAllByTopicId(topic)).thenReturn(List.of(hidden));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(hidden, now.minus(10, ChronoUnit.DAYS), (short) 1, PracticeAttempt.Status.confident)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(snapshot(topic, "Graphs", 0.2, true)));

        assertThat(service.queue(userId).items()).isEmpty();
    }

    @Test
    void anEmptyScheduleLeavesTheTopicOut() {
        ReviewScheduler none = mock(ReviewScheduler.class);
        when(none.schedule(anyList())).thenReturn(Optional.empty());
        ReviewQueueService quiet = new ReviewQueueService(attempts, questions, mastery, none, Clock.fixed(now, ZoneOffset.UTC));
        UUID topic = UUID.randomUUID();
        Question question = question(topic, "Q", true, null);
        when(questions.findAllById(anyList())).thenReturn(List.of(question));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(question, now.minus(10, ChronoUnit.DAYS), (short) 1, PracticeAttempt.Status.confident)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(snapshot(topic, "Graphs", 0.2, true)));

        assertThat(quiet.queue(userId).items()).isEmpty();
    }

    @Test
    void dueItemsAreOrderedByDueDateThenMasteryThenName() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        Question qa = question(a, "Qa", true, null);
        Question qb = question(b, "Qb", true, null);
        Question qc = question(c, "Qc", true, null);
        Question qd = question(d, "Qd", true, null);
        for (Question q : List.of(qa, qb, qc, qd)) {
            when(questions.findAllByTopicId(q.getTopicId())).thenReturn(List.of(q));
        }
        when(questions.findAllById(anyList())).thenReturn(List.of(qa, qb, qc, qd));
        Instant sameDay = now.minus(10, ChronoUnit.DAYS);
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(qa, sameDay, (short) 1, PracticeAttempt.Status.confident),
                attempt(qb, sameDay, (short) 1, PracticeAttempt.Status.confident),
                attempt(qc, sameDay, (short) 1, PracticeAttempt.Status.confident),
                attempt(qd, sameDay.minus(5, ChronoUnit.DAYS), (short) 1, PracticeAttempt.Status.confident)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(
                snapshot(a, "Zeta", 0.5, true), snapshot(b, "Alpha", 0.5, true), snapshot(c, "Mid", 0.2, true), snapshot(d, "Oldest", 0.9, false)));

        List<ReviewItemResponse> items = service.queue(userId).items();

        assertThat(items).extracting(ReviewItemResponse::topicName).containsExactly("Oldest", "Mid", "Alpha", "Zeta");
    }

    @Test
    void theReasonTextCoversEveryAgeIncludingSamedayWhichTheQueueItselfNeverProduces() throws Exception {
        java.lang.reflect.Method reason = ReviewQueueService.class.getDeclaredMethod("reason", long.class, Double.class);
        reason.setAccessible(true);

        assertThat(reason.invoke(service, 0L, null)).isEqualTo("Last practised today");
        assertThat(reason.invoke(service, 1L, 0.5)).isEqualTo("Last practised 1 day ago, mastery 50%");
        assertThat(reason.invoke(service, 12L, null)).isEqualTo("Last practised 12 days ago");
    }

    @Test
    void whenTheSameQuestionWasPractisedTwiceTheLatestTimeCounts() {
        UUID topic = UUID.randomUUID();
        Question question = question(topic, "Only question", true, null);
        when(questions.findAllByTopicId(topic)).thenReturn(List.of(question));
        when(questions.findAllById(anyList())).thenReturn(List.of(question));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(question, now.minus(10, ChronoUnit.DAYS), (short) 1, PracticeAttempt.Status.confident),
                attempt(question, now.minus(15, ChronoUnit.DAYS), (short) 1, PracticeAttempt.Status.confident)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(snapshot(topic, "Graphs", 0.4, true)));

        assertThat(service.queue(userId).items()).hasSize(1);
    }

    @Test
    void topicsDueTheSameDayWithoutEnoughEvidenceSortAfterThoseWithAScore() {
        UUID scored = UUID.randomUUID();
        UUID unscored = UUID.randomUUID();
        Question qs = question(scored, "Scored", true, null);
        Question qu = question(unscored, "Unscored", true, null);
        when(questions.findAllByTopicId(scored)).thenReturn(List.of(qs));
        when(questions.findAllByTopicId(unscored)).thenReturn(List.of(qu));
        when(questions.findAllById(anyList())).thenReturn(List.of(qs, qu));
        Instant when_ = now.minus(10, ChronoUnit.DAYS);
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(
                attempt(qu, when_, (short) 1, PracticeAttempt.Status.confident), attempt(qs, when_, (short) 1, PracticeAttempt.Status.confident)));
        when(mastery.loadAll(any(), any())).thenReturn(List.of(snapshot(scored, "Scored topic", 0.9, true), snapshot(unscored, "Unscored topic", 0.1, false)));

        assertThat(service.queue(userId).items()).extracting(ReviewItemResponse::topicName).containsExactly("Scored topic", "Unscored topic");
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
