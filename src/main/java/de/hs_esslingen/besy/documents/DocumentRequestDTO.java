package de.hs_esslingen.besy.documents;

import java.io.Serializable;
import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;
import lombok.Value;

/**
 * Request DTO for {@link de.hs_esslingen.besy.documents.Document}
 */
@Value
public class DocumentRequestDTO implements Serializable {

    LocalDate documentDate;
    @NotNull
    String comment;

    Long paperlessId;
}
