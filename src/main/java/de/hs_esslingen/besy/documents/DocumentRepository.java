package de.hs_esslingen.besy.documents;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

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

        /**
         * Due PROCESSING documents with a task, locked with SKIP LOCKED so that no
         * second worker (or a later second instance) picks the same rows.
         * Must run inside a transaction.
         */
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2")) // -2 = SKIP LOCKED
        @Query("""
                        select d from Document d
                        where d.state = de.hs_esslingen.besy.documents.DocumentState.PROCESSING
                          and d.deletedAt is null
                          and d.paperlessTaskId is not null
                          and d.nextPollAt <= :now
                        order by d.nextPollAt
                        """)
        List<Document> lockDueForPolling(@Param("now") OffsetDateTime now, Limit limit);

        @Query("""
                        select d from Document d
                        where d.state = de.hs_esslingen.besy.documents.DocumentState.PROCESSING
                          and d.deletedAt is null
                          and d.paperlessTaskId is not null
                          and d.uploadStartedAt < :cutoff
                        """)
        List<Document> findOverdueWithTask(@Param("cutoff") OffsetDateTime cutoff);

        @Query("""
                        select d from Document d
                        where d.state = de.hs_esslingen.besy.documents.DocumentState.PROCESSING
                          and d.deletedAt is null
                          and d.paperlessTaskId is null
                          and d.uploadStartedAt < :cutoff
                        """)
        List<Document> findOrphanedWithoutTask(@Param("cutoff") OffsetDateTime cutoff);
}
