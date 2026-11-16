package de.hs_esslingen.besy.dtos.request;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * DTO for {@link de.hs_esslingen.besy.models.Order}
 * This DTO is used for patching an existing order.
 */
@Getter
@SuperBuilder
@Jacksonized
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class OrderPatchDTO extends OrderBaseDTO {
    private final String contentDescription;
}
