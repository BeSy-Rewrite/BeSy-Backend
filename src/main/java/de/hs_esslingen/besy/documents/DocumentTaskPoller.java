package de.hs_esslingen.besy.documents;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import de.hs_esslingen.besy.documents.paperless.PaperlessClient;
import de.hs_esslingen.besy.documents.paperless.PaperlessTask;
import de.hs_esslingen.besy.documents.paperless.PaperlessTaskInterpreter;
import de.hs_esslingen.besy.documents.paperless.PaperlessTaskInterpreter.Outcome;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Resolves the Paperless consume tasks of documents in state PROCESSING in the
 * background, so that no HTTP request has to wait for Paperless.
 *
 * <p>
 * One failing document or a Paperless outage never stops the cycle; the next
 * tick simply tries again. Results are only written if the task id still
 * matches (see {@link DocumentStateService#complete}), so a late answer cannot
 * overwrite a newer user action.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "paperless.api.poll-enabled", havingValue = "true", matchIfMissing = true)
public class DocumentTaskPoller {

    private final DocumentPollingService polling;
    private final DocumentStateService states;
    private final PaperlessClient paperless;

    @Scheduled(fixedDelayString = "#{@paperlessProperties.pollInterval.toMillis()}")
    public void poll() {
        try {
            List<PollTarget> targets = polling.claimDue();
            targets.forEach(this::processSafely);
            polling.failOverdue().forEach(d -> log.warn("Document {}/{} failed: {}",
                    d.getDocumentId().getOrderId(), d.getDocumentId().getId(), d.getErrorCode()));
        } catch (RuntimeException e) {
            log.error("Document poll cycle failed", e);
        }
    }

    private void processSafely(PollTarget target) {
        try {
            process(target);
        } catch (RuntimeException e) {
            // PaperlessUnavailableException is already logged by the client
            log.debug("Polling document {}/{} did not finish this cycle: {}", target.orderId(), target.documentId(),
                    e.toString());
        }
    }

    private void process(PollTarget t) {
        Optional<PaperlessTask> task = paperless.findTask(t.taskId());
        if (task.isEmpty()) {
            return; // Paperless does not know the task (yet): still pending, the timeout will catch
                    // real problems
        }
        switch (PaperlessTaskInterpreter.interpret(task.get())) {
            case Outcome.Pending e -> {
                // nothing to do, the lease makes the next cycle ask again
            }
            case Outcome.Succeeded(var documentId) ->
                states.complete(t.orderId(), t.documentId(), t.taskId(), documentId);
            case Outcome.DuplicateOf(var existingDocumentId, var message) ->
                resolveDuplicate(t, new Outcome.DuplicateOf(existingDocumentId, message));
            case Outcome.Failed(var errorCode, var message) ->
                states.fail(t.orderId(), t.documentId(), t.taskId(), errorCode, message);
        }
    }

    /**
     * The same file already exists in Paperless: link it, as long as that document
     * is actually reachable (it may have been moved to the trash in the meantime).
     */
    private void resolveDuplicate(PollTarget t, Outcome.DuplicateOf duplicate) {
        if (paperless.documentExists(duplicate.existingDocumentId())) {
            states.complete(t.orderId(), t.documentId(), t.taskId(), duplicate.existingDocumentId());
            return;
        }
        // Paperless appends "Note: existing document is in the trash." (verified on
        // 2.19.2)
        DocumentErrorCode code = duplicate.message().toLowerCase(Locale.ROOT).contains("in the trash")
                ? DocumentErrorCode.DUPLICATE_IN_TRASH
                : DocumentErrorCode.DUPLICATE;
        states.fail(t.orderId(), t.documentId(), t.taskId(), code, duplicate.message());
    }
}
