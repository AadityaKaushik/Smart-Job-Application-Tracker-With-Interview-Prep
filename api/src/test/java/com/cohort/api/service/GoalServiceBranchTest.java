package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ActivityResponse;
import com.cohort.api.dto.GoalResponse;
import com.cohort.api.dto.SetGoalRequest;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Contact;
import com.cohort.api.entity.Goal;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.entity.PracticeAttempt;
import com.cohort.api.exception.GoalNotFoundException;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.ContactRepository;
import com.cohort.api.repository.GoalRepository;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.PracticeAttemptRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link GoalService}. */
class GoalServiceBranchTest {
    private GoalRepository goals;
    private ApplicationRepository applications;
    private InterviewRepository interviews;
    private PracticeAttemptRepository attempts;
    private ContactRepository contacts;
    private GoalService service;

    private final UUID userId = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        goals = mock(GoalRepository.class);
        applications = mock(ApplicationRepository.class);
        interviews = mock(InterviewRepository.class);
        attempts = mock(PracticeAttemptRepository.class);
        contacts = mock(ContactRepository.class);
        service = new GoalService(goals, applications, interviews, attempts, contacts);

        when(goals.findAllByUserId(userId)).thenReturn(List.of());
        when(applications.findAllByUserId(userId)).thenReturn(List.of());
        when(interviews.findAllByUserId(userId)).thenReturn(List.of());
        when(attempts.findAllByUserId(userId)).thenReturn(List.of());
        when(contacts.findAllByUserId(userId)).thenReturn(List.of());
    }

    private Application application(LocalDate applied) {
        return new Application(userId, UUID.randomUUID(), "Engineer", applied, ApplicationStatus.APPLIED);
    }

    private Interview interview(Instant scheduledAt) {
        Interview interview = new Interview(UUID.randomUUID(), userId, (short) 1, InterviewRoundType.TECHNICAL);
        interview.setScheduledAt(scheduledAt);
        return interview;
    }

    @Test
    void listReportsProgressThisWeekAndWhetherTheTargetIsMet() {
        Goal applicationsGoal = new Goal(userId, Goal.Metric.applications, 2);
        Goal interviewsGoal = new Goal(userId, Goal.Metric.interviews, 5);
        set(applicationsGoal, "id", UUID.randomUUID());
        when(goals.findAllByUserId(userId)).thenReturn(List.of(interviewsGoal, applicationsGoal));
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application(today), application(today),
                application(today.minusDays(40)), application(null)));
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(interview(Instant.now().minusSeconds(60)),
                interview(Instant.now().plus(2, ChronoUnit.DAYS)), interview(null)));

        List<GoalResponse> goalsList = service.list(userId);

        assertThat(goalsList).extracting(GoalResponse::metric).containsExactly(Goal.Metric.applications, Goal.Metric.interviews);
        assertThat(goalsList.get(0).progress()).isEqualTo(2);
        assertThat(goalsList.get(0).achieved()).isTrue();
        assertThat(goalsList.get(1).achieved()).isFalse();
    }

    @Test
    void settingAGoalCreatesItOrUpdatesTheTarget() {
        when(goals.findByUserIdAndMetric(userId, Goal.Metric.contacts_reached)).thenReturn(Optional.empty());
        GoalResponse created = service.set(userId, new SetGoalRequest(Goal.Metric.contacts_reached, 3));
        assertThat(created.weeklyTarget()).isEqualTo(3);

        Goal existing = new Goal(userId, Goal.Metric.practice_attempts, 1);
        when(goals.findByUserIdAndMetric(userId, Goal.Metric.practice_attempts)).thenReturn(Optional.of(existing));
        service.set(userId, new SetGoalRequest(Goal.Metric.practice_attempts, 7));
        assertThat(existing.getWeeklyTarget()).isEqualTo(7);
        verify(goals).save(existing);
    }

    @Test
    void deleteChecksOwnership() {
        Goal goal = new Goal(userId, Goal.Metric.applications, 1);
        UUID id = UUID.randomUUID();
        when(goals.findByIdAndUserId(id, userId)).thenReturn(Optional.of(goal));

        service.delete(userId, id);

        verify(goals).deleteByIdAndUserId(id, userId);
        assertThatThrownBy(() -> service.delete(userId, UUID.randomUUID())).isInstanceOf(GoalNotFoundException.class);
    }

    @Test
    void activityCountsEveryKindOfEventPerDayAndFindsStreaks() {
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application(today), application(today.minusDays(1)),
                application(today.minusDays(2)), application(today.minusDays(6))));
        PracticeAttempt practice = new PracticeAttempt(userId, UUID.randomUUID(), PracticeAttempt.Status.confident,
                today.minusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(practice));
        Contact reached = new Contact(userId, "Dana");
        reached.setLastContactedAt(today.minusDays(6).atStartOfDay().toInstant(ZoneOffset.UTC));
        when(contacts.findAllByUserId(userId)).thenReturn(List.of(reached, new Contact(userId, "Never")));

        ActivityResponse activity = service.activity(userId, 2);

        assertThat(activity.currentStreak()).isEqualTo(3);
        assertThat(activity.longestStreak()).isEqualTo(3);
        assertThat(activity.days()).isNotEmpty();
        assertThat(activity.days().get(activity.days().size() - 1).date()).isEqualTo(today);
        assertThat(activity.days().get(activity.days().size() - 1).count()).isEqualTo(1);
    }

    @Test
    void theStreakStartsFromYesterdayWhenTodayHasNoActivityAndIsZeroWhenThereIsNone() {
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application(today.minusDays(1))));
        assertThat(service.activity(userId, 1).currentStreak()).isEqualTo(1);

        when(applications.findAllByUserId(userId)).thenReturn(List.of());
        ActivityResponse none = service.activity(userId, 1);
        assertThat(none.currentStreak()).isZero();
        assertThat(none.longestStreak()).isZero();
    }

    @Test
    void theNumberOfWeeksIsClampedBetweenOneAndFiftyTwo() {
        assertThat(service.activity(userId, 0).days().size()).isLessThanOrEqualTo(7);
        assertThat(service.activity(userId, 500).days().size()).isGreaterThan(300).isLessThanOrEqualTo(52 * 7);
    }

    @Test
    void aGapBetweenActiveDaysRestartsTheRun() {
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application(today.minusDays(10)), application(today.minusDays(9)),
                application(today.minusDays(3)), application(today.minusDays(2)), application(today.minusDays(1))));

        assertThat(service.activity(userId, 3).longestStreak()).isEqualTo(3);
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
