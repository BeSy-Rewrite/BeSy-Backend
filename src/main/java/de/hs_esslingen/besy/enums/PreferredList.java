package de.hs_esslingen.besy.enums;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
@Schema(enumAsRef = true)
public enum PreferredList {
    RZ("Rechenzentrum"),
    TA("Technische Abteilung");

    private final String description;
}
