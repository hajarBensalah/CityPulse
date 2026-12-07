package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.kernel.Provenance;

/**
 * GET /api/v1/hotspots/cells/{cellId}/gistar. Gi* stats for one cell.
 *
 * <p>{@code hasData=false} (with null stats) means the cell is a real grid cell
 * but was not scored for this window/variable — it lies outside the Gi* universe
 * (cells with an NTA or ≥1 crash). An unknown cell id is a 404 instead.
 * {@code significant} is the Benjamini-Hochberg decision; {@code hotspot} adds the
 * z &gt; 0 condition (z &gt; 0 AND significant).
 */
public record CellGistarResponse(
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
) {}
