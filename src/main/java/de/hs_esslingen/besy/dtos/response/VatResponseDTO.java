package de.hs_esslingen.besy.dtos.response;

import java.io.Serializable;
import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import lombok.Value;

/**
 * DTO for {@link de.hs_esslingen.besy.models.Vat}
 */
@Value
public class VatResponseDTO implements Serializable {
    @NotNull
    BigDecimal value;
    @NotNull
    String description;
}
