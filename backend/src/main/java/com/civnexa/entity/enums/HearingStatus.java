package com.civnexa.entity.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum HearingStatus {
    SCHEDULED,
    IN_PROGRESS,
    CONCLUDED,
    RESCHEDULED,
    CANCELLED;

    @JsonCreator
    public static HearingStatus fromString(String val) {
        if (val == null || val.isBlank()) return null;
        String s = val.trim().toUpperCase();
        if ("COMPLETED".equals(s) || "FINISHED".equals(s)) return CONCLUDED;
        if ("AWAITING_MINUTES".equals(s)) return IN_PROGRESS;
        for (HearingStatus status : values()) {
            if (status.name().equalsIgnoreCase(s)) {
                return status;
            }
        }
        return null;
    }
}
