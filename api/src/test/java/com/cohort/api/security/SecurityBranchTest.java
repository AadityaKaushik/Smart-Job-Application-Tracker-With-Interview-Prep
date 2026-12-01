package com.cohort.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.RefreshToken;
import com.cohort.api.entity.User;
import com.cohort.api.exception.InvalidRefreshTokenException;
import com.cohort.api.exception.RateLimitExceededException;
import com.cohort.api.exception.WeakPasswordException;
import com.cohort.api.repository.RefreshTokenRepository;
import com.cohort.api.service.TokenService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/** Branch coverage for the login limiter, the password blocklist loader and the refresh-token rules. */
class SecurityBranchTest {

    // --- login rate limiter ---------------------------------------------------------------------------------------

    @Test
    void tooManyRecentFailuresBlockFurtherAttempts() {
        LoginRateLimiter limiter = new LoginRateLimiter(2, 15);

        limiter.checkAllowed("Jane@Example.com");
        limiter.recordFailure("jane@example.com");
        limiter.recordFailure("JANE@example.com");

        assertThatThrownBy(() -> limiter.checkAllowed("jane@example.com")).isInstanceOf(RateLimitExceededException.class);
        limiter.recordSuccess("jane@example.com");
        limiter.checkAllowed("jane@example.com");
    }

    @Test
    void failuresOlderThanTheWindowAreForgotten() throws Exception {
        LoginRateLimiter limiter = new LoginRateLimiter(1, 0); // a zero-minute window: every failure is already stale

        limiter.recordFailure("a@example.com");
        Thread.sleep(5);

        limiter.checkAllowed("a@example.com");
        limiter.recordFailure("a@example.com");
        Thread.sleep(5);
        limiter.checkAllowed("a@example.com");
    }

    // --- password blocklist ---------------------------------------------------------------------------------------

    @Test
    void theBlocklistIgnoresBlankLinesAndComments() {
        String list = "# a comment\n\n   \nPassword123456\n";
        try (MockedConstruction<ClassPathResource> resource = mockConstruction(ClassPathResource.class, (mock, context) ->
                when(mock.getInputStream()).thenReturn(new ByteArrayInputStream(list.getBytes(StandardCharsets.UTF_8))))) {
            PasswordPolicyValidator validator = new PasswordPolicyValidator();
            validator.loadBlocklist();

            assertThatThrownBy(() -> validator.validate("password123456")).isInstanceOf(WeakPasswordException.class);
            validator.validate("a-genuinely-fine-passphrase");
        }
    }

    @Test
    void anUnreadableBlocklistStopsStartup() {
        try (MockedConstruction<ClassPathResource> resource = mockConstruction(ClassPathResource.class, (mock, context) ->
                when(mock.getInputStream()).thenThrow(new IOException("gone")))) {
            PasswordPolicyValidator validator = new PasswordPolicyValidator();

            assertThatThrownBy(validator::loadBlocklist).isInstanceOf(IllegalStateException.class).hasMessageContaining("common-passwords");
        }
    }

    // --- refresh tokens -------------------------------------------------------------------------------------------

    private TokenService tokens(RefreshTokenRepository repository, JwtEncoder encoder) {
        return new TokenService(encoder, repository, 15, 7);
    }

    @Test
    void aRefreshTokenWorksOnceAndOnlyBeforeItExpires() {
        RefreshTokenRepository repository = mock(RefreshTokenRepository.class);
        TokenService service = tokens(repository, mock(JwtEncoder.class));
        User user = new User("a@example.com", "hash", "A");
        RefreshToken valid = new RefreshToken(user, "h", Instant.now().plusSeconds(3600));
        RefreshToken expired = new RefreshToken(user, "h", Instant.now().minusSeconds(60));
        RefreshToken revoked = new RefreshToken(user, "h", Instant.now().plusSeconds(3600));
        revoked.revoke();
        when(repository.findByTokenHash(any())).thenReturn(Optional.of(valid), Optional.of(expired), Optional.of(revoked), Optional.empty());

        assertThat(service.consumeRefreshToken("raw")).isSameAs(valid);
        assertThat(valid.isRevoked()).isTrue();
        assertThatThrownBy(() -> service.consumeRefreshToken("raw")).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.consumeRefreshToken("raw")).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.consumeRefreshToken("raw")).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void aMissingHashAlgorithmFailsLoudly() {
        TokenService service = tokens(mock(RefreshTokenRepository.class), mock(JwtEncoder.class));

        try (MockedStatic<MessageDigest> digest = mockStatic(MessageDigest.class)) {
            digest.when(() -> MessageDigest.getInstance("SHA-256")).thenThrow(new NoSuchAlgorithmException("gone"));

            assertThatThrownBy(() -> service.consumeRefreshToken("raw")).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void anAccessTokenIsSignedWithTheUsersIdentity() {
        JwtEncoder encoder = mock(JwtEncoder.class);
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("signed");
        when(encoder.encode(any(JwtEncoderParameters.class))).thenReturn(jwt);
        User user = new User("a@example.com", "hash", "A");
        try {
            var id = User.class.getDeclaredField("id");
            id.setAccessible(true);
            id.set(user, java.util.UUID.randomUUID());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }

        assertThat(tokens(mock(RefreshTokenRepository.class), encoder).issueAccessToken(user)).isEqualTo("signed");
    }
}
