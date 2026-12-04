package dev.citypulse.hotspots.application;

import dev.citypulse.kernel.Provenance;

/**
 * Gi* result for a single cell within a (window, variable) family.
 *
 * <p>{@code hasData} distinguishes a known cell that the Gi* job actually scored
 * ({@code true}; stats populated) from a known cell that lies outside the Gi*
 * universe for this window/variable ({@code false}; stats null). An unknown cell
 * id never reaches this type — it is a 404 raised earlier.
 *
 * <p>{@code significant} is the Benjamini-Hochberg decision over the whole family
 * (two-sided). {@code hotspot} is the team's hotspot definition: {@code zScore > 0
 * AND significant}. {@code rank} is the cell's 1-based position over the full
 * family by z-score descending (cellId breaks ties). The nullable boxed fields are
 * all null when {@code hasData} is false.
 */
public record CellGistarResult(
    String cellId,
    String window,
    String variable,
    boolean hasData,
    double alpha,
    int totalTests,
    Double zScore,
    Double pValue,
    Boolean significant,
    Boolean hotspot,
    Integer rank,
    Provenance provenance
) {
    static CellGistarResult noData(
            String cellId, String window, String variable,
            double alpha, int totalTests, Provenance provenance) {
        return new CellGistarResult(cellId, window, variable, false,
                alpha, totalTests, null, null, null, null, null, provenance);
    }

    static CellGistarResult withData(
            String cellId, String window, String variable,
            double alpha, int totalTests, double zScore, double pValue,
            boolean significant, boolean hotspot, int rank, Provenance provenance) {
        return new CellGistarResult(cellId, window, variable, true,
                alpha, totalTests, zScore, pValue, significant, hotspot, rank, provenance);
    }
}
