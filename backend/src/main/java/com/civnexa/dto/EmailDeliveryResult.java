package com.civnexa.dto;

public class EmailDeliveryResult {

    private final boolean delivered;
    private final boolean mailEnabled;
    private final String status; // "DELIVERED", "FAILED", "DISABLED"
    private final String message;

    public EmailDeliveryResult(boolean delivered, boolean mailEnabled, String status, String message) {
        this.delivered = delivered;
        this.mailEnabled = mailEnabled;
        this.status = status;
        this.message = message;
    }

    public static EmailDeliveryResult delivered(String toEmail) {
        return new EmailDeliveryResult(true, true, "DELIVERED", "Verification email dispatched successfully");
    }

    public static EmailDeliveryResult failed(String errorMessage) {
        return new EmailDeliveryResult(false, true, "FAILED", errorMessage);
    }

    public static EmailDeliveryResult disabled() {
        return new EmailDeliveryResult(false, false, "DISABLED", "Email delivery is disabled by institutional configuration");
    }

    public boolean isDelivered() {
        return delivered;
    }

    public boolean isMailEnabled() {
        return mailEnabled;
    }

    public String getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "EmailDeliveryResult{" +
                "delivered=" + delivered +
                ", mailEnabled=" + mailEnabled +
                ", status='" + status + '\'' +
                ", message='" + message + '\'' +
                '}';
    }
}
