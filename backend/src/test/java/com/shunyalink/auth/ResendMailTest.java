package com.shunyalink.auth;

import com.shunyalink.upstream.Upstreams;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Render's free plan blocks outgoing SMTP, so production sends through Resend's HTTP API (ADR 0056). This pins the
 * request and what a refusal turns into.
 */
class ResendMailTest {
    private static final String EMAILS = "https://api.resend.com/emails";

    private final RestClient.Builder http = RestClient.builder();
    private final MockRestServiceServer resend = MockRestServiceServer.bindTo(http).build();
    private final ResendMail mail = new ResendMail(Upstreams.using(http).resend(), "re_test_key");
    private final EmailService emails = new EmailService(mail, "https://sl.example", "https://app.example",
            "no-reply@example.com");

    @Test
    void sendsTheEmailAsOneJsonRequestWithTheKey() {
        resend.expect(once(), requestTo(EMAILS))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer re_test_key"))
                .andExpect(jsonPath("$.from").value("ShunyaLink <no-reply@example.com>"))
                .andExpect(jsonPath("$.to[0]").value("me@example.com"))
                .andExpect(jsonPath("$.subject").value("Verify your email for ShunyaLink"))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString(
                        "https://sl.example/api/v1/auth/verify?token=tok123")))
                .andExpect(jsonPath("$.html").value(org.hamcrest.Matchers.containsString(
                        "href=\"https://sl.example/api/v1/auth/verify?token=tok123\"")))
                .andRespond(withSuccess("{\"id\":\"49a3999c-0ce1-4ea6-ab68-afcd6dc2e794\"}", MediaType.APPLICATION_JSON));

        emails.sendVerificationEmail("me@example.com", "tok123");

        resend.verify();
    }

    /** An unverified domain is the likeliest refusal. The blocked-link notice catches MailException and tries again later. */
    @Test
    void aRefusalIsAMailSendException_thatNamesTheReasonButNotTheAddress() {
        resend.expect(once(), requestTo(EMAILS))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON).body("""
                        {"statusCode":403,"name":"validation_error",
                         "message":"The example.com domain is not verified. You can only send to owner@example.com."}"""));

        assertThatThrownBy(() -> emails.sendBlockedLinks("me@example.com", java.util.List.of("abc")))
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("403")
                .hasMessageContaining("domain is not verified")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("me@example.com", "owner@example.com"));
    }

    @Test
    void anOutageIsAMailSendExceptionToo() {
        resend.expect(once(), requestTo(EMAILS)).andRespond(withServerError());

        assertThatThrownBy(() -> emails.sendBlockedLinks("me@example.com", java.util.List.of("abc")))
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("500");
    }

    /** A timeout or a dropped connection, and also an open circuit breaker, which fails without asking. */
    @Test
    void noAnswerIsAMailSendExceptionToo() {
        resend.expect(once(), requestTo(EMAILS)).andRespond(request -> {
            throw new java.net.SocketTimeoutException("Read timed out");
        });

        assertThatThrownBy(() -> emails.sendBlockedLinks("me@example.com", java.util.List.of("abc")))
                .isInstanceOf(MailSendException.class)
                .hasMessage("Couldn't reach Resend");
    }

    @Test
    void theKeyPicksTheTransport() {
        assertThat(MailConfig.transport("re_live", Upstreams.using(http), () -> null)).isInstanceOf(ResendMail.class);
        assertThat(MailConfig.transport("", Upstreams.using(http), () -> null)).isInstanceOf(SmtpMail.class);
        assertThat(MailConfig.transport("  ", Upstreams.using(http), () -> null)).isInstanceOf(SmtpMail.class);
    }
}
