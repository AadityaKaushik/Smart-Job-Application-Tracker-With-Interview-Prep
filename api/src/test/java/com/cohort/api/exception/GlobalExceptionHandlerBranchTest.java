package com.cohort.api.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import com.cohort.api.ApiApplication;
import com.cohort.api.security.RestAccessDeniedHandler;
import com.cohort.api.service.fl.FlServiceUnavailableException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.boot.SpringApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Every error the API can raise maps onto the standard envelope with the right status and code. */
class GlobalExceptionHandlerBranchTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private void assertMapped(ResponseEntity<ApiError> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody().error().code()).isEqualTo(code);
    }

    @Test
    void serviceAndMailOutagesAre503() {
        assertMapped(handler.handleFlUnavailable(new FlServiceUnavailableException("down", new RuntimeException("io"))),
                HttpStatus.SERVICE_UNAVAILABLE, "FL_UNAVAILABLE");
        assertMapped(handler.handleMailDelivery(new MailDeliveryException(new RuntimeException("smtp"))),
                HttpStatus.SERVICE_UNAVAILABLE, "MAIL_UNAVAILABLE");
        assertMapped(handler.handleAiUnavailable(new AiUnavailableException()), HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE");
    }

    @Test
    void rateLimitsAre429() {
        assertMapped(handler.handleRateLimit(new RateLimitExceededException()), HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        assertMapped(handler.handleAiRateLimit(new AiRateLimitExceededException()), HttpStatus.TOO_MANY_REQUESTS, "AI_RATE_LIMITED");
    }

    @Test
    void badInputIs400AndOversizedUploadsAre413() {
        assertMapped(handler.handleUnreadableBody(new HttpMessageNotReadableException("bad", new MockHttpInputMessage(new byte[0]))),
                HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        assertMapped(handler.handleMaxUploadSizeExceeded(new MaxUploadSizeExceededException(1L)), HttpStatus.PAYLOAD_TOO_LARGE,
                "FILE_TOO_LARGE");
        ResponseEntity<ApiError> contribution = handler.handleInvalidContribution(new InvalidContributionException("year", "Too old."));
        assertMapped(contribution, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        assertThat(contribution.getBody().error().fieldErrors()).containsEntry("year", "Too old.");
    }

    @Test
    void anUnknownTopicIs404() {
        assertMapped(handler.handleTopicNotFound(new TopicNotFoundException()), HttpStatus.NOT_FOUND, "TOPIC_NOT_FOUND");
    }

    @Test
    void theSimpleExceptionsCarryTheirMessages() {
        assertThat(new RateLimitExceededException().getMessage()).contains("Too many login attempts");
        assertThat(new FileStorageException("disk full").getMessage()).isEqualTo("disk full");
        assertThat(new FileStorageException("disk full", new RuntimeException("io")).getCause()).hasMessage("io");
        assertThat(new InvalidContributionException("field", "message").getFieldErrors()).containsEntry("field", "message");
    }

    @Test
    void anAccessDeniedResponseIsA403WithTheStandardBody() throws Exception {
        RestAccessDeniedHandler denied = new RestAccessDeniedHandler(new ObjectMapper());
        MockHttpServletResponse response = new MockHttpServletResponse();

        denied.handle(new MockHttpServletRequest(), response, new AccessDeniedException("no"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).isEqualTo("application/json");
        assertThat(response.getContentAsString()).contains("FORBIDDEN");
    }

    @Test
    void theApplicationStartsThroughSpringBoot() {
        try (MockedStatic<SpringApplication> spring = mockStatic(SpringApplication.class)) {
            ApiApplication.main(new String[] {"--demo"});

            spring.verify(() -> SpringApplication.run(ApiApplication.class, new String[] {"--demo"}));
        }
    }
}
