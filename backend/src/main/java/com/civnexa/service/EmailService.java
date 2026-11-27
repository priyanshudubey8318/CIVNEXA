package com.civnexa.service;

import com.civnexa.dto.EmailDeliveryResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;

    @Value("${civnexa.mail.from:no-reply@civnexa.edu}")
    private String fromEmail;

    @Value("${civnexa.mail.enabled:true}")
    private boolean mailEnabled;

    public EmailService(@Autowired(required = false) JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void setMailEnabled(boolean mailEnabled) {
        this.mailEnabled = mailEnabled;
    }

    public void setFromEmail(String fromEmail) {
        this.fromEmail = fromEmail;
    }

    /**
     * Sends a 6-digit OTP to the student for institutional email verification.
     * Note: The OTP is NEVER logged to preserve verification secrecy.
     *
     * @param toEmail Recipient institutional email address
     * @param otp 6-digit verification code
     * @return EmailDeliveryResult indicating delivery status and sanitized diagnostic message
     */
    public EmailDeliveryResult sendVerificationOtp(String toEmail, String otp) {
        if (!mailEnabled || mailSender == null) {
            log.info("Email delivery is disabled or mail sender is unconfigured. Verification challenge generated for email={}", maskEmail(toEmail));
            return EmailDeliveryResult.disabled();
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("CIVNEXA — Institutional Email Verification Code");
            message.setText("Welcome to CIVNEXA.\n\n" +
                    "Your 6-digit email verification code is: " + otp + "\n\n" +
                    "This code will expire in 10 minutes. If you did not initiate this registration request, please disregard this message.\n\n" +
                    "— CIVNEXA Campus Safety & Conduct Administration");

            mailSender.send(message);
            log.info("Email verification challenge successfully dispatched to recipient={}", maskEmail(toEmail));
            return EmailDeliveryResult.delivered(toEmail);
        } catch (Exception e) {
            String sanitizedError = sanitizeMailError(e);
            log.warn("Failed to dispatch email verification to recipient={}: {}", maskEmail(toEmail), sanitizedError);
            return EmailDeliveryResult.failed(sanitizedError);
        }
    }

    public void sendAccountApprovedNotification(String toEmail, String name) {
        if (!mailEnabled || mailSender == null) {
            log.info("Account approval email dispatch simulated for recipient={}", maskEmail(toEmail));
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("CIVNEXA — Institutional Account Approved");
            message.setText("Dear " + name + ",\n\n" +
                    "Your CIVNEXA institutional student account has been approved by the administration. You may now log in to the portal using your institutional credentials.\n\n" +
                    "— CIVNEXA Administration");

            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Failed to dispatch approval email to recipient={}: {}", maskEmail(toEmail), e.getMessage());
        }
    }

    public void sendAccountRejectedNotification(String toEmail, String name, String reason) {
        if (!mailEnabled || mailSender == null) {
            log.info("Account rejection email dispatch simulated for recipient={}", maskEmail(toEmail));
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("CIVNEXA — Institutional Account Registration Update");
            message.setText("Dear " + name + ",\n\n" +
                    "Your CIVNEXA account registration request could not be approved at this time.\n\n" +
                    "Reason: " + (reason != null && !reason.isBlank() ? reason : "Institutional roster verification could not be confirmed.") + "\n\n" +
                    "Please contact your department coordinator or university registrar for assistance.\n\n" +
                    "— CIVNEXA Administration");

            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Failed to dispatch rejection email to recipient={}: {}", maskEmail(toEmail), e.getMessage());
        }
    }

    public void sendCredentialsNotification(String toEmail, String name, String role, String temporaryPassword) {
        if (!mailEnabled || mailSender == null) {
            log.info("Credentials email dispatch simulated for recipient={}", maskEmail(toEmail));
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("CIVNEXA — Institutional Account Credentials");
            message.setText("Dear " + name + ",\n\n" +
                    "An institutional account has been provisioned for you on CIVNEXA with role: " + role + ".\n\n" +
                    "Your login credentials are:\n" +
                    "Portal: http://localhost:5174/login\n" +
                    "Email: " + toEmail + "\n" +
                    "Temporary Password: " + temporaryPassword + "\n\n" +
                    "Please sign in and change your password upon initial login.\n\n" +
                    "— CIVNEXA Administration");

            mailSender.send(message);
            log.info("Credentials email successfully dispatched to recipient={}", maskEmail(toEmail));
        } catch (Exception e) {
            log.warn("Failed to dispatch credentials email to recipient={}: {}", maskEmail(toEmail), e.getMessage());
        }
    }

    /**
     * Sends a 6-digit OTP to the user for secure password recovery.
     * Note: The OTP is NEVER logged to preserve verification secrecy.
     *
     * @param toEmail Recipient email address
     * @param otp 6-digit recovery code
     * @return EmailDeliveryResult indicating delivery status and sanitized diagnostic message
     */
    public EmailDeliveryResult sendPasswordResetOtp(String toEmail, String otp) {
        if (!mailEnabled || mailSender == null) {
            log.info("Email dispatch simulated (mailSender not configured or mail disabled): password reset challenge generated for email={}", maskEmail(toEmail));
            return EmailDeliveryResult.disabled();
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("CIVNEXA — Institutional Password Recovery Code");
            message.setText("CIVNEXA Security Notice.\n\n" +
                    "Your 6-digit password recovery code is: " + otp + "\n\n" +
                    "This code will expire in 10 minutes. If you did not request a password reset, please contact the campus security administrator immediately.\n\n" +
                    "— CIVNEXA Campus Safety & Conduct Administration");

            mailSender.send(message);
            log.info("Password reset challenge successfully dispatched to recipient={}", maskEmail(toEmail));
            return EmailDeliveryResult.delivered(toEmail);
        } catch (Exception e) {
            String sanitizedError = sanitizeMailError(e);
            log.warn("Failed to dispatch password reset email to recipient={}: {}", maskEmail(toEmail), sanitizedError);
            return EmailDeliveryResult.failed(sanitizedError);
        }
    }

    public boolean isMailEnabled() {
        return mailEnabled;
    }

    public boolean hasMailSender() {
        return mailSender != null;
    }

    /**
     * Sanitizes raw exceptions from JavaMail/SMTP, preventing password or sensitive credential leakage
     * while producing clear diagnostic descriptions.
     */
    public String sanitizeMailError(Exception e) {
        if (e == null) return "Unknown mail transport error";
        String msg = e.getMessage() != null ? e.getMessage() : "";
        Throwable cause = e.getCause();
        while (cause != null) {
            if (cause.getMessage() != null) {
                msg += " " + cause.getMessage();
            }
            cause = cause.getCause();
        }
        String lower = msg.toLowerCase();
        if (lower.contains("connection refused") || lower.contains("connectexception") || lower.contains("couldn't connect")) {
            return "Unable to connect to SMTP server. Connection refused.";
        }
        if (lower.contains("authenticationfailed") || lower.contains("535") || lower.contains("authentication failed")) {
            return "SMTP server authentication failed. Please verify credentials.";
        }
        if (lower.contains("timed out") || lower.contains("timeout") || lower.contains("sockettimeoutexception")) {
            return "Connection to SMTP server timed out.";
        }
        if (lower.contains("starttls") || lower.contains("ssl") || lower.contains("handshake")) {
            return "SMTP TLS/STARTTLS negotiation failed.";
        }
        return "SMTP delivery failed: " + e.getClass().getSimpleName();
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        int atIdx = email.indexOf('@');
        return email.charAt(0) + "***" + email.substring(atIdx);
    }
}
