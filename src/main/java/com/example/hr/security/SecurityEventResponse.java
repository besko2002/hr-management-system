package com.example.hr.security;

import java.time.Instant;
import java.util.UUID;

/** Read-only view of one security event returned by {@code GET /api/audit/security-events}. */
public record SecurityEventResponse(
        Long id,
        SecurityEvent.Type type,
        String email,
        String clientIp,
        UUID employeeId,
        String detail,
        Instant occurredAt) {

    public static SecurityEventResponse of(SecurityEvent event) {
        return new SecurityEventResponse(
                event.getId(),
                event.getType(),
                event.getEmail(),
                event.getClientIp(),
                event.getEmployeeId(),
                event.getDetail(),
                event.getOccurredAt());
    }
}
