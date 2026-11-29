package de.hs_esslingen.besy.documents;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import lombok.extern.slf4j.Slf4j;

/**
 * Keeps the open event streams, grouped by order, and pushes committed document
 * changes to them. In-memory on purpose: BeSy runs as a single instance. For
 * several instances this would need a shared broker (e.g. Postgres
 * LISTEN/NOTIFY).
 */
@Slf4j
@Component
public class DocumentEventHub {

    static final String EVENT_READY = "ready";
    static final String EVENT_DOCUMENT = "document";
    static final String EVENT_DELETED = "document-deleted";
    private static final long RECONNECT_MILLIS = 3000;

    private final Map<Long, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private Duration timeout = Duration.ofMinutes(30);

    /**
     * The browser reconnects automatically after the timeout; it only bounds zombie
     * connections.
     */
    @Value("${besy.documents.sse-timeout:30m}")
    void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }

    protected SseEmitter createEmitter() {
        return new SseEmitter(timeout.toMillis());
    }

    /**
     * Registers first, then announces readiness, so the client cannot miss events
     * between "ready" and its list request.
     */
    public SseEmitter subscribe(long orderId) {
        SseEmitter emitter = createEmitter();
        emitters.compute(orderId, (id, set) -> {
            Set<SseEmitter> target = set != null ? set : ConcurrentHashMap.newKeySet();
            target.add(emitter);
            return target;
        });
        emitter.onCompletion(() -> remove(orderId, emitter));
        emitter.onTimeout(() -> remove(orderId, emitter));
        emitter.onError(e -> remove(orderId, emitter));
        send(orderId, emitter, SseEmitter.event().name(EVENT_READY).data("ok").reconnectTime(RECONNECT_MILLIS));
        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDocumentEvent(DocumentEvent event) {
        Set<SseEmitter> targets = emitters.get(event.orderId());
        if (targets == null) {
            return;
        }
        String name = event.type() == DocumentEvent.Type.DELETED ? EVENT_DELETED : EVENT_DOCUMENT;
        for (SseEmitter emitter : targets) {
            send(event.orderId(), emitter,
                    SseEmitter.event().name(name).data(event.document(), MediaType.APPLICATION_JSON));
        }
    }

    /**
     * A comment line: invisible for the client, but keeps proxies open and detects
     * dead connections.
     */
    @Scheduled(fixedRate = 20_000)
    public void heartbeat() {
        emitters.forEach((orderId, set) -> set
                .forEach(emitter -> send(orderId, emitter, SseEmitter.event().comment("keepalive"))));
    }

    int subscriberCount(long orderId) {
        Set<SseEmitter> set = emitters.get(orderId);
        return set == null ? 0 : set.size();
    }

    private void send(long orderId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | RuntimeException e) {
            // client went away; one dead connection must never affect the others
            remove(orderId, emitter);
            emitter.completeWithError(e);
        }
    }

    private void remove(long orderId, SseEmitter emitter) {
        emitters.computeIfPresent(orderId, (id, set) -> {
            set.remove(emitter);
            return set.isEmpty() ? null : set;
        });
    }
}
