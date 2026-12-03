package com.cohort.api.service.mail;

import com.cohort.api.exception.MailDeliveryException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Sends email through Brevo's HTTPS API instead of SMTP, for hosts such as Render's free plan that block the
 * SMTP ports. The from address has to be a sender verified in the Brevo account.
 */
@Component
@ConditionalOnProperty(name = "app.mail.sender", havingValue = "brevo")
public class BrevoMailSender implements MailSender {

    private final RestClient restClient;
    private final String fromAddress;
    private final String fromName;

    public BrevoMailSender(RestClient.Builder builder,
                           @Value("${app.mail.brevo-api-key}") String apiKey,
                           @Value("${app.mail.from-address}") String fromAddress,
                           @Value("${app.mail.from-name}") String fromName) {
        if (apiKey == null || apiKey.isBlank() || fromAddress == null || fromAddress.isBlank()) {
            throw new IllegalStateException("APP_MAIL_SENDER=brevo needs BREVO_API_KEY and MAIL_FROM");
        }
        this.restClient = builder.baseUrl("https://api.brevo.com").defaultHeader("api-key", apiKey).build();
        this.fromAddress = fromAddress;
        this.fromName = fromName;
    }

    @Override
    public void send(String to, String subject, String body) {
        // Plain maps, so the app's snake_case JSON setting does not rename Brevo's camelCase fields.
        Map<String, Object> message = Map.of(
                "sender", Map.of("name", fromName, "email", fromAddress),
                "to", List.of(Map.of("email", to)),
                "subject", subject,
                "textContent", body);
        try {
            restClient.post()
                    .uri("/v3/smtp/email")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(message)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw new MailDeliveryException(e);
        }
    }
}
