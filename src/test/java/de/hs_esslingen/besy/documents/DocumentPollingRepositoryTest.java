package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.test.context.ActiveProfiles;

import de.hs_esslingen.besy.PostgresTestContainerConfig;
import de.hs_esslingen.besy.enums.OrderStatus;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.repositories.OrderRepository;

@DataJpaTest
@Import(PostgresTestContainerConfig.class)
@AutoConfigureTestDatabase(replace = Replace.NONE)
@ActiveProfiles("test")
class DocumentPollingRepositoryTest {

    @Autowired
    private DocumentRepository documentRepository;
    @Autowired
    private OrderRepository orderRepository;

    private long orderId;
    private final OffsetDateTime now = OffsetDateTime.now();

    @BeforeEach
    void setUp() {
        Order order = new Order();
        order.setContentDescription("Test");
        order.setStatus(OrderStatus.IN_PROGRESS);
        order.setCreatedDate(LocalDateTime.now());
        orderId = orderRepository.saveAndFlush(order).getId();
    }

    private void save(long id, DocumentState state, String taskId, OffsetDateTime nextPoll,
            OffsetDateTime started, boolean deleted) {
        documentRepository.saveAndFlush(Document.builder()
                .documentId(new DocumentId(orderId, id))
                .comment("c")
                .createdAt(now)
                .state(state)
                .paperlessTaskId(taskId)
                .nextPollAt(nextPoll)
                .uploadStartedAt(started)
                .deletedAt(deleted ? now : null)
                .build());
    }

    @Test
    void lockDueForPolling_returnsOnlyDueProcessingDocumentsWithTask_inOrder_respectingLimit() {
        save(1, DocumentState.PROCESSING, "t1", now.minusSeconds(5), now, false); // due
        save(2, DocumentState.PROCESSING, "t2", now.minusSeconds(9), now, false); // due, earlier
        save(3, DocumentState.PROCESSING, "t3", now.plusSeconds(60), now, false); // lease running
        save(4, DocumentState.PROCESSING, null, now.minusSeconds(5), now, false); // no task
        save(5, DocumentState.COMPLETED, "t5", now.minusSeconds(5), now, false); // not processing
        save(6, DocumentState.PROCESSING, "t6", now.minusSeconds(5), now, true); // deleted

        assertThat(documentRepository.lockDueForPolling(now, Limit.of(10)))
                .extracting(d -> d.getDocumentId().getId()).containsExactly(2L, 1L);
        assertThat(documentRepository.lockDueForPolling(now, Limit.of(1)))
                .extracting(d -> d.getDocumentId().getId()).containsExactly(2L);
    }

    @Test
    void overdueQueries_separateDocumentsWithAndWithoutTask() {
        OffsetDateTime old = now.minusHours(1);
        save(1, DocumentState.PROCESSING, "t1", now, old, false); // overdue with task
        save(2, DocumentState.PROCESSING, null, null, old, false); // orphan
        save(3, DocumentState.PROCESSING, "t3", now, now, false); // recent
        save(4, DocumentState.PROCESSING, "t4", now, old, true); // deleted

        OffsetDateTime cutoff = now.minusMinutes(10);
        assertThat(documentRepository.findOverdueWithTask(cutoff))
                .extracting(d -> d.getDocumentId().getId()).containsExactly(1L);
        assertThat(documentRepository.findOrphanedWithoutTask(cutoff))
                .extracting(d -> d.getDocumentId().getId()).containsExactly(2L);
    }
}
