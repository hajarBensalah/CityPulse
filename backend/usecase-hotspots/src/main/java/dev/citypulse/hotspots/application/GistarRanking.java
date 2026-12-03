package dev.citypulse.hotspots.application;

import dev.citypulse.kernel.Provenance;

import java.util.List;

/**
 * Result of ranking Gi* cells for a (window, variable) family: the applied
 * alpha, the family size {@code totalTests} (the number of tests the BH
 * correction ran over — independent of any borough filter or limit), the
 * published-run provenance, and the ranked cells.
 */
public record GistarRanking(
    String window,
    String variable,
    double alpha,
    int totalTests,
    Provenance provenance,
    List<RankedCell> cells
) {
    /** A single ranked, corrected Gi* cell. {@code rank} is 1-based over the returned cells. */
    public record RankedCell(
        String cellId,
        String borough,
        double zScore,
        double pValue,
        boolean significant,
        int rank
    ) {}
}
