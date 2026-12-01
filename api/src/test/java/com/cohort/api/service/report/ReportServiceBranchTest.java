package com.cohort.api.service.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CreateReportExportRequest;
import com.cohort.api.dto.ReportExportResponse;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.entity.ReportExport;
import com.cohort.api.entity.User;
import com.cohort.api.exception.InvalidReportRequestException;
import com.cohort.api.exception.ReportExportExpiredException;
import com.cohort.api.exception.ReportExportNotFoundException;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.ReportExportRepository;
import com.cohort.api.repository.UserRepository;
import com.cohort.api.service.analytics.ApplicationSnapshot;
import com.cohort.api.service.analytics.ApplicationSnapshotLoader;
import com.cohort.api.service.resume.storage.FileStorageStrategy;
import com.cohort.api.service.resume.storage.FileUpload;
import com.cohort.api.service.resume.storage.StoredFile;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** White-box tests for every branch of {@link ReportService}. */
class ReportServiceBranchTest {
    private ReportExportRepository exports;
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private InterviewRepository interviews;
    private UserRepository users;
    private ApplicationSnapshotLoader snapshotLoader;
    private FileStorageStrategy storage;
    private ReportRenderer csvRenderer;
    private ReportRenderer pdfRenderer;
    private ReportService service;

    private final UUID userId = UUID.randomUUID();
    private User user;
    private Application application;

