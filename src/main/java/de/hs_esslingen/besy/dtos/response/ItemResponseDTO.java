package de.hs_esslingen.besy.dtos.response;

import java.io.Serializable;
import java.math.BigDecimal;

import de.hs_esslingen.besy.enums.PreferredList;
import de.hs_esslingen.besy.enums.VatType;
import de.hs_esslingen.besy.models.Item;
import jakarta.validation.constraints.NotNull;
import lombok.Value;

/**
 * DTO for {@link Item}
 */
@Value
public class ItemResponseDTO implements Serializable {
    @NotNull
    Integer itemId;
    @NotNull
    String name;
    @NotNull
    BigDecimal pricePerUnit;
    @NotNull
    Long quantity;
    String quantityUnit;
    String articleId;
    String comment;
    @NotNull
    VatResponseDTO vat;
    PreferredList preferredList;
    String preferredListNumber;
    @NotNull
    VatType vatType;
}
