package com.cohort.api.service.mail;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.cohort.api.exception.MailDeliveryException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class BrevoMailSenderTest {

    private RestClient.Builder builder;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        // The same snake_case JSON setting as the app, to prove Brevo's camelCase field names survive it.
        ObjectMapper snakeCase = new ObjectMapper().setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
        builder = RestClient.builder().messageConverters(converters -> {
            converters.removeIf(MappingJackson2HttpMessageConverter.class::isInstance);
            converters.add(new MappingJackson2HttpMessageConverter(snakeCase));
        });
        server = MockRestServiceServer.bindTo(builder).build();
    }

    @Test
    void postsThePlainTextMessageToBrevoWithTheApiKey() {
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "test-key"))
                .andExpect(content().json("""
                        {"sender": {"name": "Cohort", "email": "cohort.sender@gmail.com"},
                         "to": [{"email": "someone@example.com"}],
                         "subject": "Your Cohort password reset code",
                         "textContent": "Your code is 123456"}""", true))
                .andRespond(withSuccess("{\"messageId\":\"<1@smtp-relay.mailin.fr>\"}", MediaType.APPLICATION_JSON));

        new BrevoMailSender(builder, "test-key", "cohort.sender@gmail.com", "Cohort")
                .send("someone@example.com", "Your Cohort password reset code", "Your code is 123456");

        server.verify();
    }

    @Test
    void aRejectedSendBecomesAMailDeliveryError() {
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        BrevoMailSender sender = new BrevoMailSender(builder, "test-key", "cohort.sender@gmail.com", "Cohort");

        assertThatThrownBy(() -> sender.send("someone@example.com", "Subject", "Body"))
                .isInstanceOf(MailDeliveryException.class);
    }

    @Test
    void refusesToStartWithoutAnApiKeyOrASender() {
        assertThatThrownBy(() -> new BrevoMailSender(builder, "", "cohort.sender@gmail.com", "Cohort"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BREVO_API_KEY");
        assertThatThrownBy(() -> new BrevoMailSender(builder, null, "cohort.sender@gmail.com", "Cohort"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new BrevoMailSender(builder, "test-key", " ", "Cohort"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_FROM");
        assertThatThrownBy(() -> new BrevoMailSender(builder, "test-key", null, "Cohort"))
                .isInstanceOf(IllegalStateException.class);
    }
}
