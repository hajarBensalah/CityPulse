package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.hotspots.application.CellSummary;
import dev.citypulse.kernel.Provenance;

import java.time.LocalDate;
import java.util.List;

/**
 * Response for GET /api/v1/hotspots/cells/{id}/summary. A flat, UI-shaped view of
 * {@link CellSummary}: identity + resolved window, NTA/borough, totals, severity
 * split, victim breakdown, top factors/streets, the 24-hour and 7-day
 * distributions, the Gi* standing and provenance.
 */
public record CellSummaryResponse(
    String cellId,
    String window,
    String variable,
    LocalDate from,
    LocalDate to,
    boolean rangeResolved,
    String ntaCode,
    String ntaName,
    String borough,
    int totalCrashes,
    Severity severity,
    Victims victims,
    List<LabelCount> topFactors,
    List<LabelCount> topStreets,
    int[] hourOfDay,
    int[] weekday,
    Gistar gistar,
    Provenance provenance
) {
    public record Severity(int fatal, int injury, int noInjury) {}

    public record Victims(int killed, int injured, int pedInjured, int cycInjured, int motoInjured) {}

    public record LabelCount(String label, int count) {}

    public record Gistar(
        boolean hasData,
        Double zScore,
        Double pValue,
        Boolean significant,
        Boolean hotspot,
        Integer rank,
        int totalTests,
        double alpha
    ) {}

    public static CellSummaryResponse of(CellSummary s) {
        return new CellSummaryResponse(
                s.cellId(), s.window(), s.variable(), s.from(), s.to(), s.rangeResolved(),
                s.ntaCode(), s.ntaName(), s.borough(), s.totalCrashes(),
                new Severity(s.severity().fatal(), s.severity().injury(), s.severity().noInjury()),
                new Victims(s.victims().killed(), s.victims().injured(), s.victims().pedInjured(),
                        s.victims().cycInjured(), s.victims().motoInjured()),
                s.topFactors().stream().map(f -> new LabelCount(f.label(), f.count())).toList(),
                s.topStreets().stream().map(f -> new LabelCount(f.label(), f.count())).toList(),
                s.hourOfDay(), s.weekday(),
                new Gistar(s.gistar().hasData(), s.gistar().zScore(), s.gistar().pValue(),
                        s.gistar().significant(), s.gistar().hotspot(), s.gistar().rank(),
                        s.gistar().totalTests(), s.gistar().alpha()),
                s.provenance());
    }
}
