package com.cohort.api.security.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cohort.api.security.oauth.OAuthProviderProperties.Credentials;
import org.junit.jupiter.api.Test;

class OAuthProviderPropertiesTest {

    @Test
    void aProviderIsConfiguredOnlyWithBothAnIdAndASecret() {
        assertThat(new Credentials("id", "secret").isConfigured()).isTrue();
        assertThat(new Credentials(null, "secret").isConfigured()).isFalse();
        assertThat(new Credentials(" ", "secret").isConfigured()).isFalse();
        assertThat(new Credentials("id", null).isConfigured()).isFalse();
        assertThat(new Credentials("id", " ").isConfigured()).isFalse();
    }

    @Test
    void missingProvidersDefaultToEmptyCredentials() {
        OAuthProviderProperties properties = new OAuthProviderProperties(null, null, null);

        assertThat(properties.google().isConfigured()).isFalse();
        assertThat(properties.github().isConfigured()).isFalse();
        assertThat(properties.linkedin().isConfigured()).isFalse();
    }
}
