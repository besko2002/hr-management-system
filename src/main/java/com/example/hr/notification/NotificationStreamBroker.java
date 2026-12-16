package com.example.hr.notification;

import com.example.hr.notification.NotificationDtos.NotificationResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory Server-Sent Events (SSE) broker keeping active {@link SseEmitter} subscriptions
 * per employee. Dead emitters are pruned automatically on completion, timeout, or write error.
 */
@Component
public class NotificationStreamBroker {

    private static final Logger log = LoggerFactory.getLogger(NotificationStreamBroker.class);
    /** 30-minute idle timeout; browser clients reconnect automatically on close. */
    private static final long DEFAULT_TIMEOUT_MS = 30L * 60L * 1000L;

    private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID recipientId) {
        return subscribe(recipientId, DEFAULT_TIMEOUT_MS);
    }

    SseEmitter subscribe(UUID recipientId, long timeoutMs) {
        SseEmitter emitter = new SseEmitter(timeoutMs);
        CopyOnWriteArrayList<SseEmitter> list = emitters.computeIfAbsent(
                recipientId, ignored -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        Runnable cleanup = () -> remove(recipientId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().name("connected").data("ready"));
        } catch (IOException | IllegalStateException ex) {
            log.debug("Could not send initial SSE handshake to {}: {}", recipientId, ex.getMessage());
            cleanup.run();
        }
        return emitter;
    }

    public void publish(UUID recipientId, NotificationResponse notification) {
        List<SseEmitter> list = emitters.get(recipientId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event()
                        .id(notification.id().toString())
                        .name("notification")
                        .data(notification));
            } catch (IOException | IllegalStateException ex) {
                log.debug("Dropping stale SSE emitter for {}: {}", recipientId, ex.getMessage());
                remove(recipientId, emitter);
            }
        }
    }

    public int activeConnections(UUID recipientId) {
        List<SseEmitter> list = emitters.get(recipientId);
        return list == null ? 0 : list.size();
    }

    private void remove(UUID recipientId, SseEmitter emitter) {
        emitters.computeIfPresent(recipientId, (id, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}
