package de.hs_esslingen.besy.wrap;

import java.time.LocalDate;

/** Half-open range of creation dates: {@code from} is included, {@code to} is not. */
public record WrapPeriod(LocalDate from, LocalDate to) {
}
