package com.shunyalink.auth;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailServiceTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final EmailService emails = new EmailService(new SmtpMail(mailSender), "https://sl.example", "https://app.example",
            "noreply@example.com");

    @BeforeEach
    void realMessages() {
        when(mailSender.createMimeMessage()).thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
    }

    @Test
    void verificationIsSentAsHtmlWithAPlainTextCopyFromShunyaLink() throws Exception {
        emails.sendVerificationEmail("me@example.com", "tok123");

        MimeMessage message = sent();
        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("noreply@example.com");
        assertThat(from.getPersonal()).isEqualTo("ShunyaLink");
        assertThat(message.getSubject()).isEqualTo("Verify your email for ShunyaLink");

        Map<String, String> bodies = bodies(message);
        String link = "https://sl.example/api/v1/auth/verify?token=tok123";
        assertThat(bodies.get("text/plain")).contains(link).contains("24 hours");
        assertThat(bodies.get("text/html")).contains("href=\"" + link + "\"").contains("Verify my email");
    }

    @Test
    void passwordResetLinksToTheFrontEnd() throws Exception {
        emails.sendPasswordResetEmail("me@example.com", "r1");

        Map<String, String> bodies = bodies(sent());
        assertThat(bodies.get("text/plain")).contains("https://app.example/reset-password?token=r1").contains("1 hour");
        assertThat(bodies.get("text/html")).contains("https://app.example/reset-password?token=r1");
    }

    @Test
    void aNameFromTheUserIsEscapedInTheHtml() throws Exception {
        emails.sendWelcomeEmail("me@example.com", "<script>alert(1)</script> & co");

        String html = bodies(sent()).get("text/html");
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; co").doesNotContain("<script>");
    }

    @Test
    void aWelcomeWithoutANameStillReadsProperly() {
        MailContent mail = emails.welcome("  ", true);

        assertThat(mail.text()).startsWith("Your account is ready\n").contains("signed up with Google");
    }

    @Test
    void oneBlockedLinkIsNamedInTheSingular() throws Exception {
        emails.sendBlockedLinks("me@example.com", List.of("Ab3dE9x"));

        MimeMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("ShunyaLink blocked one of your links");
        Map<String, String> bodies = bodies(message);
        assertThat(bodies.get("text/plain")).contains("sl.example/Ab3dE9x").doesNotContain("https://sl.example/Ab3dE9x");
        assertThat(bodies.get("text/html"))
                .contains("https://app.example/dashboard?link=Ab3dE9x")
                .contains("https://app.example/dashboard/account");
    }

    @Test
    void severalBlockedLinksAreCountedAndAllListed() throws Exception {
        emails.sendBlockedLinks("me@example.com", List.of("aaaaaaa", "bbbbbbb", "ccccccc"));

        MimeMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("ShunyaLink blocked 3 of your links");
        assertThat(bodies(message).get("text/html"))
                .contains("sl.example/aaaaaaa", "sl.example/bbbbbbb", "sl.example/ccccccc")
                .contains("these links lead");
    }

    @Test
    void theHtmlHasNoImagesOrScriptsForMailClientsToBlock() {
        for (MailContent mail : List.of(emails.verification("t"), emails.passwordReset("t"),
                emails.blockedLinks(List.of("x")), emails.welcome("Asha", false))) {
            assertThat(mail.html()).doesNotContain("<img", "<script", "<link", "url(");
        }
    }

    private MimeMessage sent() {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage message = captor.getValue();
        try {
            message.saveChanges(); // writes each part's Content-Type header, as sending would
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
        return message;
    }

    /** The message's text bodies by type, found wherever the multipart nesting puts them. */
    private static Map<String, String> bodies(Part part) throws Exception {
        Map<String, String> found = new HashMap<>();
        collect(part, found);
        assertThat(found).containsKeys("text/plain", "text/html");
        return found;
    }

    private static void collect(Part part, Map<String, String> found) throws Exception {
        Object content = part.getContent();
        if (content instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart child = multipart.getBodyPart(i);
                collect(child, found);
            }
        } else if (content instanceof String text) {
            found.put(part.isMimeType("text/html") ? "text/html" : "text/plain", text);
        }
    }
}
