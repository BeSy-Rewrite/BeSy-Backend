package de.hs_esslingen.besy.documents;

/**
 * A committed change of a document. Delivered to the browsers watching that
 * order.
 */
public record DocumentEvent(long orderId, Type type, DocumentResponseDTO document) {
    public enum Type {
        UPSERT, DELETED
    }
}
