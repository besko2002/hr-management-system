package com.example.hr.notification;

import com.example.hr.common.ResourceNotFoundException;
import com.example.hr.employee.dto.PageResponse;
import com.example.hr.notification.NotificationDtos.BatchNotificationEvent;
import com.example.hr.notification.NotificationDtos.MarkAllReadResponse;
import com.example.hr.notification.NotificationDtos.NotificationEvent;
import com.example.hr.notification.NotificationDtos.NotificationResponse;
import com.example.hr.notification.NotificationDtos.UnreadCountResponse;
import com.example.hr.security.CurrentEmployee;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class NotificationService {

    private static final int BATCH_SAVE_SIZE = 500;

    private final NotificationRepository notifications;
    private final NotificationStreamBroker broker;
    private final CurrentEmployee currentEmployee;
    private final Clock clock;
    private final int maxPageSize;

    NotificationService(NotificationRepository notifications,
                        NotificationStreamBroker broker,
                        CurrentEmployee currentEmployee,
                        Clock clock,
                        @Value("${app.employees.max-page-size:100}") int maxPageSize) {
        this.notifications = notifications;
        this.broker = broker;
        this.currentEmployee = currentEmployee;
        this.clock = clock;
        this.maxPageSize = maxPageSize;
    }

    // ------------------------------------------------------------------ event listeners (post-commit)

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onNotification(NotificationEvent event) {
        if (event == null || event.recipientId() == null) {
            return;
        }
        Notification saved = notifications.save(new Notification(
                event.recipientId(), event.type(), event.title(), event.message(), Instant.now(clock)));
        broker.publish(event.recipientId(), NotificationResponse.of(saved));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onBatchNotification(BatchNotificationEvent event) {
        if (event == null || event.recipientIds() == null || event.recipientIds().isEmpty()) {
            return;
        }
        Set<UUID> uniqueRecipients = new LinkedHashSet<>(event.recipientIds());
        Instant now = Instant.now(clock);
        List<Notification> batch = new ArrayList<>(Math.min(BATCH_SAVE_SIZE, uniqueRecipients.size()));
        for (UUID recipientId : uniqueRecipients) {
            if (recipientId == null) {
                continue;
            }
            batch.add(new Notification(recipientId, event.type(), event.title(), event.message(), now));
            if (batch.size() >= BATCH_SAVE_SIZE) {
                persistAndBroadcast(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            persistAndBroadcast(batch);
        }
    }

    private void persistAndBroadcast(List<Notification> batch) {
        List<Notification> saved = notifications.saveAll(batch);
        notifications.flush();
        for (Notification notification : saved) {
            broker.publish(notification.getRecipientId(), NotificationResponse.of(notification));
        }
    }

    // ------------------------------------------------------------------ caller API

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> listMine(int page, int size) {
        UUID me = currentEmployee.id();
        int resolvedSize = size < 1 ? 20 : Math.min(size, maxPageSize);
        return PageResponse.of(
                notifications.findByRecipientIdOrderByCreatedAtDesc(me, PageRequest.of(Math.max(page, 0), resolvedSize)),
                NotificationResponse::of);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount() {
        return new UnreadCountResponse(notifications.countByRecipientIdAndReadAtIsNull(currentEmployee.id()));
    }

    @Transactional
    public NotificationResponse markRead(UUID id) {
        UUID me = currentEmployee.id();
        Notification notification = notifications.findByIdAndRecipientId(id, me)
                .orElseThrow(() -> new ResourceNotFoundException("No notification with id " + id));
        notification.markRead(Instant.now(clock));
        return NotificationResponse.of(notifications.save(notification));
    }

    @Transactional
    public MarkAllReadResponse markAllRead() {
        int updated = notifications.markAllRead(currentEmployee.id(), Instant.now(clock));
        return new MarkAllReadResponse(updated);
    }

    public SseEmitter subscribe() {
        return broker.subscribe(currentEmployee.id());
    }
}
