package de.hs_esslingen.besy.repositories;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import de.hs_esslingen.besy.models.Invoice;

public interface InvoiceRepository extends JpaRepository<Invoice, String> {
    List<Invoice> findAllByOrderIdAndDeletedAtIsNull(Long orderId);

    boolean existsByIdAndDeletedAtIsNotNull(String id);

    boolean existsByIdAndDeletedAtIsNull(String id);
}
