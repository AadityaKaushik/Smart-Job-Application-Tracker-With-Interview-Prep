package com.cohort.api.security.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.User;
import com.cohort.api.exception.OAuthLinkRefusedException;
import com.cohort.api.service.OAuthAccountService;
import com.cohort.api.service.TokenService;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import java.util.Map;

/** White-box tests for every branch of {@link OAuthLoginHandlers}. */
class OAuthLoginHandlersBranchTest {
    private OAuthProfileMapper mapper;
    private OAuthAccountService accounts;
    private TokenService tokens;
    private OAuth2AuthorizedClientService clients;
    private OAuthLoginHandlers handlers;
    private OAuth2AuthenticationToken authentication;

    @BeforeEach
    void setUp() {
        mapper = mock(OAuthProfileMapper.class);
        accounts = mock(OAuthAccountService.class);
        tokens = mock(TokenService.class);
        clients = mock(OAuth2AuthorizedClientService.class);
        handlers = new OAuthLoginHandlers(mapper, accounts, tokens, clients, "http://localhost:5173");
        authentication = new OAuth2AuthenticationToken(
                new DefaultOAuth2User(AuthorityUtils.NO_AUTHORITIES, Map.of("sub", "1"), "sub"),
                AuthorityUtils.NO_AUTHORITIES, "google");
    }

    private OAuth2AuthorizedClient clientWithToken(String token) {
        OAuth2AuthorizedClient client = mock(OAuth2AuthorizedClient.class);
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, token, Instant.now(),
                Instant.now().plusSeconds(60));
        when(client.getAccessToken()).thenReturn(accessToken);
        return client;
    }

    @Test
    void aSuccessfulSignInRedirectsToTheAppWithOurOwnTokensInTheFragment() throws Exception {
        OAuth2AuthorizedClient client = clientWithToken("provider-token");
        when(clients.loadAuthorizedClient(eq("google"), anyString())).thenReturn(client);
        OAuthProfile profile = new OAuthProfile("google", "1", "a@example.com", true, "A");
        when(mapper.map(eq("google"), any(), eq("provider-token"))).thenReturn(profile);
        User user = new User("a@example.com", "hash", "A");
        when(accounts.resolveUser(profile)).thenReturn(user);
        when(tokens.issueAccessToken(user)).thenReturn("access value");
        when(tokens.issueRefreshToken(user)).thenReturn("refresh/value");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.onAuthenticationSuccess(new MockHttpServletRequest(), response, authentication);

        assertThat(response.getRedirectedUrl())
                .isEqualTo("http://localhost:5173/oauth/callback#access_token=access+value&refresh_token=refresh%2Fvalue");
        verify(clients).removeAuthorizedClient(eq("google"), anyString());
    }

    @Test
    void aMissingAuthorizedClientStillSignsInWithAnEmptyProviderToken() throws Exception {
        when(clients.loadAuthorizedClient(eq("google"), anyString())).thenReturn(null);
        OAuthProfile profile = new OAuthProfile("google", "1", "a@example.com", true, "A");
        when(mapper.map(eq("google"), any(), eq(""))).thenReturn(profile);
        User user = new User("a@example.com", "hash", "A");
        when(accounts.resolveUser(profile)).thenReturn(user);
        when(tokens.issueAccessToken(user)).thenReturn("a");
        when(tokens.issueRefreshToken(user)).thenReturn("r");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.onAuthenticationSuccess(new MockHttpServletRequest(), response, authentication);

        assertThat(response.getRedirectedUrl()).contains("/oauth/callback#access_token=a");
    }

    @Test
    void aRefusedLinkSendsTheUserBackToLoginWithTheReason() throws Exception {
        OAuth2AuthorizedClient client = clientWithToken("t");
        when(clients.loadAuthorizedClient(eq("google"), anyString())).thenReturn(client);
        OAuthProfile profile = new OAuthProfile("google", "1", "a@example.com", false, "A");
        when(mapper.map(any(), any(), anyString())).thenReturn(profile);
        when(accounts.resolveUser(profile)).thenThrow(new OAuthLinkRefusedException(OAuthLinkRefusedException.Reason.UNVERIFIED_EMAIL));
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.onAuthenticationSuccess(new MockHttpServletRequest(), response, authentication);

        assertThat(response.getRedirectedUrl()).isEqualTo("http://localhost:5173/login?oauth_error=unverified_email");
        verify(clients).removeAuthorizedClient(eq("google"), anyString());
    }

    @Test
    void aFailedSignInSendsTheUserBackToLogin() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.onAuthenticationFailure(new MockHttpServletRequest(), response, new BadCredentialsException("no"));

        assertThat(response.getRedirectedUrl()).isEqualTo("http://localhost:5173/login?oauth_error=failed");
    }
}
