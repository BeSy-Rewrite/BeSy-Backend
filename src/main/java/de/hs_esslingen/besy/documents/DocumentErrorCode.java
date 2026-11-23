package de.hs_esslingen.besy.documents;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum DocumentErrorCode {
    DUPLICATE,
    ENCRYPTED,
    UNSUPPORTED_TYPE,
    UNREADABLE,
    TIMEOUT,
    UPLOAD_INTERRUPTED,
    UNKNOWN
}
