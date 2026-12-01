package com.cohort.api.service.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Contact;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.entity.User;
import com.cohort.api.event.UpcomingInterviewEvent;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.InterviewFeedbackRepository;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.UserRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Branch coverage for the scheduled detection job and the interview and contact detectors. */
class DetectionBranchTest {
    private final Instant now = Instant.parse("2026-06-10T12:00:00Z");
    private final UUID userId = UUID.randomUUID();

    // --- the scheduled job ----------------------------------------------------------------------------------------

    private User user() {
        User user = new User("a@example.com", "hash", "A");
        set(user, "id", UUID.randomUUID());
        return user;
    }

    @Test
    void oneUsersFailureIsCountedAndDoesNotStopTheRest() {
        UserRepository users = mock(UserRepository.class);
        StalledApplicationDetector stalled = mock(StalledApplicationDetector.class);
        InterviewEventDetector interviews = mock(InterviewEventDetector.class);
        ColdContactDetector cold = mock(ColdContactDetector.class);
        NotificationDetectionJob job = new NotificationDetectionJob(users, stalled, interviews, cold);
        User healthy = user();
        User broken = user();
        when(users.findAllByIsActiveTrue()).thenReturn(List.of(healthy, broken));
        when(stalled.detect(healthy.getId())).thenReturn(2);
        when(stalled.detect(broken.getId())).thenThrow(new IllegalStateException("boom"));
        when(interviews.detect(any(), any())).thenReturn(new InterviewEventDetector.DetectionSummary(1, 3));
        when(cold.detect(any(), any())).thenReturn(4);

        NotificationDetectionJob.RunSummary summary = job.runDetection(now);

        assertThat(summary.usersScanned()).isEqualTo(2);
        assertThat(summary.failedUsers()).isEqualTo(1);
        assertThat(summary.stalledApplications()).isEqualTo(2);
        assertThat(summary.upcomingInterviews()).isEqualTo(1);
        assertThat(summary.missingDebriefs()).isEqualTo(3);
        assertThat(summary.coldContacts()).isEqualTo(4);
    }

    @Test
    void theScheduledRunLogsBothACleanAndAFailingCycle() {
        UserRepository users = mock(UserRepository.class);
        StalledApplicationDetector stalled = mock(StalledApplicationDetector.class);
        InterviewEventDetector interviews = mock(InterviewEventDetector.class);
        ColdContactDetector cold = mock(ColdContactDetector.class);
        NotificationDetectionJob job = new NotificationDetectionJob(users, stalled, interviews, cold);
        User only = user();
        when(users.findAllByIsActiveTrue()).thenReturn(List.of(only));
        when(interviews.detect(any(), any())).thenReturn(new InterviewEventDetector.DetectionSummary(0, 0));

        job.detectOnSchedule();

        when(stalled.detect(only.getId())).thenThrow(new IllegalStateException("boom"));
        job.detectOnSchedule();
    }

    // --- interview events -----------------------------------------------------------------------------------------

    @Test
    void anInterviewWhoseApplicationIsGoneIsSkippedAndAMissingCompanyReadsAsUnknown() {
        InterviewRepository interviews = mock(InterviewRepository.class);
        InterviewFeedbackRepository feedback = mock(InterviewFeedbackRepository.class);
        ApplicationRepository applications = mock(ApplicationRepository.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        RecordingEventPublisher publisher = new RecordingEventPublisher();
        InterviewEventDetector detector = new InterviewEventDetector(interviews, feedback, applications, companies, publisher);

        UUID companyId = UUID.randomUUID();
        Application application = new Application(userId, companyId, "Engineer", LocalDate.of(2026, 1, 1), ApplicationStatus.INTERVIEW);
        set(application, "id", UUID.randomUUID());
        Interview orphan = new Interview(UUID.randomUUID(), userId, (short) 1, InterviewRoundType.OA);
        orphan.setScheduledAt(now.plus(2, ChronoUnit.HOURS));
        set(orphan, "id", UUID.randomUUID());
        Interview soon = new Interview(application.getId(), userId, (short) 2, InterviewRoundType.TECHNICAL);
        soon.setScheduledAt(now.plus(2, ChronoUnit.HOURS));
        set(soon, "id", UUID.randomUUID());
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(orphan, soon));
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application));
        when(companies.findAllByUserId(userId)).thenReturn(List.of());
        when(feedback.findAllByUserIdAndInterviewIdIn(any(), any())).thenReturn(List.of());

        InterviewEventDetector.DetectionSummary summary = detector.detect(userId, now);

        assertThat(summary.upcomingInterviews()).isEqualTo(1);
        List<UpcomingInterviewEvent> events = publisher.ofType(UpcomingInterviewEvent.class);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).companyName()).isEqualTo("Unknown company");
    }

    @Test
    void aKnownCompanyNameIsUsed() {
        InterviewRepository interviews = mock(InterviewRepository.class);
        InterviewFeedbackRepository feedback = mock(InterviewFeedbackRepository.class);
        ApplicationRepository applications = mock(ApplicationRepository.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        RecordingEventPublisher publisher = new RecordingEventPublisher();
        InterviewEventDetector detector = new InterviewEventDetector(interviews, feedback, applications, companies, publisher);
        Company company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        Application application = new Application(userId, company.getId(), "Engineer", LocalDate.of(2026, 1, 1), ApplicationStatus.INTERVIEW);
        set(application, "id", UUID.randomUUID());
        Interview soon = new Interview(application.getId(), userId, (short) 2, InterviewRoundType.TECHNICAL);
        soon.setScheduledAt(now.plus(2, ChronoUnit.HOURS));
        set(soon, "id", UUID.randomUUID());
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(soon));
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application));
        when(companies.findAllByUserId(userId)).thenReturn(List.of(company));
        when(feedback.findAllByUserIdAndInterviewIdIn(any(), any())).thenReturn(List.of());

        detector.detect(userId, now);

        assertThat(publisher.ofType(UpcomingInterviewEvent.class).get(0).companyName()).isEqualTo("Acme");
    }

    // --- cold contacts --------------------------------------------------------------------------------------------

    @Test
    void aContactWhoDeclinedIsNeverCold() {
        Contact declined = new Contact(userId, "Dana");
        declined.setReferralStatus(Contact.ReferralStatus.declined);
        declined.setLastContactedAt(now.minus(400, ChronoUnit.DAYS));
        Contact stale = new Contact(userId, "Sam");
        stale.setLastContactedAt(now.minus(400, ChronoUnit.DAYS));
        Contact fresh = new Contact(userId, "Lee");
        fresh.setLastContactedAt(now.minus(2, ChronoUnit.DAYS));
        Contact neverTouched = new Contact(userId, "Pat");

        assertThat(ColdContactDetector.isCold(declined, now)).isFalse();
        assertThat(ColdContactDetector.isCold(stale, now)).isTrue();
        assertThat(ColdContactDetector.isCold(fresh, now)).isFalse();
        assertThat(ColdContactDetector.isCold(neverTouched, now)).isFalse();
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
