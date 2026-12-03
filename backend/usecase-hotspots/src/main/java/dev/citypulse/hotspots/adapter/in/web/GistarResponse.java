package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.kernel.Provenance;

import java.util.List;

/**
 * GET /api/v1/hotspots/gistar. Ranked Gi* cells with the applied alpha and the
 * family size {@code totalTests} that BH correction ran over. {@code borough}
 * is nullable (cell outside every NTA).
 */
public record GistarResponse(
    String window,
    String variable,
    double alpha,
    int totalTests,
    Provenance provenance,
    List<Cell> cells
) {
    public record Cell(
        String cellId,
        String borough,
        double zScore,
        double pValue,
        boolean significant,
        int rank
    ) {}
}
