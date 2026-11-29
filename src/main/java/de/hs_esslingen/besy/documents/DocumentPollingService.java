package de.hs_esslingen.besy.documents;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.documents.paperless.PaperlessProperties;
import lombok.RequiredArgsConstructor;

/** The database side of the poller. Paperless is never called in here. */
@Service
@RequiredArgsConstructor
public class DocumentPollingService {

    static final String TIMEOUT_MESSAGE = "Paperless hat die Verarbeitung nicht in der erwarteten Zeit abgeschlossen. "
            + "Bitte laden Sie die Datei erneut hoch.";
    static final String INTERRUPTED_MESSAGE = "Der Upload wurde unterbrochen. Bitte laden Sie die Datei erneut hoch.";

    private final DocumentRepository documentRepository;
    private final PaperlessProperties properties;
    private final DocumentEventPublisher events; // neues drittes Feld, nach properties

    /** Locks the due documents and gives each a lease until the next cycle. */
    @Transactional
    public List<PollTarget> claimDue() {
        OffsetDateTime now = now();
        List<Document> due = documentRepository.lockDueForPolling(now, Limit.of(properties.getPollBatchSize()));
        OffsetDateTime lease = now.plus(properties.getPollInterval());
        due.forEach(d -> d.setNextPollAt(lease));
        return due.stream()
                .map(d -> new PollTarget(d.getDocumentId().getOrderId(), d.getDocumentId().getId(),
                        d.getPaperlessTaskId()))
                .toList();
    }

    /** Gives up on documents that have been waiting for too long. */
    @Transactional
    public List<Document> failOverdue() {
        OffsetDateTime now = now();
        List<Document> failed = new ArrayList<>();
        for (Document d : documentRepository.findOverdueWithTask(now.minus(properties.getProcessingTimeout()))) {
            failed.add(markFailed(d, DocumentErrorCode.TIMEOUT, TIMEOUT_MESSAGE));
        }
        for (Document d : documentRepository.findOrphanedWithoutTask(now.minus(properties.getOrphanTimeout()))) {
            failed.add(markFailed(d, DocumentErrorCode.UPLOAD_INTERRUPTED, INTERRUPTED_MESSAGE));
        }
        if (!failed.isEmpty()) {
            documentRepository.saveAllAndFlush(failed);
            failed.forEach(events::changed);
        }
        return failed;
    }

    /**
     * Keeps an already linked paperlessId: a failed replacement does not destroy
     * the old link.
     */
    private static Document markFailed(Document document, DocumentErrorCode code, String message) {
        document.setState(DocumentState.FAILED);
        document.setErrorCode(code);
        document.setResultMessage(message);
        document.setPaperlessTaskId(null);
        document.setNextPollAt(null);
        document.setUploadStartedAt(null);
        return document;
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
