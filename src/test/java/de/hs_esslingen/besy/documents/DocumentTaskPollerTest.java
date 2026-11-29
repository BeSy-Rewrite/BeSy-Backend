package de.hs_esslingen.besy.documents;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.hs_esslingen.besy.documents.paperless.PaperlessClient;
import de.hs_esslingen.besy.documents.paperless.PaperlessTask;
import de.hs_esslingen.besy.documents.paperless.PaperlessUnavailableException;

@ExtendWith(MockitoExtension.class)
class DocumentTaskPollerTest {

    private static final PollTarget T1 = new PollTarget(7L, 1L, "task-1");
    private static final PollTarget T2 = new PollTarget(7L, 2L, "task-2");

    @Mock
    private DocumentPollingService polling;
    @Mock
    private DocumentStateService states;
    @Mock
    private PaperlessClient paperless;

    @InjectMocks
    private DocumentTaskPoller poller;

    private void due(PollTarget... targets) {
        when(polling.claimDue()).thenReturn(List.of(targets));
    }

    private void task(PollTarget target, String status, String result, String related) {
        when(paperless.findTask(target.taskId()))
                .thenReturn(Optional.of(new PaperlessTask(target.taskId(), status, result, related)));
    }

    @Test
    void success_completesWithPaperlessDocumentId() {
        due(T1);
        task(T1, "SUCCESS", "Success. New document id 60 created", "60");

        poller.poll();

        verify(states).complete(7L, 1L, "task-1", 60L);
    }

    @Test
    void pending_andUnknownTask_changeNothing() {
        due(T1, T2);
        task(T1, "STARTED", null, null);
        when(paperless.findTask("task-2")).thenReturn(Optional.empty());

        poller.poll();

        verifyNoInteractions(states);
    }

    @Test
    void realInputFileError_failsAsUnreadable() {
        due(T1);
        task(T1, "FAILURE", "kaputt.pdf: Error occurred while consuming document kaputt.pdf: InputFileError: ", null);

        poller.poll();

        verify(states).fail(eq(7L), eq(1L), eq("task-1"), eq(DocumentErrorCode.UNREADABLE), // NOSONAR: it fails
                                                                                            // otherwise
                eq("kaputt.pdf: Error occurred while consuming document kaputt.pdf: InputFileError:"));
    }

    @Test
    void duplicate_withReachableDocument_linksIt() {
        due(T1);
        task(T1, "FAILURE", "Not consuming a.pdf: It is a duplicate of a (#56).", "56");
        when(paperless.documentExists(56L)).thenReturn(true);

        poller.poll();

        verify(states).complete(7L, 1L, "task-1", 56L);
        verify(states, never()).fail(anyLong(), anyLong(), anyString(), org.mockito.ArgumentMatchers.any(),
                anyString());
    }

    @Test
    void duplicate_ofTrashedDocument_failsAsDuplicateInTrash() {
        String real = "luna.pdf: Not consuming luna.pdf: It is a duplicate of luna (#71). "
                + "Note: existing document is in the trash.";
        due(T1);
        task(T1, "FAILURE", real, "71");
        when(paperless.documentExists(71L)).thenReturn(false);

        poller.poll();

        verify(states).fail(eq(7L), eq(1L), eq("task-1"), eq(DocumentErrorCode.DUPLICATE_IN_TRASH), eq(real));
        verify(states, never()).complete(anyLong(), anyLong(), anyString(), anyLong());
    }

    @Test
    void duplicate_ofUnreachableDocumentWithoutTrashNote_failsAsPlainDuplicate() {
        due(T1);
        task(T1, "FAILURE", "Not consuming a.pdf: It is a duplicate of a (#56).", "56");
        when(paperless.documentExists(56L)).thenReturn(false);

        poller.poll();

        verify(states).fail(eq(7L), eq(1L), eq("task-1"), eq(DocumentErrorCode.DUPLICATE), anyString());
    }

    @Test
    void paperlessDownForOneDocument_doesNotStopTheOthers() {
        due(T1, T2);
        when(paperless.findTask("task-1")).thenThrow(new PaperlessUnavailableException());
        task(T2, "SUCCESS", "Success. New document id 61 created", "61");

        poller.poll();

        verify(states).complete(7L, 2L, "task-2", 61L);
    }

    @Test
    void failureOfTheClaimStep_isSwallowed_soTheSchedulerKeepsRunning() {
        when(polling.claimDue()).thenThrow(new IllegalStateException("db down"));

        assertDoesNotThrow(() -> poller.poll());
    }
}
