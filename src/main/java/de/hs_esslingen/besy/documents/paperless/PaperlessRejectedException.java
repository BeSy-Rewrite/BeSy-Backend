package de.hs_esslingen.besy.documents.paperless;

import de.hs_esslingen.besy.documents.DocumentErrorCode;
import lombok.Getter;

/**
 * Paperless rejected the upload synchronously (HTTP 400), e.g. unsupported file
 * type.
 * The document state stays untouched; the caller answers with a 4xx and the
 * code.
 */
@Getter
public class PaperlessRejectedException extends RuntimeException {

    private final DocumentErrorCode errorCode;

    /** @param detail raw message from Paperless (for the detail line in the UI) */
    public PaperlessRejectedException(DocumentErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = errorCode;
    }
}
