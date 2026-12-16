package com.example.hr.notification;

import com.example.hr.notification.NotificationDtos.NotificationResponse;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class NotificationStreamBrokerTest {

    @Test
    void tracksSubscriptionsAndPublishesWithoutThrowing() {
        NotificationStreamBroker broker = new NotificationStreamBroker();
        UUID recipientId = UUID.randomUUID();

        SseEmitter emitter = broker.subscribe(recipientId, 5_000L);
        assertThat(emitter).isNotNull();
        assertThat(broker.activeConnections(recipientId)).isEqualTo(1);

        NotificationResponse payload = new NotificationResponse(
                UUID.randomUUID(),
                NotificationType.LEAVE_APPROVED,
                "Leave approved",
                "Your leave request was approved.",
                null,
                Instant.now());

        assertThatCode(() -> broker.publish(recipientId, payload)).doesNotThrowAnyException();

        emitter.complete();
        // Completing without an active servlet container still cleans up safely on next publish or callback.
        assertThatCode(() -> broker.publish(UUID.randomUUID(), payload)).doesNotThrowAnyException();
    }
}
