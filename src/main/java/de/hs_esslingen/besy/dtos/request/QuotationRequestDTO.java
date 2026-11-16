package de.hs_esslingen.besy.dtos.request;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import lombok.Value;

/**
 * DTO for {@link de.hs_esslingen.besy.models.Quotation}
 */
@Value
public class QuotationRequestDTO implements Serializable {
    @NotNull
    String companyName;
    @NotNull
    String companyCity;

    // only required if hasQuote is true

    @Schema(nullable = true, description = "Only required if hasQuote = true")
    LocalDate quoteDate;
    @Schema(nullable = true, description = "Only required if hasQuote = true")
    BigDecimal price;

    /**
     * true = real quote, false = reference only.
     */
    @NotNull
    Boolean hasQuote;

    @JsonIgnore
    @AssertTrue(message = "quoteDate and price are required if the supplier made a quote")
    public boolean isQuoteDataPresentIfQuoted() {
        return Boolean.FALSE.equals(hasQuote) || (quoteDate != null && price != null);
    }

    @JsonIgnore
    @AssertTrue(message = "quoteDate and price must be empty if the quotation is only a reference")
    public boolean isQuoteDataAbsentIfReference() {
        return Boolean.TRUE.equals(hasQuote) || (quoteDate == null && price == null);
    }
}
