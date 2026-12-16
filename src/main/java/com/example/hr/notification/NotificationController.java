package com.example.hr.notification;

import com.example.hr.employee.dto.PageResponse;
import com.example.hr.notification.NotificationDtos.MarkAllReadResponse;
import com.example.hr.notification.NotificationDtos.NotificationResponse;
import com.example.hr.notification.NotificationDtos.UnreadCountResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications")
@SecurityRequirement(name = "bearerAuth")
class NotificationController {

    private final NotificationService notifications;

    NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    @Operation(summary = "List the caller's in-app notifications, newest first")
    PageResponse<NotificationResponse> list(@RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return notifications.listMine(page, size);
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Unread notification badge count for the caller")
    UnreadCountResponse unreadCount() {
        return notifications.unreadCount();
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark one notification as read (404 if not owned by caller)")
    NotificationResponse markRead(@PathVariable UUID id) {
        return notifications.markRead(id);
    }

    @PatchMapping("/read-all")
    @Operation(summary = "Mark all of the caller's unread notifications as read")
    MarkAllReadResponse markAllRead() {
        return notifications.markAllRead();
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Real-time Server-Sent Events stream of new notifications for the caller")
    SseEmitter stream() {
        return notifications.subscribe();
    }
}
