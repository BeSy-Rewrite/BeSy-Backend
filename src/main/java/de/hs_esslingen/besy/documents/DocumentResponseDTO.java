package de.hs_esslingen.besy.documents;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import jakarta.validation.constraints.NotNull;
import lombok.Value;

/**
 * Response DTO for {@link de.hs_esslingen.besy.documents.Document}
 */
@Value
public class DocumentResponseDTO implements Serializable {
    @NotNull
    long orderId;
    @NotNull
    long id;

    LocalDate documentDate;
    @NotNull
    String comment;
    @NotNull
    OffsetDateTime createdAt;
    Long paperlessId;
    @NotNull
    DocumentState state;

    /**
     * Only set when the document is in a failed state. The frontend maps the code
     * to a readable text.
     */
    DocumentErrorCode errorCode;
    /** Raw text from Paperless, only show as detail. */
    String resultMessage;

    /**
     * For the frontend: Events with a smaller version than the known one are
     * discarded.
     */
    @NotNull
    long version;
}
