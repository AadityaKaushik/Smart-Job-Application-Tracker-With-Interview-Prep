package com.cohort.api.security.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cohort.api.security.oauth.OAuthProviderProperties.Credentials;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;

/** White-box tests for {@link OAuthConfig} and its provider resolver. */
class OAuthConfigBranchTest {
    private final ConfiguredClientRegistrations registrations = new ConfiguredClientRegistrations(
            new OAuthProviderProperties(new Credentials("g-id", "g-secret"), new Credentials("", ""), null));
    private final OAuthConfig.KnownProvidersOnlyResolver resolver = new OAuthConfig.KnownProvidersOnlyResolver(registrations);

    private HttpServletRequest requestFor(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        return request;
    }

    @Test
    void theBeansAreBuiltFromTheConfiguredProviders() {
        OAuthConfig config = new OAuthConfig();

        ConfiguredClientRegistrations built = config.clientRegistrationRepository(
                new OAuthProviderProperties(new Credentials("g", "s"), null, null));
        OAuth2AuthorizedClientService clients = config.authorizedClientService(built);

        assertThat(built.providerIds()).containsExactly("google");
        assertThat(clients).isNotNull();
    }

    @Test
    void aConfiguredProviderStartsTheAuthorizationFlow() {
        assertThat(resolver.resolve(requestFor("/oauth2/authorization/google"))).isNotNull();
        assertThat(resolver.resolve(requestFor("/oauth2/authorization/google"), "google")).isNotNull();
    }

    @Test
    void anUnknownProviderOrAForeignPathNeverStartsAFlow() {
        assertThat(resolver.resolve(requestFor("/oauth2/authorization/github"))).isNull();
        assertThat(resolver.resolve(requestFor("/oauth2/authorization/github"), "github")).isNull();
        assertThat(resolver.resolve(requestFor("/somewhere/else"))).isNull();
    }
}
