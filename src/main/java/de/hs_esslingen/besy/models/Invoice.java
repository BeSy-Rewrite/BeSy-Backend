package de.hs_esslingen.besy.models;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "invoice")
@Builder
@AllArgsConstructor
@RequiredArgsConstructor
public class Invoice {
    @Id
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "cost_center_id", nullable = false, length = 20)
    private String costCenterId;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "price", nullable = false, precision = 8, scale = 2)
    private BigDecimal price;

    @Column(name = "date", nullable = false)
    private LocalDate date;

    @Column(name = "comment")
    private String comment;

    @Column(name = "created_date", nullable = false)
    private OffsetDateTime createdDate;

    @Column(name = "paperless_id", nullable = true)
    private Long paperlessId;

    @Column(name = "deleted_at", nullable = true)
    private OffsetDateTime deletedAt;

}
