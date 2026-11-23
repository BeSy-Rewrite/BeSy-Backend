package de.hs_esslingen.besy.documents;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentRepository extends JpaRepository<Document, DocumentId> {

    @Query("""
            select d from Document d
            where d.documentId.orderId = :orderId and d.deletedAt is null
            order by d.documentId.id
            """)
    List<Document> findActiveByOrderId(@Param("orderId") Long orderId);

    @Query("""
            select d from Document d
            where d.documentId.orderId = :orderId
              and d.documentId.id = :id
              and d.deletedAt is null
            """)
    Optional<Document> findActive(@Param("orderId") Long orderId, @Param("id") Long id);

    /**
     * Finds the maximum document ID for a given order.
     * 
     * @param orderId The ID of the order for which to find the maximum document ID.
     * @return The maximum document ID for the specified order, or {@code null} if
     *         no documents exist for that order.
     */
    @Query("select max(d.documentId.id) from Document d where d.documentId.orderId = :orderId")
    Optional<Long> findMaxId(@Param("orderId") Long orderId);
}
