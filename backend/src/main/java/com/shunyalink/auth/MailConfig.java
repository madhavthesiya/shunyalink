package com.shunyalink.auth;

import com.shunyalink.upstream.Upstreams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.function.Supplier;

/** Picks how email leaves the server (ADR 0056): Resend when its key is set, SMTP otherwise. */
@Configuration
class MailConfig {
    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    MailTransport mailTransport(@Value("${app.mail.resend-api-key:}") String resendKey, Upstreams upstreams,
                                ObjectProvider<JavaMailSender> smtp) {
        return transport(resendKey, upstreams, smtp::getObject);
    }

    static MailTransport transport(String resendKey, Upstreams upstreams, Supplier<JavaMailSender> smtp) {
        if (resendKey != null && !resendKey.isBlank()) {
            log.info("Email goes out through Resend's HTTP API");
            return new ResendMail(upstreams.resend(), resendKey.strip());
        }
        log.warn("RESEND_API_KEY isn't set, so email goes out over SMTP, which Render's free plan says it blocks (ADR 0056)");
        return new SmtpMail(smtp.get());
    }
}
