package de.hs_esslingen.besy.documents;

/** What the poller needs to ask Paperless about one document. */
public record PollTarget(long orderId, long documentId, String taskId) {
}
