package com.zs.notification.service;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * Sends one business email (plain text plus HTML). Failures are logged, never thrown: email is a
 * courtesy, and the business change it reports has already been saved.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MailService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:no-reply@chemicalfactory.local}")
    private String fromAddress;

    /** @return true if the SMTP server accepted the message */
    public boolean send(String to, String subject, String plainText, String html) {
        log.info("[EMAIL] To: {} | Subject: {}", to, subject);
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom("Chemical Factory <" + fromAddress + ">");
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(plainText, html);
            mailSender.send(message);
            return true;
        } catch (Exception e) {
            log.warn("Email to {} ('{}') could not be sent: {}", to, subject, e.getMessage());
            return false;
        }
    }
}
