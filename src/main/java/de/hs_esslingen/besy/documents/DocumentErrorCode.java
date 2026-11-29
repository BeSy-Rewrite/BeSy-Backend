package de.hs_esslingen.besy.documents;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum DocumentErrorCode {
    DUPLICATE,
    DUPLICATE_IN_TRASH,
    ENCRYPTED,
    UNSUPPORTED_TYPE,
    UNREADABLE,
    TIMEOUT,
    UPLOAD_INTERRUPTED,
    UNKNOWN
}
