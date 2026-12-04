package dev.citypulse.hotspots.domain.model;

import java.time.LocalDate;

/**
 * The resolved calendar range a named {@code time_window} covers, as first-of-month
 * dates (contract v1.2 G2). A year window spans Jan–Dec of that year; {@code last36m}
 * is the 36 months ending at the latest {@code COMPLETE} month of
 * {@code hotspots.month_completeness}, inclusive. When {@code last36m} cannot be
 * resolved (no published completeness data yet) {@code from} and {@code to} are null.
 */
public record WindowRange(
    String code,
    LocalDate from,
    LocalDate to
) {
    public boolean resolved() {
        return from != null && to != null;
    }
}
