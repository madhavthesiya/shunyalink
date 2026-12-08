package com.shunyalink.auth;

import com.shunyalink.logging.LogSafe;
import com.shunyalink.upstream.Upstream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Email through Resend's HTTP API: one HTTPS request on port 443, which Render allows, unlike SMTP (ADR 0056).
 *
 * <p>Every failure becomes a {@link MailSendException}. Its message says why, with any email address in Resend's
 * reply blanked out: the exception is logged, and addresses don't belong in logs. No retries here, as for every
 * upstream: the blocked-link notice tries again in 15 minutes, and a person can ask for a verification email again.
 */
final class ResendMail implements MailTransport {

    private static final Pattern ADDRESS = Pattern.compile("[^\\s<>\"'(),;:]+@[^\\s<>\"'(),;:]+");

    private final Upstream resend;
    private final String apiKey;

    ResendMail(Upstream resend, String apiKey) {
        this.resend = resend;
        this.apiKey = apiKey;
    }

    @Override
    public void send(String from, String to, MailContent content) {
        Map<String, Object> email = Map.of(
                "from", "ShunyaLink <" + from + ">",
                "to", List.of(to),
                "subject", content.subject(),
                "html", content.html(),
                "text", content.text());
        try {
            resend.call(client -> client.post()
                    .uri("/emails")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(email)
                    .retrieve()
                    .toBodilessEntity());
        } catch (RestClientResponseException refused) {
            // Not chained: its message holds Resend's whole reply, addresses included.
            throw new MailSendException("Resend refused the email: " + refused.getStatusCode().value() + " " + reason(refused));
        } catch (RuntimeException failed) {
            // No answer, no connection, or the breaker is open. None of these messages holds an address.
            throw new MailSendException("Couldn't reach Resend", failed);
        }
    }

    /** Resend's own explanation, for example "The madhavv.me domain is not verified", with addresses blanked out. */
    private static String reason(RestClientResponseException refused) {
        String message;
        try {
            JsonNode reply = refused.getResponseBodyAs(JsonNode.class);
            message = reply == null ? "" : reply.path("message").asString("");
        } catch (RuntimeException notJson) {
            message = "";
        }
        return LogSafe.value(ADDRESS.matcher(message).replaceAll("<address>"));
    }
}
