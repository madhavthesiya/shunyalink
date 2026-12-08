package com.shunyalink.auth;

/**
 * How an email leaves the server: Resend's HTTP API in production, SMTP on a laptop (ADR 0056). {@link MailConfig}
 * picks one at startup.
 */
interface MailTransport {

    /**
     * Sends one email, from "ShunyaLink" at {@code from}, or throws a {@link org.springframework.mail.MailException}.
     * The blocked-link notice relies on that exception to try again later.
     */
    void send(String from, String to, MailContent content);
}
