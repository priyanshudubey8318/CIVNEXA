package com.civnexa.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.Size;
import java.util.Map;

public class AccountDecisionRequest {

    @Size(max = 255, message = "Reason cannot exceed 255 characters")
    private String reason;

    public AccountDecisionRequest() {
    }

    public AccountDecisionRequest(String reason) {
        this.reason = reason;
    }

    @JsonCreator
    public static AccountDecisionRequest fromValue(Object value) {
        if (value == null) {
            return new AccountDecisionRequest();
        }
        if (value instanceof String s) {
            return new AccountDecisionRequest(s);
        }
        if (value instanceof Map<?, ?> map) {
            Object r = map.get("reason");
            return new AccountDecisionRequest(r != null ? r.toString() : null);
        }
        return new AccountDecisionRequest(value.toString());
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
