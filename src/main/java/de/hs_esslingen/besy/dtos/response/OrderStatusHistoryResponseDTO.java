package de.hs_esslingen.besy.dtos.response;

import java.io.Serializable;
import java.time.LocalDateTime;

import de.hs_esslingen.besy.enums.OrderStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Value;

/**
 * DTO for {@link de.hs_esslingen.besy.models.OrderStatusHistory}
 */
@Value
public class OrderStatusHistoryResponseDTO implements Serializable {
    @NotNull
    OrderStatus status;
    @NotNull
    LocalDateTime timestamp;
}
