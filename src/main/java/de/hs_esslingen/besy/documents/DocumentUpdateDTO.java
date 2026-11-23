package de.hs_esslingen.besy.documents;

import java.io.Serializable;
import java.time.LocalDate;

import lombok.Value;

/**
 * Update DTO for {@link de.hs_esslingen.besy.documents.Document}
 */
@Value
public class DocumentUpdateDTO implements Serializable {

    LocalDate documentDate;

    String comment;

    Long paperlessId;
}
