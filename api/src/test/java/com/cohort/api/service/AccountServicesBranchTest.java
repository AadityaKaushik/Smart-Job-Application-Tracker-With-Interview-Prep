package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.DeleteAccountRequest;
import com.cohort.api.dto.SampleDataResponse;
import com.cohort.api.dto.UpdateProfileRequest;
import com.cohort.api.entity.AuthToken;
import com.cohort.api.entity.Resume;
import com.cohort.api.entity.User;
import com.cohort.api.exception.InvalidAuthTokenException;
import com.cohort.api.repository.AuthTokenRepository;
import com.cohort.api.repository.RefreshTokenRepository;
import com.cohort.api.repository.ReportExportRepository;
import com.cohort.api.repository.ResumeRepository;
import com.cohort.api.repository.SampleDataRepository;
import com.cohort.api.repository.UserRepository;
import com.cohort.api.security.LoginRateLimiter;
import com.cohort.api.security.PasswordPolicyValidator;
import com.cohort.api.service.account.AccountService;
import com.cohort.api.service.account.DataExportService;
import com.cohort.api.service.fl.FlExportClient;
import com.cohort.api.service.mail.SmtpMailSender;
import com.cohort.api.service.resume.storage.FileStorageStrategy;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Branches of the account-related services that the end-to-end tests do not reach. */
class AccountServicesBranchTest {
    private final UUID userId = UUID.randomUUID();
    private UserRepository users;
    private User user;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        user = new User("a@example.com", "hash", "A");
        set(user, "id", userId);
        when(users.findById(userId)).thenReturn(Optional.of(user));
    }

    // --- profile --------------------------------------------------------------------------------------------------

    private UserService userService() {
        return new UserService(users, mock(RefreshTokenRepository.class), mock(PasswordEncoder.class), mock(PasswordPolicyValidator.class),
                mock(AccountRecoveryService.class));
    }

    @Test
    void theProfileTakesATargetDateAndGraduationYear() {
        UserService service = userService();

        service.updateProfile(userId, new UpdateProfileRequest(null, null, null, (short) 2027, LocalDate.of(2026, 12, 1), null));

        assertThat(user.getGraduationYear()).isEqualTo((short) 2027);
        assertThat(user.getTargetDate()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void aSameAddressEmailInADifferentCaseIsNotAChange() {
        UserService service = userService();

        service.updateProfile(userId, new UpdateProfileRequest("A@EXAMPLE.COM", null, null, null, null, null));

        verify(users, never()).existsByEmail(anyString());
    }

    @Test
    void aVanishedUserFailsLoudly() {
        UserService service = userService();
        when(users.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProfile(userId)).isInstanceOf(IllegalStateException.class);
    }

    // --- deleting an account --------------------------------------------------------------------------------------

    @Test
    void cleanupFailuresAfterDeletionAreLoggedNotThrown() {
        ResumeRepository resumes = mock(ResumeRepository.class);
        ReportExportRepository reports = mock(ReportExportRepository.class);
        FileStorageStrategy resumeStorage = mock(FileStorageStrategy.class);
        FileStorageStrategy reportStorage = mock(FileStorageStrategy.class);
        FlExportClient flClient = mock(FlExportClient.class);
        AccountService service = new AccountService(users, resumes, reports, resumeStorage, reportStorage, flClient);
        Resume withFile = new Resume(userId, "CV");
        withFile.applyStoredFile("key", "cv.pdf", "application/pdf", 3L);
        when(resumes.findAllByUserId(userId)).thenReturn(List.of(withFile));
        when(reports.findAllByUserId(userId)).thenReturn(List.of());
        doThrow(new IllegalStateException("disk")).when(resumeStorage).delete("key");
        doThrow(new IllegalStateException("fl down")).when(flClient).delete(userId);

        service.deleteAccount(userId, new DeleteAccountRequest("DELETE"));

        verify(users).delete(user);
    }

    @Test
    void deletingAVanishedUserFailsLoudly() {
        AccountService service = new AccountService(users, mock(ResumeRepository.class), mock(ReportExportRepository.class),
                mock(FileStorageStrategy.class), mock(FileStorageStrategy.class), mock(FlExportClient.class));
        when(users.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deleteAccount(userId, new DeleteAccountRequest("DELETE"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void exportingAVanishedUserFailsLoudly() {
        DataExportService service = new DataExportService(users, mock(ResumeRepository.class),
                mock(com.cohort.api.repository.UserDataExportRepository.class), mock(FileStorageStrategy.class));
        when(users.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.export(userId)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theSampleDataStatusReadsTheCounts() {
        SampleDataRepository repository = mock(SampleDataRepository.class);
        SampleDataResponse counts = new SampleDataResponse(true, 5, 2, 2);
        when(repository.counts(userId)).thenReturn(counts);

        assertThat(new SampleDataService(repository).status(userId)).isSameAs(counts);
    }

    // --- sending mail ---------------------------------------------------------------------------------------------

    @Test
    void theSmtpSenderNeedsAFromAddress() {
        JavaMailSender mailSender = mock(JavaMailSender.class);

        assertThatThrownBy(() -> new SmtpMailSender(mailSender, null, "Cohort")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SmtpMailSender(mailSender, "  ", "Cohort")).isInstanceOf(IllegalStateException.class);
        assertThat(new SmtpMailSender(mailSender, "sender@example.com", "Cohort")).isNotNull();
    }

    // --- email codes ----------------------------------------------------------------------------------------------

    private AccountRecoveryService recovery(AuthTokenRepository tokens, ApplicationEventPublisher publisher, long cooldownSeconds) {
        return new AccountRecoveryService(users, tokens, mock(RefreshTokenRepository.class), mock(PasswordEncoder.class),
                mock(PasswordPolicyValidator.class), mock(LoginRateLimiter.class), publisher, 10, 5, cooldownSeconds);
    }

    @Test
    void aVerifiedAccountIsNotSentAnotherVerificationCode() {
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        user.markEmailVerified();
        when(users.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        recovery(tokens, publisher, 60).requestVerification("a@example.com");

        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void aNewCodeIsHeldBackDuringTheCooldownButNotWhenTheLastOneIsOldOrHasNoTime() {
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        AccountRecoveryService service = recovery(tokens, publisher, 60);
        AuthToken recent = new AuthToken(user, AuthToken.Purpose.email_verification, "salt$hash", Instant.now().plusSeconds(60));
        set(recent, "createdAt", Instant.now());
        AuthToken old = new AuthToken(user, AuthToken.Purpose.email_verification, "salt$hash", Instant.now().plusSeconds(60));
        set(old, "createdAt", Instant.now().minusSeconds(600));
        AuthToken undated = new AuthToken(user, AuthToken.Purpose.email_verification, "salt$hash", Instant.now().plusSeconds(60));

        when(tokens.findFirstByUser_IdAndPurposeOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.of(recent));
        service.sendVerification(user);
        verify(publisher, never()).publishEvent(any(Object.class));

        when(tokens.findFirstByUser_IdAndPurposeOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.of(old));
        service.sendVerification(user);
        when(tokens.findFirstByUser_IdAndPurposeOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.of(undated));
        service.sendVerification(user);
        verify(publisher, org.mockito.Mockito.times(2)).publishEvent(any(Object.class));
    }

    @Test
    void aMalformedCodeOrStoredHashNeverMatches() {
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        AccountRecoveryService service = recovery(tokens, mock(ApplicationEventPublisher.class), 60);
        when(users.findByEmail("a@example.com")).thenReturn(Optional.of(user));
        AuthToken noSeparator = new AuthToken(user, AuthToken.Purpose.email_verification, "nodollarsign", Instant.now().plusSeconds(60));
        when(tokens.findFirstByUser_IdAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.of(noSeparator));

        assertThatThrownBy(() -> service.confirmVerification("a@example.com", null)).isInstanceOf(InvalidAuthTokenException.class);
        assertThatThrownBy(() -> service.confirmVerification("a@example.com", "12ab56")).isInstanceOf(InvalidAuthTokenException.class);
        assertThatThrownBy(() -> service.confirmVerification("a@example.com", "123456")).isInstanceOf(InvalidAuthTokenException.class);
    }

    @Test
    void aMissingHashAlgorithmFailsLoudlyWhenACodeIsIssued() {
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        AccountRecoveryService service = recovery(tokens, mock(ApplicationEventPublisher.class), 0);
        when(tokens.findFirstByUser_IdAndPurposeOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.empty());

        try (MockedStatic<MessageDigest> digest = mockStatic(MessageDigest.class)) {
            digest.when(() -> MessageDigest.getInstance("SHA-256")).thenThrow(new NoSuchAlgorithmException("gone"));

            assertThatThrownBy(() -> service.sendVerification(user)).isInstanceOf(IllegalStateException.class);
        }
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
