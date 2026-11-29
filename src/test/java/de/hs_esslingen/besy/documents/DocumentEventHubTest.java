package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class DocumentEventHubTest {

    /** Records what would be written to the browser. */
    static class RecordingEmitter extends SseEmitter {
        final List<Object> sent = new ArrayList<>();
        boolean broken;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (broken) {
                throw new IOException("Broken pipe");
            }
            builder.build().forEach(item -> sent.add(item.getData()));
        }

        String text() {
            return sent.stream().filter(String.class::isInstance).map(String.class::cast)
                    .reduce("", String::concat);
        }
    }

    private final List<RecordingEmitter> created = new ArrayList<>();
    private DocumentEventHub hub;

    @BeforeEach
    void setUp() {
        hub = new DocumentEventHub() {
            @Override
            protected SseEmitter createEmitter() {
                RecordingEmitter emitter = new RecordingEmitter();
                created.add(emitter);
                return emitter;
            }
        };
    }

    private static DocumentResponseDTO dto(long id) {
        return new DocumentResponseDTO(7L, id, null, "c", OffsetDateTime.now(), null, DocumentState.NONE, null, null,
                0L);
    }

    @Test
    void subscribe_announcesReady() {
        hub.subscribe(7L);

        assertThat(created.get(0).text()).contains("event:ready");
        assertThat(hub.subscriberCount(7L)).isEqualTo(1);
    }

    @Test
    void event_isDeliveredOnlyToSubscribersOfThatOrder() {
        hub.subscribe(7L);
        hub.subscribe(8L);
        DocumentResponseDTO dto = dto(1);

        hub.onDocumentEvent(new DocumentEvent(7L, DocumentEvent.Type.UPSERT, dto));

        assertThat(created.get(0).sent).contains(dto);
        assertThat(created.get(0).text()).contains("event:document");
        assertThat(created.get(1).sent).doesNotContain(dto);
    }

    @Test
    void deletion_usesItsOwnEventName() {
        hub.subscribe(7L);

        hub.onDocumentEvent(new DocumentEvent(7L, DocumentEvent.Type.DELETED, dto(1)));

        assertThat(created.get(0).text()).contains("event:document-deleted");
    }

    @Test
    void brokenConnection_isRemoved_andDoesNotAffectOthers() {
        hub.subscribe(7L);
        hub.subscribe(7L);
        created.get(0).broken = true;
        DocumentResponseDTO dto = dto(1);

        hub.onDocumentEvent(new DocumentEvent(7L, DocumentEvent.Type.UPSERT, dto));

        assertThat(hub.subscriberCount(7L)).isEqualTo(1);
        assertThat(created.get(1).sent).contains(dto);
    }

    @Test
    void heartbeat_reachesAllSubscribers() {
        hub.subscribe(7L);
        hub.subscribe(8L);

        hub.heartbeat();

        assertThat(created).allSatisfy(e -> assertThat(e.text()).contains(":keepalive"));
    }

    @Test
    void eventForOrderWithoutSubscribers_isIgnored() {
        hub.onDocumentEvent(new DocumentEvent(99L, DocumentEvent.Type.UPSERT, dto(1))); // must not throw
    }
}
