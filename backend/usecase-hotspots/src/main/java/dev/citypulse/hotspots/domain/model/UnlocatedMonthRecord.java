package dev.citypulse.hotspots.domain.model;

import java.time.LocalDate;

/** One row from hotspots.unlocated_month. */
public record UnlocatedMonthRecord(
    String borough,
    LocalDate month,
    int nUnlocated,
    int nTotal
) {}
