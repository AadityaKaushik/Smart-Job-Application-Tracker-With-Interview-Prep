package com.cohort.api.security.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.lang.reflect.Field;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** White-box tests for every branch of {@link OAuthProfileMapper}. */
class OAuthProfileMapperBranchTest {
    private static final String EMAILS_URL = "https://api.github.com/user/emails";

    private OAuthProfileMapper mapper;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() throws Exception {
        mapper = new OAuthProfileMapper();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        Field field = OAuthProfileMapper.class.getDeclaredField("restClient");
        field.setAccessible(true);
        field.set(mapper, builder.build());
    }

    private OAuth2User user(Map<String, Object> attributes, String nameAttribute) {
        return new DefaultOAuth2User(AuthorityUtils.NO_AUTHORITIES, attributes, nameAttribute);
    }

    @Test
    void mapRoutesToTheRightProviderAndRejectsUnknownOnes() {
        OAuth2User google = user(Map.of("sub", "g-1", "email", "a@example.com", "email_verified", true, "name", "A"), "sub");
        OAuth2User linkedin = user(Map.of("sub", "l-1", "email", "b@example.com", "email_verified", true), "sub");
        server.expect(requestTo(EMAILS_URL)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        OAuth2User github = user(Map.of("id", 42, "login", "octo"), "id");

        assertThat(mapper.map("google", google, "token").provider()).isEqualTo("google");
        assertThat(mapper.map("linkedin", linkedin, "token").provider()).isEqualTo("linkedin");
        assertThat(mapper.map("github", github, "token").provider()).isEqualTo("github");
        assertThatThrownBy(() -> mapper.map("myspace", google, "token"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("myspace");
    }

    @Test
    void theEmailVerifiedClaimIsAcceptedAsABooleanOrAStringAndRejectedOtherwise() {
        for (OAuthProfileMapperCase c : new OAuthProfileMapperCase[] {
                new OAuthProfileMapperCase(true, true), new OAuthProfileMapperCase("true", true),
                new OAuthProfileMapperCase("TRUE", true), new OAuthProfileMapperCase(false, false),
                new OAuthProfileMapperCase("no", false)}) {
            OAuth2User google = user(Map.of("sub", "1", "email", "a@example.com", "email_verified", c.claim()), "sub");
            OAuth2User linkedin = user(Map.of("sub", "1", "email", "a@example.com", "email_verified", c.claim()), "sub");
            assertThat(mapper.google(google).emailVerified()).as("google %s", c.claim()).isEqualTo(c.expected());
            assertThat(mapper.linkedin(linkedin).emailVerified()).as("linkedin %s", c.claim()).isEqualTo(c.expected());
        }
        OAuth2User noClaim = user(Map.of("sub", "1", "email", "a@example.com"), "sub");
        assertThat(mapper.google(noClaim).emailVerified()).isFalse();
        assertThat(mapper.linkedin(noClaim).emailVerified()).isFalse();
        assertThat(mapper.google(noClaim).displayName()).isNull();
    }

    private record OAuthProfileMapperCase(Object claim, boolean expected) {
    }

    @Test
    void githubUsesThePrimaryVerifiedEmailAndTheProfileName() {
        server.expect(requestTo(EMAILS_URL)).andExpect(header("Authorization", "Bearer gh-token"))
                .andRespond(withSuccess("""
                        [{"email": "old@example.com", "primary": false, "verified": true},
                         {"email": "unverified@example.com", "primary": true, "verified": false},
                         {"email": "main@example.com", "primary": true, "verified": true}]
                        """, MediaType.APPLICATION_JSON));

        OAuthProfile profile = mapper.github(user(Map.of("id", 7, "name", "Octo Cat", "login", "octo"), "id"), "gh-token");

        assertThat(profile.email()).isEqualTo("main@example.com");
        assertThat(profile.emailVerified()).isTrue();
        assertThat(profile.displayName()).isEqualTo("Octo Cat");
        assertThat(profile.subject()).isEqualTo("7");
    }

    @Test
    void githubWithoutAPrimaryVerifiedEmailIsNeverTrustedAndFallsBackToTheLoginName() {
        server.expect(requestTo(EMAILS_URL)).andRespond(withSuccess("""
                [{"email": "a@example.com", "primary": true, "verified": false}]
                """, MediaType.APPLICATION_JSON));

        OAuthProfile profile = mapper.github(user(Map.of("id", 7, "login", "octo", "email", "shown@example.com"), "id"), "t");

        assertThat(profile.emailVerified()).isFalse();
        assertThat(profile.email()).isEqualTo("shown@example.com");
        assertThat(profile.displayName()).isEqualTo("octo");
    }

    @Test
    void aFailedOrEmptyEmailLookupIsTreatedAsNoVerifiedEmail() {
        server.expect(requestTo(EMAILS_URL)).andRespond(withServerError());
        assertThat(mapper.github(user(Map.of("id", 1, "login", "a"), "id"), "t").emailVerified()).isFalse();

        server.reset();
        server.expect(requestTo(EMAILS_URL)).andRespond(withSuccess("null", MediaType.APPLICATION_JSON));
        assertThat(mapper.github(user(Map.of("id", 1, "login", "a"), "id"), "t").emailVerified()).isFalse();
    }
}
