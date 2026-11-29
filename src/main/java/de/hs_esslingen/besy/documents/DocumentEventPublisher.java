package de.hs_esslingen.besy.documents;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Publishes document changes. Must be called inside the writing transaction:
 * the hub only receives the event after that transaction committed.
 */
@Component
@RequiredArgsConstructor
public class DocumentEventPublisher {

    private final ApplicationEventPublisher publisher;
    private final DocumentMapper mapper;

    public void changed(Document document) {
        publish(DocumentEvent.Type.UPSERT, document);
    }

    public void deleted(Document document) {
        publish(DocumentEvent.Type.DELETED, document);
    }

    private void publish(DocumentEvent.Type type, Document document) {
        publisher.publishEvent(new DocumentEvent(document.getDocumentId().getOrderId(), type, mapper.toDto(document)));
    }
}
