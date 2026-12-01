package com.cohort.api.service.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends emails after the database commit and off the request thread, so a slow or unreachable
 * mail server never holds up sign-up or makes it fail. A failed send is logged; the user can ask
 * for a new code from the page.
 */
@Component
public class AsyncMailDispatcher {
    private static final Logger log = LoggerFactory.getLogger(AsyncMailDispatcher.class);

    private final MailSender mailSender;

    public AsyncMailDispatcher(MailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Async("mailTaskExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void send(MailRequested mail) {
        try {
            mailSender.send(mail.to(), mail.subject(), mail.body());
        } catch (RuntimeException ex) {
            log.error("Could not send email \"{}\" to {}: {}", mail.subject(), mail.to(), ex.getMessage());
        }
    }
}
