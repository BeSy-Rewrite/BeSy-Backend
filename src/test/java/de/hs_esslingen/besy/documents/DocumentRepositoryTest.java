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
import org.springframework.test.context.ActiveProfiles;

import de.hs_esslingen.besy.PostgresTestContainerConfig;
import de.hs_esslingen.besy.enums.OrderStatus;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.repositories.OrderRepository;

@DataJpaTest
@Import(PostgresTestContainerConfig.class)
@AutoConfigureTestDatabase(replace = Replace.NONE)
@ActiveProfiles("test")
class DocumentRepositoryTest {

    @Autowired
    private DocumentRepository documentRepository;
    @Autowired
    private OrderRepository orderRepository;

    private long orderId;

    @BeforeEach
    void setUp() {
        Order order = new Order();
        order.setContentDescription("Test");
        order.setStatus(OrderStatus.IN_PROGRESS);
        order.setCreatedDate(LocalDateTime.now());
        orderId = orderRepository.saveAndFlush(order).getId();
    }

    @Test
    void maxId_isEmptyWithoutDocuments() {
        assertThat(documentRepository.findMaxId(orderId)).isEmpty();
    }

    @Test
    void maxId_includesSoftDeletedDocuments() {
        save(1, false);
        save(2, true);

        assertThat(documentRepository.findMaxId(orderId)).contains(2L);
    }

    @Test
    void activeQueries_ignoreSoftDeletedDocuments() {
        save(1, false);
        save(2, true);

        assertThat(documentRepository.findActiveByOrderId(orderId))
                .extracting(d -> d.getDocumentId().getId()).containsExactly(1L);
        assertThat(documentRepository.findActive(orderId, 2L)).isEmpty();
        assertThat(documentRepository.findActive(orderId, 1L)).isPresent();
    }

    @Test
    void version_startsAtZeroAndIncrementsOnUpdate() {
        Document document = save(1, false);
        assertThat(document.getVersion()).isZero();

        document.setComment("geändert");
        documentRepository.saveAndFlush(document);

        assertThat(document.getVersion()).isEqualTo(1L);
    }

    private Document save(long id, boolean deleted) {
        return documentRepository.saveAndFlush(Document.builder()
                .documentId(new DocumentId(orderId, id))
                .comment("c" + id)
                .createdAt(OffsetDateTime.now())
                .deletedAt(deleted ? OffsetDateTime.now() : null)
                .build());
    }
}
