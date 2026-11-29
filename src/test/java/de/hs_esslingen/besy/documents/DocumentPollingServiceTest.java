package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

import de.hs_esslingen.besy.documents.paperless.PaperlessProperties;

@ExtendWith(MockitoExtension.class)
class DocumentPollingServiceTest {

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DocumentEventPublisher events;

    private PaperlessProperties properties;
    private DocumentPollingService service;

    @BeforeEach
    void setUp() {
        properties = new PaperlessProperties();
        properties.setPollInterval(Duration.ofSeconds(2));
        properties.setPollBatchSize(5);
        service = new DocumentPollingService(documentRepository, properties, events);
    }

    private static Document processing(long id, Long paperlessId, String taskId) {
        return Document.builder()
                .documentId(new DocumentId(7L, id))
                .comment("c")
                .createdAt(OffsetDateTime.now())
                .state(DocumentState.PROCESSING)
                .paperlessId(paperlessId)
                .paperlessTaskId(taskId)
                .uploadStartedAt(OffsetDateTime.now().minusHours(1))
                .build();
    }

    @Test
    void claimDue_returnsTargetsAndSetsLease() {
        Document due = processing(1, null, "task-1");
        when(documentRepository.lockDueForPolling(any(OffsetDateTime.class), eq(Limit.of(5))))
                .thenReturn(List.of(due));

        List<PollTarget> targets = service.claimDue();

        assertThat(targets).containsExactly(new PollTarget(7L, 1L, "task-1"));
        assertThat(due.getNextPollAt()).isAfter(OffsetDateTime.now());
    }

    @Test
    void failOverdue_timesOutDocumentsWithTask_andKeepsExistingLink() {
        Document slow = processing(1, 5L, "task-1");
        when(documentRepository.findOverdueWithTask(any())).thenReturn(List.of(slow));
        when(documentRepository.findOrphanedWithoutTask(any())).thenReturn(List.of());

        List<Document> failed = service.failOverdue();

        assertThat(failed).containsExactly(slow);
        assertThat(slow.getState()).isEqualTo(DocumentState.FAILED);
        assertThat(slow.getErrorCode()).isEqualTo(DocumentErrorCode.TIMEOUT);
        assertThat(slow.getResultMessage()).isEqualTo(DocumentPollingService.TIMEOUT_MESSAGE);
        assertThat(slow.getPaperlessTaskId()).isNull();
        assertThat(slow.getPaperlessId()).isEqualTo(5L);
        verify(events).changed(slow);
    }

    @Test
    void failOverdue_marksOrphanedReservationsAsInterrupted() {
        Document orphan = processing(2, null, null);
        when(documentRepository.findOverdueWithTask(any())).thenReturn(List.of());
        when(documentRepository.findOrphanedWithoutTask(any())).thenReturn(List.of(orphan));

        service.failOverdue();

        assertThat(orphan.getState()).isEqualTo(DocumentState.FAILED);
        assertThat(orphan.getErrorCode()).isEqualTo(DocumentErrorCode.UPLOAD_INTERRUPTED);
    }

    @Test
    void failOverdue_withNothingOverdue_returnsEmptyList() {
        when(documentRepository.findOverdueWithTask(any())).thenReturn(List.of());
        when(documentRepository.findOrphanedWithoutTask(any())).thenReturn(List.of());

        assertThat(service.failOverdue()).isEmpty();
    }
}
