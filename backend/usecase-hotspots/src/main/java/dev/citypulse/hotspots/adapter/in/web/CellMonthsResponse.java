package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.kernel.DataNature;
import dev.citypulse.kernel.Provenance;

import java.time.LocalDate;
import java.util.List;

public record CellMonthsResponse(
    String cellId,
    DataNature nature,
    Provenance provenance,
    List<MonthEntry> months
) {
    public record MonthEntry(
        LocalDate month,
        int nFatal,
        int nInjury,
        int nNoInjury,
        int nCyclistHurt
    ) {}
}
