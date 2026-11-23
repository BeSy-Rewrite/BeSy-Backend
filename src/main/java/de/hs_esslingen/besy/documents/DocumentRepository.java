package de.hs_esslingen.besy.documents;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DocumentRepository extends JpaRepository<Document, DocumentId> {
    List<Document> findAllByDocumentId_OrderIdAndDeletedAtIsNull(Long orderId);

    Optional<Document> findByDocumentId_OrderIdAndDocumentId_IdAndDeletedAtIsNull(Long orderId, Long documentId);

    Optional<Document> findFirstByDocumentId_OrderIdAndOrderByDocumentId_IdDesc(Long orderId);

    @Query("SELECT MAX(d.documentId.id) FROM Document d WHERE d.documentId.orderId = :orderId")
    Optional<Long> findMaxDocumentIdByDocumentId_OrderId(Long orderId);
}
