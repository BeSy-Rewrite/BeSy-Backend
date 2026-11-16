package de.hs_esslingen.besy.dtos.request;

import jakarta.validation.constraints.NotNull;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * DTO for {@link de.hs_esslingen.besy.models.Order}
 */
@Getter
@SuperBuilder
@Jacksonized
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class OrderRequestDTO extends OrderBaseDTO {
    @NotNull
    private final String contentDescription;
}
