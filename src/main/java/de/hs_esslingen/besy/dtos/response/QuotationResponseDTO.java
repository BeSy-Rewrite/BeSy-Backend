package de.hs_esslingen.besy.dtos.response;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Value;

/**
 * DTO for {@link de.hs_esslingen.besy.models.Quotation}
 */
@Value
public class QuotationResponseDTO implements Serializable {
    Short index;

    @NotNull
    boolean hasQuote;

    @Schema(nullable = true, description = "Only set if hasQuote = true")
    LocalDate quoteDate;
    @Schema(nullable = true, description = "Only set if hasQuote = true")
    BigDecimal price;

    @NotNull
    String companyName;
    @NotNull
    String companyCity;
}
