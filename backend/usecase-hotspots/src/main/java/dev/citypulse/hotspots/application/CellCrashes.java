package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.CrashPoint;
import dev.citypulse.kernel.Provenance;

import java.util.List;

/**
 * The result of a per-cell crash query: the page of crashes actually returned
 * ({@code crashes}, newest first, capped at {@code limit}), the {@code total}
 * number that matched the filters before the cap, and the provenance of the
 * published run the points came from (null when the cell has no published crash).
 */
public record CellCrashes(
    String cellId,
    int total,
    int returned,
    int limit,
    Provenance provenance,
    List<CrashPoint> crashes
) {}
