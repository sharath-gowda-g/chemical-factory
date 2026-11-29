package com.zs.auth.service;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Handles transactional email notifications and OTP dispatch via SMTP and console logging.
 * <p>
 * Sending is asynchronous so a slow or unavailable SMTP server never blocks the HTTP request
 * that triggered it. Delivery failures are logged and never propagated to the caller.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailNotificationService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:no-reply@chemicalfactory.local}")
    private String fromAddress;

    /**
     * When true, OTP codes are also written to the application log so they can be used without
     * a working SMTP server. Intended for local development only; never enable in production.
     */
    @Value("${app.otp.log-codes:false}")
    private boolean logOtpCodes;

    @Async
    public void sendOtpEmail(String recipientEmail, String otpCode, String otpType) {
        // 1. Console log (the code itself only when explicitly enabled for local development)
        log.info("=================================================================");
        log.info("[EMAIL OTP DISPATCH] Recipient: {}", recipientEmail);
        log.info("[EMAIL OTP DISPATCH] Purpose:   {}", otpType);
        log.info("[EMAIL OTP DISPATCH] Code:      {}", logOtpCodes ? otpCode : "****** (set app.otp.log-codes=true to show)");
        log.info("[EMAIL OTP DISPATCH] Validity:  5 Minutes");
        log.info("=================================================================");

        // 2. Dispatch real email via SMTP
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom("Chemical Factory <" + fromAddress + ">");
            helper.setTo(recipientEmail);
            helper.setSubject("Chemical Factory — Your Verification Code is " + otpCode);

            String htmlContent = buildOtpHtmlEmail(otpCode, otpType);
            String plainText = "Chemical Factory Verification Code\n\n"
                    + "Your 6-digit verification code is: " + otpCode + "\n\n"
                    + "This code will expire in 5 minutes. If you did not request this code, please ignore this email.";

            helper.setText(plainText, htmlContent);

            mailSender.send(message);
            log.info("Successfully delivered verification email to {}", recipientEmail);
        } catch (Exception e) {
            log.warn("SMTP email dispatch to {} failed: {}. Continuing with console OTP.", recipientEmail, e.getMessage());
        }
    }

    private String buildOtpHtmlEmail(String otpCode, String otpType) {
        return "<!DOCTYPE html>"
                + "<html>"
                + "<head><meta charset='UTF-8'></head>"
                + "<body style='margin:0; padding:30px 15px; background-color:#0c0e12; font-family:-apple-system, BlinkMacSystemFont, \"Segoe UI\", Roboto, sans-serif; color:#f9fafb;'>"
                + "  <div style='max-width:520px; margin:0 auto; background-color:#14171f; border:1px solid #282e3c; border-radius:12px; padding:36px 30px; box-shadow:0 8px 24px rgba(0,0,0,0.5);'>"
                + "    <div style='text-align:center; margin-bottom:28px;'>"
                + "      <h1 style='font-size:22px; font-weight:700; color:#f9fafb; margin:0; letter-spacing:-0.5px;'>Chemical-Factory</h1>"
                + "      <p style='font-size:13px; color:#9ca3af; margin:4px 0 0 0;'>Enterprise Operations & Management Platform</p>"
                + "    </div>"
                + "    <p style='font-size:15px; color:#cbd5e1; margin:0 0 16px 0; line-height:1.5;'>"
                + "      Hello,<br><br>"
                + "      Please use the following 6-digit verification code to complete your <strong>" + otpType + "</strong>:"
                + "    </p>"
                + "    <div style='background-color:#1a1e27; border:1px solid #282e3c; border-radius:8px; padding:20px; text-align:center; margin:24px 0;'>"
                + "      <span style='font-size:36px; font-weight:700; letter-spacing:10px; color:#10b981; font-family:Courier, monospace;'>" + otpCode + "</span>"
                + "    </div>"
                + "    <p style='font-size:13px; color:#9ca3af; margin:0 0 24px 0; line-height:1.5;'>"
                + "      This code is valid for <strong>5 minutes</strong>. For security reasons, please do not share this code with anyone."
                + "    </p>"
                + "    <hr style='border:none; border-top:1px solid #282e3c; margin:24px 0;'>"
                + "    <p style='font-size:12px; color:#6b7280; text-align:center; margin:0;'>"
                + "      &copy; 2026 Chemical Factory Direct. All rights reserved."
                + "    </p>"
                + "  </div>"
                + "</body>"
                + "</html>";
    }
}
