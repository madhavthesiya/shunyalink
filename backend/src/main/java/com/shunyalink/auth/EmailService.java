package com.shunyalink.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

import static java.util.stream.Collectors.joining;

@Service
public class EmailService {

    private final JavaMailSender mailSender;
    private final String baseUrl;
    private final String frontendUrl;
    private final String mailUsername;

    public EmailService(JavaMailSender mailSender,
                        @Value("${app.base-url}") String baseUrl,
                        @Value("${app.frontend-url}") String frontendUrl,
                        @Value("${spring.mail.username:noreply.shunyalink@gmail.com}") String mailUsername) {
        this.mailSender = mailSender;
        this.baseUrl = baseUrl;
        this.frontendUrl = frontendUrl;
        this.mailUsername = mailUsername;
    }

    @Async
    public void sendVerificationEmail(String to, String token) {
        String link = baseUrl + "/api/v1/auth/verify?token=" + token;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailUsername);
        message.setTo(to);
        message.setSubject("ShunyaLink - Verify your email");
        message.setText("Click the link below to verify your email:\n\n" + link
                + "\n\nThis link expires in 24 hours.");
        mailSender.send(message);
    }

    @Async
    public void sendPasswordResetEmail(String to, String token) {
        String link = frontendUrl + "/reset-password?token=" + token;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailUsername);
        message.setTo(to);
        message.setSubject("ShunyaLink - Reset your password");
        message.setText("Click the link below to reset your password:\n\n" + link
                + "\n\nThis link expires in 1 hour. If you didn't request this, ignore this email.");
        mailSender.send(message);
    }

    /**
     * Tells an owner that links were blocked. Names them by short address only: the destination is dangerous, and a title may
     * have come from that page. Not async: the caller has to know whether it was sent.
     */
    public void sendBlockedLinks(String to, List<String> shortIds) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailUsername);
        message.setTo(to);
        message.setSubject(shortIds.size() == 1 ? "ShunyaLink blocked one of your links" : "ShunyaLink blocked " + shortIds.size() + " of your links");
        message.setText("A safety check found a problem with:\n\n"
                + shortIds.stream().map(id -> "  /" + id + "\n").collect(joining())
                + "\nAnyone who opens it now sees a warning instead of the page.\n\n"
                + "See why: " + frontendUrl + "/dashboard?link=" + shortIds.getFirst() + "\n"
                + "Stop these emails: " + frontendUrl + "/dashboard/account");
        mailSender.send(message);
    }

    @Async
    public void sendWelcomeEmail(String to, String name) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailUsername);
        message.setTo(to);
        message.setSubject("Welcome to ShunyaLink! 🎉");
        message.setText("Hi " + name + ",\n\n"
                + "Thank you for verifying your email address! Your ShunyaLink account is now fully active.\n\n"
                + "ShunyaLink is your all-in-one Smart URL Shortener and Digital Identity Platform. Here is what you can do with your new account:\n\n"
                + "• Shorten & Analyze: Create custom short links with password protection and deep Geo-IP analytics.\n"
                + "• Link-in-Bio: Build a beautiful, centralized landing page to host your online identity.\n"
                + "• Developer Portfolio: Showcase your coding skills with a live Competitive Programming dashboard (LeetCode, Codeforces, GitHub).\n"
                + "• AI Security: Stay safe with our Gemini-powered phishing detection and automatic categorization.\n\n"
                + "Happy linking!\n"
                + "The ShunyaLink Team");
        mailSender.send(message);
    }

    @Async
    public void sendGoogleWelcomeEmail(String to, String name) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailUsername);
        message.setTo(to);
        message.setSubject("Welcome to ShunyaLink! 🎉");
        message.setText("Hi " + name + ",\n\n"
                + "Welcome aboard! You have successfully registered for ShunyaLink using your Google account.\n\n"
                + "ShunyaLink is your all-in-one Smart URL Shortener and Digital Identity Platform. Here is what you can do with your new account:\n\n"
                + "• Shorten & Analyze: Create custom short links with password protection and deep Geo-IP analytics.\n"
                + "• Link-in-Bio: Build a beautiful, centralized landing page to host your online identity.\n"
                + "• Developer Portfolio: Showcase your coding skills with a live Competitive Programming dashboard (LeetCode, Codeforces, GitHub).\n"
                + "• AI Security: Stay safe with our Gemini-powered phishing detection and automatic categorization.\n\n"
                + "Happy linking!\n"
                + "The ShunyaLink Team");
        mailSender.send(message);
    }
}
