package com.cohort.api.service.mail;

/** An email waiting to go out once the transaction that asked for it has committed. */
public record MailRequested(String to, String subject, String body) {
}
