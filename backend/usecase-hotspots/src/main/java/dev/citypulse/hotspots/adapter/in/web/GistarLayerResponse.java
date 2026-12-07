package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.kernel.Provenance;

import java.util.List;

/**
 * GET /api/v1/hotspots/gistar/layer. The whole Gi* family for one
 * (window, variable), compact enough to colour a map: each cell is just its id,
 * z-score, raw p-value, the family-wide Benjamini-Hochberg {@code significant}
 * flag and the derived {@code hotspot} (z &gt; 0 AND significant) — no geometry
 * (the client rebuilds H3 boundaries from the id) and no pagination.
 * {@code totalTests} is the family size. Field names on {@code cells} are kept
 * short ({@code z}, {@code p}) because the array can hold ~7.6 k entries.
 */
public record GistarLayerResponse(
    String window,
    String variable,
    int totalTests,
    Provenance provenance,
    List<Cell> cells
) {
    public record Cell(
        String cellId,
        double z,
        double p,
        boolean significant,
        boolean hotspot
    ) {}
}
