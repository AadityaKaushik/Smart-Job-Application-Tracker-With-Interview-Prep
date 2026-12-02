package com.cohort.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ApplicationImportResponse;
import com.cohort.api.dto.SampleDataResponse;
import com.cohort.api.dto.TextCheckRequest;
import com.cohort.api.dto.TextCheckResponse;
import com.cohort.api.exception.FileStorageException;
import com.cohort.api.exception.InvalidImportException;
import com.cohort.api.service.analytics.AnalyticsService;
import com.cohort.api.service.PreparationService;
import com.cohort.api.service.ResumeService;
import com.cohort.api.service.SampleDataService;
import com.cohort.api.service.application.imports.ApplicationImportService;
import com.cohort.api.service.fl.FlDemoService;
import com.cohort.api.service.fl.FlFeatureExportJob;
import com.cohort.api.service.fl.PrivacyLedgerService;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.multipart.MultipartFile;

/** The controller code that is not just a pass-through: input defaults, content-type fallbacks and read failures. */
class ControllersBranchTest {
    private final UUID userId = UUID.randomUUID();
    private final Jwt jwt = Jwt.withTokenValue("token").header("alg", "none").subject(userId.toString()).issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60)).build();

    @Test
    void theSampleDataAndQuestionEndpointsPassTheCallerThrough() {
        SampleDataService sample = mock(SampleDataService.class);
        SampleDataResponse counts = new SampleDataResponse(false, 0, 0, 0);
        when(sample.status(userId)).thenReturn(counts);
        PreparationService preparation = mock(PreparationService.class);
        UUID question = UUID.randomUUID();

        assertThat(new SampleDataController(sample).status(jwt)).isSameAs(counts);
        new QuestionController(preparation).get(jwt, question);

        verify(preparation).getVisibleQuestion(userId, question);
    }

    @Test
    void theTimelineDefaultsToTheLastTwelveWeeks() {
        AnalyticsService analytics = mock(AnalyticsService.class);
        AnalyticsController controller = new AnalyticsController(analytics);
        LocalDate to = LocalDate.of(2026, 6, 1);

        controller.timeline(jwt, LocalDate.of(2026, 1, 1), to);
        verify(analytics).timeline(userId, LocalDate.of(2026, 1, 1), to);

        controller.timeline(jwt, null, to);
        verify(analytics).timeline(userId, to.minusWeeks(12), to);

        controller.timeline(jwt, null, null);
        verify(analytics).timeline(userId, LocalDate.now().minusWeeks(12), LocalDate.now());
    }

    @Test
    void emptyTextIsAlwaysAcceptedByTheValidationEndpoint() {
        ValidationController controller = new ValidationController();

        TextCheckResponse empty = controller.checkText(new TextCheckRequest("", TextCheckRequest.Kind.EXPERIENCE));
        TextCheckResponse general = controller.checkText(new TextCheckRequest("The panel asked about graphs and caching.", TextCheckRequest.Kind.GENERAL));

        assertThat(empty.valid()).isTrue();
        assertThat(empty.errors()).isEmpty();
        assertThat(general.valid()).isTrue();
        assertThat(new TextCheckRequest("x", null).experience()).isTrue();
        assertThat(new TextCheckRequest("x", TextCheckRequest.Kind.GENERAL).experience()).isFalse();
    }

    @Test
    void anUnreadableUploadIsReportedByBothUploadEndpoints() throws Exception {
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.getBytes()).thenThrow(new IOException("cut off"));

        assertThatThrownBy(() -> new ResumeController(mock(ResumeService.class)).uploadFile(jwt, UUID.randomUUID(), broken))
                .isInstanceOf(FileStorageException.class);
        assertThatThrownBy(() -> new ApplicationImportController(mock(ApplicationImportService.class)).importCsv(jwt, broken, false))
                .isInstanceOf(InvalidImportException.class);
    }

    @Test
    void aGoodUploadIsImported() throws Exception {
        MultipartFile file = mock(MultipartFile.class);
        when(file.getBytes()).thenReturn(new byte[] {1});
        ApplicationImportService service = mock(ApplicationImportService.class);
        ApplicationImportResponse response = mock(ApplicationImportResponse.class);
        when(service.importCsv(userId, new byte[] {1}, true)).thenReturn(response);

        assertThat(new ApplicationImportController(service).importCsv(jwt, file, true)).isSameAs(response);
    }

    @Test
    void aDownloadedResumeFallsBackToAGenericTypeAndName() {
        ResumeService resumes = mock(ResumeService.class);
        ResumeController controller = new ResumeController(resumes);
        UUID id = UUID.randomUUID();

        when(resumes.downloadFile(userId, id)).thenReturn(new ResumeService.DownloadableFile(new byte[] {1}, "cv.pdf", "application/pdf"));
        ResponseEntity<byte[]> normal = controller.downloadFile(jwt, id);
        assertThat(normal.getHeaders().getContentType().toString()).isEqualTo("application/pdf");
        assertThat(normal.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("cv.pdf");

        when(resumes.downloadFile(userId, id)).thenReturn(new ResumeService.DownloadableFile(new byte[] {1}, null, null));
        ResponseEntity<byte[]> bare = controller.downloadFile(jwt, id);
        assertThat(bare.getHeaders().getContentType().toString()).isEqualTo("application/octet-stream");
        assertThat(bare.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("resume");

        when(resumes.downloadFile(userId, id)).thenReturn(new ResumeService.DownloadableFile(new byte[] {1}, "x", "not a media type"));
        assertThat(controller.downloadFile(jwt, id).getHeaders().getContentType().toString()).isEqualTo("application/octet-stream");
    }

    @Test
    void theDemoSeedDefaultsToSevenWhenNoneIsGiven() {
        FlDemoService demo = mock(FlDemoService.class);
        DevFlRoundController controller = new DevFlRoundController(mock(FlFeatureExportJob.class), mock(PrivacyLedgerService.class), demo);

        controller.setSyntheticClients(new DevFlRoundController.SyntheticClientsRequest(20, null));
        controller.setSyntheticClients(new DevFlRoundController.SyntheticClientsRequest(20, 99));

        verify(demo).setSyntheticClients(20, 7);
        verify(demo).setSyntheticClients(20, 99);
    }
}
