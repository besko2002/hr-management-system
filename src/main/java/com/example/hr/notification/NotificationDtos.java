package com.example.hr.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request/response DTOs and internal domain events for the notification module. */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationResponse(
            UUID id,
            NotificationType type,
            String title,
            String message,
            Instant readAt,
            Instant createdAt) {

        public static NotificationResponse of(Notification notification) {
            return new NotificationResponse(
                    notification.getId(),
                    notification.getType(),
                    notification.getTitle(),
                    notification.getMessage(),
                    notification.getReadAt(),
                    notification.getCreatedAt());
        }
    }

    public record UnreadCountResponse(long unreadCount) {
    }

    public record MarkAllReadResponse(int updatedCount) {
    }

    /** Published inside business transactions; persisted and streamed after commit. */
    public record NotificationEvent(
            UUID recipientId,
            NotificationType type,
            String title,
            String message) {
    }

    /** Batch domain event for multi-recipient broadcasts (e.g. payroll finalization). */
    public record BatchNotificationEvent(
            List<UUID> recipientIds,
            NotificationType type,
            String title,
            String message) {
    }
}
