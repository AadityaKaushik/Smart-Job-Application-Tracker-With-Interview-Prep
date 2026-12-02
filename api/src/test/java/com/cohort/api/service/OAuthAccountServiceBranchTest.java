package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.OAuthIdentity;
import com.cohort.api.entity.User;
import com.cohort.api.exception.OAuthLinkRefusedException;
import com.cohort.api.repository.OAuthIdentityRepository;
import com.cohort.api.repository.UserRepository;
import com.cohort.api.security.oauth.OAuthProfile;
import java.lang.reflect.Field;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

/** White-box tests for every branch of {@link OAuthAccountService}. */
class OAuthAccountServiceBranchTest {
    private UserRepository users;
    private OAuthIdentityRepository identities;
    private OAuthAccountService service;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        identities = mock(OAuthIdentityRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(any())).thenReturn("random-hash");
        when(users.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            set(saved, "id", UUID.randomUUID());
            return saved;
        });
        when(identities.findByProviderAndSubject(any(), any())).thenReturn(Optional.empty());
        service = new OAuthAccountService(users, identities, encoder);
    }

    @Test
    void aKnownIdentitySignsInTheLinkedUser() {
        User user = new User("a@example.com", "hash", "A");
        UUID userId = UUID.randomUUID();
        OAuthIdentity identity = new OAuthIdentity(userId, "google", "g-1", "a@example.com");
        when(identities.findByProviderAndSubject("google", "g-1")).thenReturn(Optional.of(identity));
        when(users.findById(userId)).thenReturn(Optional.of(user));

        assertThat(service.resolveUser(new OAuthProfile("google", "g-1", "a@example.com", true, "A"))).isSameAs(user);
        assertThat(identity.getEmail()).isEqualTo("a@example.com");
        assertThat(identity.getProvider()).isEqualTo("google");
        assertThat(identity.getSubject()).isEqualTo("g-1");
    }

    @Test
    void anIdentityPointingAtAMissingUserFailsLoudly() {
        OAuthIdentity identity = new OAuthIdentity(UUID.randomUUID(), "google", "g-1", null);
        when(identities.findByProviderAndSubject("google", "g-1")).thenReturn(Optional.of(identity));
        when(users.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolveUser(new OAuthProfile("google", "g-1", "a@example.com", true, "A")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aProfileWithoutAnEmailIsRefused() {
        for (String email : new String[] {null, "", "  "}) {
            assertThatThrownBy(() -> service.resolveUser(new OAuthProfile("github", "9", email, false, "X")))
                    .isInstanceOfSatisfying(OAuthLinkRefusedException.class,
                            e -> assertThat(e.getReason()).isEqualTo(OAuthLinkRefusedException.Reason.MISSING_EMAIL));
        }
    }

    @Test
    void anUnverifiedEmailNeverLinksToAnExistingAccount() {
        when(users.findByEmail("owner@example.com")).thenReturn(Optional.of(new User("owner@example.com", "hash", "Owner")));

        assertThatThrownBy(() -> service.resolveUser(new OAuthProfile("github", "9", "owner@example.com", false, "X")))
                .isInstanceOfSatisfying(OAuthLinkRefusedException.class,
                        e -> assertThat(e.getReason()).isEqualTo(OAuthLinkRefusedException.Reason.UNVERIFIED_EMAIL));
        verify(identities, never()).save(any());
    }

    @Test
    void aVerifiedEmailLinksTheExistingAccountAndConfirmsItsAddress() {
        User unconfirmed = new User("owner@example.com", "hash", "Owner");
        set(unconfirmed, "id", UUID.randomUUID());
        User confirmed = new User("done@example.com", "hash", "Done");
        set(confirmed, "id", UUID.randomUUID());
        confirmed.markEmailVerified();
        when(users.findByEmail("owner@example.com")).thenReturn(Optional.of(unconfirmed));
        when(users.findByEmail("done@example.com")).thenReturn(Optional.of(confirmed));

        service.resolveUser(new OAuthProfile("google", "1", "owner@example.com", true, "Owner"));
        service.resolveUser(new OAuthProfile("google", "2", "done@example.com", true, "Done"));

        assertThat(unconfirmed.isEmailVerified()).isTrue();
        verify(users).save(unconfirmed);
        verify(users, never()).save(confirmed);
        verify(identities, org.mockito.Mockito.times(2)).save(any(OAuthIdentity.class));
    }

    @Test
    void aNewAccountIsCreatedAndVerifiedOnlyWhenTheProviderVouchesForTheEmail() {
        User verified = service.resolveUser(new OAuthProfile("google", "1", "new@example.com", true, "New Person"));
        User unverified = service.resolveUser(new OAuthProfile("github", "2", "other@example.com", false, "Other"));

        assertThat(verified.isEmailVerified()).isTrue();
        assertThat(verified.getDisplayName()).isEqualTo("New Person");
        assertThat(unverified.isEmailVerified()).isFalse();
        ArgumentCaptor<OAuthIdentity> linked = ArgumentCaptor.forClass(OAuthIdentity.class);
        verify(identities, org.mockito.Mockito.times(2)).save(linked.capture());
        assertThat(linked.getAllValues()).extracting(OAuthIdentity::getProvider).containsExactly("google", "github");
    }

    @Test
    void aMissingOrBlankProviderNameFallsBackToTheEmailPrefix() {
        assertThat(service.resolveUser(new OAuthProfile("google", "1", "first.last@example.com", true, null)).getDisplayName())
                .isEqualTo("first.last");
        assertThat(service.resolveUser(new OAuthProfile("google", "2", "blank@example.com", true, "  ")).getDisplayName())
                .isEqualTo("blank");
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
