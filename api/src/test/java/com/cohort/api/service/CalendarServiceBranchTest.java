package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.exception.InterviewNotFoundException;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.InterviewRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

/** White-box tests for every branch of {@link CalendarService}. */
class CalendarServiceBranchTest {
    private InterviewRepository interviews;
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private CalendarService service;

    private final UUID userId = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-06-01T10:00:00Z");
    private Company company;
    private Application application;

    @BeforeEach
    void setUp() {
        interviews = mock(InterviewRepository.class);
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        service = new CalendarService(interviews, applications, companies, Clock.fixed(now, ZoneOffset.UTC));

        company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        application = application("Engineer", LocalDate.of(2026, 7, 1), ApplicationStatus.INTERVIEW);
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.of(company));
        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
    }

    private Application application(String title, LocalDate deadline, ApplicationStatus status) {
        Application created = new Application(userId, company.getId(), title, LocalDate.of(2026, 1, 1), status);
        created.setDeadline(deadline);
        set(created, "id", UUID.randomUUID());
        return created;
    }

    private Interview interview(Instant scheduledAt, Integer duration) {
        Interview interview = new Interview(application.getId(), userId, (short) 2, InterviewRoundType.SYSTEM_DESIGN);
        interview.setScheduledAt(scheduledAt);
        interview.setDurationMinutes(duration);
        set(interview, "id", UUID.randomUUID());
        when(interviews.findByIdAndUserId(interview.getId(), userId)).thenReturn(Optional.of(interview));
        return interview;
    }

    @Test
    void anInterviewEventDescribesTheRoundTheModeAndTheInterviewer() {
        Interview interview = interview(Instant.parse("2026-06-10T09:00:00Z"), 45);
        interview.setMode(Interview.Mode.video);
        interview.setInterviewerName("Sam Lee");
        application.setLocation("Pune");
        application.setJobUrl("https://jobs.example.com/1");

        String ics = service.interviewCalendar(userId, interview.getId());

        assertThat(ics).contains("SUMMARY:Acme interview\\, round 2 (system design)").contains("LOCATION:Pune")
                .contains("Mode: video").contains("Interviewer: Sam Lee").contains("DTEND:20260610T094500Z").contains("TRIGGER");
    }

    @Test
    void withoutADurationLocationModeInterviewerOrLinkTheEventStillWorks() {
        Interview interview = interview(Instant.parse("2026-06-10T09:00:00Z"), null);

        String ics = service.interviewCalendar(userId, interview.getId());

        assertThat(ics).contains("DTEND:20260610T100000Z").doesNotContain("LOCATION").doesNotContain("Mode:").doesNotContain("Interviewer:");
    }

    @Test
    void theLocationFallsBackToTheJobLink() {
        Interview interview = interview(Instant.parse("2026-06-10T09:00:00Z"), 30);
        application.setJobUrl("https://jobs.example.com/1");

        assertThat(service.interviewCalendar(userId, interview.getId())).contains("LOCATION:https://jobs.example.com/1");
    }

    @Test
    void anUnknownOrUnscheduledInterviewIsNotFound() {
        Interview unscheduled = interview(null, 30);

        assertThatThrownBy(() -> service.interviewCalendar(userId, UUID.randomUUID())).isInstanceOf(InterviewNotFoundException.class);
        assertThatThrownBy(() -> service.interviewCalendar(userId, unscheduled.getId())).isInstanceOf(InterviewNotFoundException.class);
    }

    @Test
    void anInterviewWhoseApplicationOrCompanyIsGoneFails() {
        Interview orphan = new Interview(UUID.randomUUID(), userId, (short) 1, InterviewRoundType.OA);
        orphan.setScheduledAt(Instant.parse("2026-06-10T09:00:00Z"));
        set(orphan, "id", UUID.randomUUID());
        when(interviews.findByIdAndUserId(orphan.getId(), userId)).thenReturn(Optional.of(orphan));
        assertThatThrownBy(() -> service.interviewCalendar(userId, orphan.getId())).isInstanceOf(InterviewNotFoundException.class);

        Interview interview = interview(Instant.parse("2026-06-10T09:00:00Z"), 30);
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.interviewCalendar(userId, interview.getId())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theUpcomingCalendarListsInterviewsInOrderAndOnlyLiveFutureDeadlines() {
        Interview later = interview(Instant.parse("2026-06-20T09:00:00Z"), 30);
        Interview sooner = interview(Instant.parse("2026-06-05T09:00:00Z"), 30);
        when(interviews.findAll(any(Specification.class))).thenReturn(List.of(later, sooner));

        Application upcoming = application("Platform Engineer", LocalDate.of(2026, 6, 15), ApplicationStatus.APPLIED);
        upcoming.setJobUrl("https://jobs.example.com/2");
        Application today = application("Today Role", LocalDate.of(2026, 6, 1), ApplicationStatus.APPLIED);
        Application past = application("Past Role", LocalDate.of(2026, 5, 1), ApplicationStatus.APPLIED);
        Application noDeadline = application("No Deadline", null, ApplicationStatus.APPLIED);
        Application archived = application("Archived", LocalDate.of(2026, 7, 1), ApplicationStatus.APPLIED);
        archived.setArchivedAt(Instant.now());
        Application finished = application("Finished", LocalDate.of(2026, 7, 1), ApplicationStatus.REJECTED);
        when(applications.findAllByUserId(userId)).thenReturn(List.of(upcoming, today, past, noDeadline, archived, finished));

        String ics = service.upcomingCalendar(userId);

        assertThat(ics.indexOf("2026-06-05".replace("-", ""))).isLessThan(ics.indexOf("20260620"));
        assertThat(ics).contains("Application deadline: Acme\\, Platform Engineer").contains("Application deadline: Acme\\, Today Role")
                .doesNotContain("Past Role").doesNotContain("No Deadline").doesNotContain("Archived").doesNotContain("Finished");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDeadlineForAnUnownedCompanyFails() {
        when(interviews.findAll(any(Specification.class))).thenReturn(List.of());
        Application upcoming = application("Role", LocalDate.of(2026, 6, 15), ApplicationStatus.APPLIED);
        when(applications.findAllByUserId(userId)).thenReturn(List.of(upcoming));
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.upcomingCalendar(userId)).isInstanceOf(IllegalStateException.class);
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
