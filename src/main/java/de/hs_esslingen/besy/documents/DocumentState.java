package de.hs_esslingen.besy.documents;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum DocumentState {
    NONE,
    PROCESSING,
    COMPLETED,
    FAILED
}
