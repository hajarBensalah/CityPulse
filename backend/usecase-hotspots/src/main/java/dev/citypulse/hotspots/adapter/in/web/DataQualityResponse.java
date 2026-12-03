package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.kernel.Provenance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record DataQualityResponse(
    String borough,
    Provenance provenance,
    List<UnlocatedEntry> unlocatedMonths,
    List<CompletenessEntry> monthCompleteness
) {
    public record UnlocatedEntry(
        String borough,
        LocalDate month,
        int nUnlocated,
        int nTotal,
        double unlocatedShare
    ) {}

    public record CompletenessEntry(
        LocalDate month,
        int nCrashes,
        BigDecimal baselineMedian,
        String status
    ) {}
}