    @BeforeEach
    void setUp() {
        exports = mock(ReportExportRepository.class);
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        interviews = mock(InterviewRepository.class);
        users = mock(UserRepository.class);
        snapshotLoader = mock(ApplicationSnapshotLoader.class);
        storage = mock(FileStorageStrategy.class);
        csvRenderer = mock(ReportRenderer.class);
        pdfRenderer = mock(ReportRenderer.class);
        when(csvRenderer.format()).thenReturn(ReportFormat.csv);
        when(pdfRenderer.format()).thenReturn(ReportFormat.pdf);
        when(csvRenderer.render(any(Report.class))).thenReturn(new byte[] {1, 2});
        when(pdfRenderer.render(any(Report.class))).thenReturn(new byte[] {3, 4, 5});
        service = new ReportService(exports, applications, companies, interviews, users, snapshotLoader, storage,
                List.of(csvRenderer, pdfRenderer), Duration.ofDays(7), 2);

        user = new User("a@example.com", "hash", "Asha");
        user.setTimezone("Asia/Kolkata");
        when(users.findById(userId)).thenReturn(Optional.of(user));

        Company company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        application = new Application(userId, company.getId(), "Engineer", LocalDate.of(2026, 1, 5), ApplicationStatus.APPLIED);
        set(application, "id", UUID.randomUUID());
        application.setWorkMode(Application.WorkMode.remote);
        application.setPriority(Application.Priority.high);
        ApplicationSnapshot snapshot = new ApplicationSnapshot(application.getId(), ApplicationStatus.APPLIED,
                ApplicationStatus.APPLIED, Instant.parse("2026-01-05T00:00:00Z"), List.of());
        when(snapshotLoader.load(userId)).thenReturn(List.of(snapshot));
        when(companies.findAllByUserId(userId)).thenReturn(List.of(company));
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application));
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(
                new Interview(application.getId(), userId, (short) 1, InterviewRoundType.OA)));
        when(storage.store(any(UUID.class), any(FileUpload.class))).thenReturn(new StoredFile("key", "file.csv", "text/csv", 2L));
        when(exports.save(any(ReportExport.class))).thenAnswer(invocation -> {
            ReportExport saved = invocation.getArgument(0);
            set(saved, "id", UUID.randomUUID());
            return saved;
        });
        when(exports.findAllByUserIdAndExpiresAtAfterOrderByGeneratedAtDesc(any(), any())).thenReturn(List.of());
    }

    private ReportExport export(Instant expiresAt) {
        ReportExport export = new ReportExport(userId, ReportType.applications, ReportFormat.csv, null, null, "key", "name.csv",
                "text/csv", 2L, Instant.now(), expiresAt);
        set(export, "id", UUID.randomUUID());
        when(exports.findByIdAndUserId(export.getId(), userId)).thenReturn(Optional.of(export));
        return export;
    }

    // --- create ---------------------------------------------------------------------------------------------------

    @Test
    void createRendersStoresAndRecordsAnExport() {
        ReportExportResponse response = service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));

        ArgumentCaptor<Report> report = ArgumentCaptor.forClass(Report.class);
        verify(csvRenderer).render(report.capture());
        assertThat(report.getValue().applications()).hasSize(1);
        assertThat(report.getValue().applications().get(0).workMode()).isEqualTo("remote");
        assertThat(report.getValue().applications().get(0).interviewCount()).isEqualTo(1);
        assertThat(response.fileName()).startsWith("cohort-applications-2026-01-01-to-2026-12-31");
    }

    @Test
    void createWorksWithoutAWorkModePriorityOrCompany() {
        Application bare = new Application(userId, UUID.randomUUID(), "Analyst", LocalDate.of(2026, 2, 1), ApplicationStatus.SAVED);
        set(bare, "id", UUID.randomUUID());
        ApplicationSnapshot snapshot = new ApplicationSnapshot(bare.getId(), ApplicationStatus.SAVED, ApplicationStatus.SAVED,
                Instant.parse("2026-02-01T00:00:00Z"), List.of());
        when(snapshotLoader.load(userId)).thenReturn(List.of(snapshot));
        when(applications.findAllByUserId(userId)).thenReturn(List.of(bare, application));

        service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, null, null));

        ArgumentCaptor<Report> report = ArgumentCaptor.forClass(Report.class);
        verify(csvRenderer).render(report.capture());
        assertThat(report.getValue().applications()).hasSize(1); // the application with no snapshot is left out
        assertThat(report.getValue().applications().get(0).companyName()).isEqualTo("Unknown company");
        assertThat(report.getValue().applications().get(0).workMode()).isNull();
        assertThat(report.getValue().applications().get(0).priority()).isNull();
    }

    @Test
    void createRejectsAProgressReportAsCsvAndAnInvertedDateRange() {
        assertThatThrownBy(() -> service.create(userId, new CreateReportExportRequest(ReportType.progress_report, ReportFormat.csv, null, null)))
                .isInstanceOf(InvalidReportRequestException.class);
        assertThatThrownBy(() -> service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 8, 1)))).isInstanceOf(InvalidReportRequestException.class);
        verify(storage, never()).store(any(), any());
    }

    @Test
    void anOpenEndedDateRangeIsAccepted() {
        service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, LocalDate.of(2026, 1, 1), null));
        service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, null, LocalDate.of(2026, 1, 1)));

        verify(storage, times(2)).store(any(UUID.class), any(FileUpload.class));
    }

    @Test
    void createFailsLoudlyForAUserWhoNoLongerExists() {
        when(users.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, null, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theUsersTimezoneFallsBackToUtcWhenMissingBlankOrInvalid() {
        for (String timezone : new String[] {null, "  ", "Not/AZone", "Europe/Paris"}) {
            user.setTimezone(timezone);
            org.mockito.Mockito.clearInvocations(csvRenderer);

            service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, null, null));

            ArgumentCaptor<Report> report = ArgumentCaptor.forClass(Report.class);
            verify(csvRenderer).render(report.capture());
            assertThat(report.getValue().zone().getId()).as("for %s", timezone)
                    .isEqualTo(timezone != null && timezone.equals("Europe/Paris") ? "Europe/Paris" : "Z");
        }
    }

    @Test
    void fileNamesDescribeTheTypeAndTheDateRange() {
        LocalDate day = LocalDate.of(2026, 5, 6);

        assertThat(ReportService.fileName(new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, null, null), day))
                .isEqualTo("cohort-applications-2026-05-06.csv");
        assertThat(ReportService.fileName(new CreateReportExportRequest(ReportType.analytics_summary, ReportFormat.csv, null,
                LocalDate.of(2026, 3, 1)), day)).isEqualTo("cohort-analytics-summary-start-to-2026-03-01.csv");
        assertThat(ReportService.fileName(new CreateReportExportRequest(ReportType.progress_report, ReportFormat.pdf,
                LocalDate.of(2026, 1, 1), null), day)).isEqualTo("cohort-progress-report-2026-01-01-to-2026-05-06.pdf");
    }

    // --- pruning ----------------------------------------------------------------------------------------------------

    @Test
    void exportsBeyondThePerUserLimitAreDeletedWithTheirFiles() {
        List<ReportExport> live = new ArrayList<>(List.of(export(Instant.now().plusSeconds(60)), export(Instant.now().plusSeconds(60)),
                export(Instant.now().plusSeconds(60))));
        when(exports.findAllByUserIdAndExpiresAtAfterOrderByGeneratedAtDesc(any(), any())).thenReturn(live);

        service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, null, null));

        verify(exports, times(1)).delete(live.get(2));
        verify(storage).delete("key");
    }

    @Test
    void aFailedFileDeletionDuringPruningDoesNotStopTheCleanup() {
        List<ReportExport> live = new ArrayList<>(List.of(export(Instant.now().plusSeconds(60)), export(Instant.now().plusSeconds(60)),
                export(Instant.now().plusSeconds(60))));
        when(exports.findAllByUserIdAndExpiresAtAfterOrderByGeneratedAtDesc(any(), any())).thenReturn(live);
        doThrow(new IllegalStateException("disk gone")).when(storage).delete("key");

        service.create(userId, new CreateReportExportRequest(ReportType.applications, ReportFormat.csv, null, null));

        verify(exports).delete(live.get(2));
    }

    // --- list / download / delete / expire -------------------------------------------------------------------------

    @Test
    void listReturnsTheLiveExports() {
        ReportExport live = export(Instant.now().plusSeconds(60));
        when(exports.findAllByUserIdAndExpiresAtAfterOrderByGeneratedAtDesc(any(), any())).thenReturn(List.of(live));

        assertThat(service.list(userId)).hasSize(1);
    }

    @Test
    void downloadReturnsTheFileUnlessItHasExpiredOrIsNotTheUsers() {
        ReportExport live = export(Instant.now().plus(1, ChronoUnit.DAYS));
        ReportExport expired = export(Instant.now().minus(1, ChronoUnit.DAYS));
        when(storage.load("key")).thenReturn(new byte[] {9});

        ReportService.DownloadableReport file = service.download(userId, live.getId());

        assertThat(file.fileName()).isEqualTo("name.csv");
        assertThat(file.content()).containsExactly(9);
        assertThatThrownBy(() -> service.download(userId, expired.getId())).isInstanceOf(ReportExportExpiredException.class);
        assertThatThrownBy(() -> service.download(userId, UUID.randomUUID())).isInstanceOf(ReportExportNotFoundException.class);
    }

    @Test
    void deleteRemovesTheRecordAndTheFile() {
        ReportExport export = export(Instant.now().plusSeconds(60));

        service.delete(userId, export.getId());

        verify(exports).delete(export);
        verify(storage).delete("key");
        assertThatThrownBy(() -> service.delete(userId, UUID.randomUUID())).isInstanceOf(ReportExportNotFoundException.class);
    }

    @Test
    void deleteExpiredRemovesEachExpiredExportAndCountsThem() {
        ReportExport first = export(Instant.now().minusSeconds(60));
        ReportExport second = export(Instant.now().minusSeconds(120));
        when(exports.findAllByExpiresAtLessThanEqual(any(Instant.class))).thenReturn(List.of(first, second));

        assertThat(service.deleteExpired(Instant.now())).isEqualTo(2);
        verify(exports).delete(first);
        verify(exports).delete(second);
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
