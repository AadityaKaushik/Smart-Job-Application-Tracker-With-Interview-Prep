package com.cohort.api.service.mail;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.cohort.api.exception.MailDeliveryException;
import org.junit.jupiter.api.Test;

class AsyncMailDispatcherTest {

    @Test
    void handsTheMessageToTheMailSender() {
        MailSender sender = mock(MailSender.class);

        new AsyncMailDispatcher(sender).send(new MailRequested("a@example.com", "Subject", "Body"));

        verify(sender).send("a@example.com", "Subject", "Body");
    }

    @Test
    void aFailedSendIsLoggedAndNeverThrownBackAtTheCaller() {
        MailSender sender = mock(MailSender.class);
        doThrow(new MailDeliveryException(new RuntimeException("smtp down")))
                .when(sender).send("a@example.com", "Subject", "Body");

        assertThatCode(() -> new AsyncMailDispatcher(sender).send(new MailRequested("a@example.com", "Subject", "Body")))
                .doesNotThrowAnyException();
    }
}
