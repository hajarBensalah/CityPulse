package dev.citypulse.hotspots.domain.model;

import dev.citypulse.kernel.Provenance;

import java.util.List;

/** Aggregated data-quality information for a borough (or all boroughs). */
public record DataQualityReport(
    String borough,
    List<UnlocatedMonthRecord> unlocatedMonths,
    List<MonthCompletenessRecord> monthCompleteness,
    Provenance provenance
) {}
