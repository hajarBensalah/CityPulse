package dev.citypulse.hotspots.domain.model;

import dev.citypulse.kernel.DataNature;
import dev.citypulse.kernel.Provenance;

import java.time.LocalDate;

/** One row from hotspots.cell_month_fact, geometry-free, with provenance. */
public record CellMonthRecord(
    String cellId,
    LocalDate month,
    int nFatal,
    int nInjury,
    int nNoInjury,
    int nCyclistHurt,
    DataNature nature,
    Provenance provenance
) {}
