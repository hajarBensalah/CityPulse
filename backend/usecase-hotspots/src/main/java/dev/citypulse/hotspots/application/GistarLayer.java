package dev.citypulse.hotspots.application;

import dev.citypulse.kernel.Provenance;

import java.util.List;

/**
 * The full, unranked Gi* family for a (window, variable) pair — everything a map
 * choropleth needs, with no geometry and no page-size cap. Unlike
 * {@link GistarRanking} this is not sorted or limited: it is the complete set of
 * scored cells, each already carrying the family-wide Benjamini-Hochberg
 * {@code significant} flag and the derived {@code hotspot} (z &gt; 0 AND
 * significant). {@code totalTests} is the family size (== {@code cells.size()}).
 */
public record GistarLayer(
    String window,
    String variable,
    int totalTests,
    Provenance provenance,
    List<Cell> cells
) {
    public record Cell(
        String cellId,
        double zScore,
        double pValue,
        boolean significant,
        boolean hotspot
    ) {}
}
