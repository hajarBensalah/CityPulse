package dev.citypulse.hotspots.domain.model;

import dev.citypulse.kernel.Provenance;

/**
 * One raw Getis-Ord Gi* result for a cell within a (time_window, variable)
 * family. {@code pValue} is the raw, uncorrected p-value from the gistar job;
 * multiple-comparison correction is applied by the backend. {@code borough} is
 * denormalized from ref.h3_cell and may be null (cell outside every NTA).
 */
public record GistarCell(
    String cellId,
    String borough,
    double zScore,
    double pValue,
    Provenance provenance
) {}
