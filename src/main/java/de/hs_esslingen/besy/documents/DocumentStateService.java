package de.hs_esslingen.besy.documents;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.exceptions.ConflictException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.repositories.OrderRepository;
import lombok.RequiredArgsConstructor;

/**
 * All writing state transitions of a document. Every method is one short
 * transaction; Paperless is never called in here. Concurrent changes are
 * detected via {@code @Version} (-> HTTP 409).
 */
@Service
@RequiredArgsConstructor
public class DocumentStateService {

    static final Duration FIRST_POLL_DELAY = Duration.ofSeconds(2);

    private final DocumentRepository documentRepository;
    private final OrderRepository orderRepository;
    private final DocumentMapper documentMapper;

    // ----------------------------------------------------- metadata and linking

    /**
     * @param linkedPaperlessId already validated against Paperless, or {@code null}
     */
    @Transactional
    public Document create(Long orderId, DocumentRequestDTO dto, Long linkedPaperlessId) {
        // Locking the order row serializes ID assignment per order (like ItemService).
        orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new NotFoundException("Bestellung nicht gefunden."));

        long nextId = documentRepository.findMaxId(orderId).orElse(0L) + 1;

        Document document = documentMapper.toEntity(dto);
        document.setDocumentId(new DocumentId(orderId, nextId));
        document.setCreatedAt(now());
        document.setState(DocumentState.NONE);
        if (linkedPaperlessId != null) {
            document.setPaperlessId(linkedPaperlessId);
            applyLinked(document);
        }
        return documentRepository.saveAndFlush(document);
    }

    /**
     * A non-null {@code dto.paperlessId} links the document (already validated
     * against Paperless).
     */
    @Transactional
    public Document patch(Long orderId, Long documentId, DocumentUpdateDTO dto) {
        Document document = findActive(orderId, documentId);
        boolean link = dto.getPaperlessId() != null;
        if (link) {
            requireNotProcessing(document);
        }
        documentMapper.partialUpdate(document, dto);
        if (link) {
            document.setPaperlessId(dto.getPaperlessId());
            applyLinked(document);
        }
        return documentRepository.saveAndFlush(document);
    }

    /** Removes the link only. The Paperless document itself is never touched. */
    @Transactional
    public Document unlink(Long orderId, Long documentId) {
        Document document = findActive(orderId, documentId);
        requireNotProcessing(document);
        document.setPaperlessId(null);
        document.setState(DocumentState.NONE);
        clearProcessing(document);
        return documentRepository.saveAndFlush(document);
    }

    @Transactional
    public void delete(Long orderId, Long documentId) {
        Document document = findActive(orderId, documentId);
        document.setDeletedAt(now());
        documentRepository.saveAndFlush(document);
    }

    // ------------------------------------------------------------ upload flow

    /**
     * Claims the document for an upload. A second concurrent claim fails with 409.
     */
    @Transactional
    public Document reserve(Long orderId, Long documentId) {
        Document document = findActive(orderId, documentId);
        requireNotProcessing(document);
        document.setState(DocumentState.PROCESSING);
        document.setErrorCode(null);
        document.setResultMessage(null);
        document.setPaperlessTaskId(null);
        document.setNextPollAt(null);
        document.setUploadStartedAt(now());
        return documentRepository.saveAndFlush(document);
    }

    @Transactional
    public Document attachTask(Long orderId, Long documentId, String taskId) {
        Document document = findActive(orderId, documentId);
        if (document.getState() != DocumentState.PROCESSING || document.getPaperlessTaskId() != null) {
            throw new ConflictException("Der Upload-Zustand des Dokuments hat sich geändert.");
        }
        document.setPaperlessTaskId(taskId);
        document.setNextPollAt(now().plus(FIRST_POLL_DELAY));
        return documentRepository.saveAndFlush(document);
    }

    /**
     * The file already exists in Paperless (checksum match): link instead of
     * uploading.
     */
    @Transactional
    public Document linkExisting(Long orderId, Long documentId, long paperlessId) {
        Document document = findActive(orderId, documentId);
        document.setPaperlessId(paperlessId);
        applyLinked(document);
        return documentRepository.saveAndFlush(document);
    }

    /**
     * Undoes {@link #reserve} when the upload to Paperless did not happen. No-op
     * otherwise.
     */
    @Transactional
    public void revertReservation(Long orderId, Long documentId) {
        documentRepository.findActive(orderId, documentId)
                .filter(d -> d.getState() == DocumentState.PROCESSING && d.getPaperlessTaskId() == null)
                .ifPresent(d -> {
                    d.setState(d.getPaperlessId() != null ? DocumentState.COMPLETED : DocumentState.NONE);
                    clearProcessing(d);
                    documentRepository.saveAndFlush(d);
                });
    }

    // --------------------------------------------- results (used by the poller)

    /**
     * @return empty if the result is stale (document changed, deleted, other task)
     */
    @Transactional
    public Optional<Document> complete(Long orderId, Long documentId, String taskId, long paperlessId) {
        return documentRepository.findActive(orderId, documentId)
                .filter(d -> isAwaiting(d, taskId))
                .map(d -> {
                    d.setPaperlessId(paperlessId);
                    applyLinked(d);
                    return documentRepository.saveAndFlush(d);
                });
    }

    /**
     * Keeps an already linked {@code paperlessId}: a failed replacement does not
     * destroy the old link.
     */
    @Transactional
    public Optional<Document> fail(Long orderId, Long documentId, String taskId, DocumentErrorCode code,
            String message) {
        return documentRepository.findActive(orderId, documentId)
                .filter(d -> isAwaiting(d, taskId))
                .map(d -> {
                    d.setState(DocumentState.FAILED);
                    d.setErrorCode(code);
                    d.setResultMessage(message);
                    d.setPaperlessTaskId(null);
                    d.setNextPollAt(null);
                    d.setUploadStartedAt(null);
                    return documentRepository.saveAndFlush(d);
                });
    }

    // ---------------------------------------------------------------- helpers

    private Document findActive(Long orderId, Long documentId) {
        return documentRepository.findActive(orderId, documentId)
                .orElseThrow(() -> new NotFoundException("Dokument nicht gefunden."));
    }

    private static void requireNotProcessing(Document document) {
        if (document.getState() == DocumentState.PROCESSING) {
            throw new ConflictException(
                    "Für dieses Dokument läuft gerade eine Verarbeitung. Bitte warten Sie, bis sie abgeschlossen ist.");
        }
    }

    private static boolean isAwaiting(Document document, String taskId) {
        return document.getState() == DocumentState.PROCESSING && taskId != null
                && taskId.equals(document.getPaperlessTaskId());
    }

    private static void applyLinked(Document document) {
        document.setState(DocumentState.COMPLETED);
        document.setErrorCode(null);
        document.setResultMessage(null);
        clearProcessing(document);
    }

    private static void clearProcessing(Document document) {
        document.setErrorCode(null);
        document.setResultMessage(null);
        document.setPaperlessTaskId(null);
        document.setNextPollAt(null);
        document.setUploadStartedAt(null);
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
