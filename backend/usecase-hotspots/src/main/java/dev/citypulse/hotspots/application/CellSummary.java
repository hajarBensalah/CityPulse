package dev.citypulse.hotspots.application;

import dev.citypulse.kernel.Provenance;

import java.time.LocalDate;
import java.util.List;

/**
 * A rich, read-only summary of one cell over a time window: totals, the severity
 * split, the victim breakdown, the top contributing factors and streets, the
 * hour-of-day and weekday distributions, the cell's NTA/borough and its Gi*
 * standing for the selected window+variable. All aggregates are over the
 * {@code crash_point} rows whose {@code crash_date} falls in the window.
 */
public record CellSummary(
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
    /** Mutually-exclusive crash classes, same rule as {@code cell_month_fact}. */
    public record Severity(int fatal, int injury, int noInjury) {}

    /** Persons hurt, summed over the window's crashes. */
    public record Victims(int killed, int injured, int pedInjured, int cycInjured, int motoInjured) {}

    /** A label (factor or street) with how many crashes carried it. */
    public record LabelCount(String label, int count) {}

    /**
     * The cell's Gi* standing for the selected window+variable, mirroring
     * {@link CellGistarResult}: {@code hasData} false means the cell is outside the
     * Gi* universe (stats null).
     */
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
}
