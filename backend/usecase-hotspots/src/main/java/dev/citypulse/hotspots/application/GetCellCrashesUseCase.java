package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.CellNotFoundException;
import dev.citypulse.hotspots.domain.model.CrashPoint;
import dev.citypulse.hotspots.domain.port.CrashPointQueryPort;
import dev.citypulse.kernel.CellId;
import dev.citypulse.kernel.Provenance;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Lists the individual crashes inside one cell, newest first, filtered by an
 * optional date range and severity and capped to a page size. Reads only the
 * published run (via the cached per-cell fetch) and applies every filter in the
 * application layer so business logic stays out of SQL.
 */
@Service
public class GetCellCrashesUseCase {

    /** Severity labels allowed on {@code crash_point} (contract v1.3). */
    private static final Set<String> SEVERITIES = Set.of("fatal", "injury", "no_injury");

    private final CrashPointQueryPort port;
    private final int defaultLimit;
    private final int maxLimit;

    public GetCellCrashesUseCase(
            CrashPointQueryPort port,
            @Value("${citypulse.hotspots.crashes.default-limit:500}") int defaultLimit,
            @Value("${citypulse.hotspots.crashes.max-limit:2000}") int maxLimit) {
        this.port = port;
        this.defaultLimit = defaultLimit;
        this.maxLimit = maxLimit;
    }

    /**
     * @param rawCellId raw H3 id — validated here (bad format → 400)
     * @param from      optional inclusive lower crash-date bound
     * @param to        optional inclusive upper crash-date bound
     * @param severity  optional severity filter (fatal / injury / no_injury)
     * @param limit     optional page size (default and max from config)
     * @throws dev.citypulse.kernel.InvalidCellIdException bad cell id format (400)
     * @throws IllegalArgumentException                    bad severity or limit (400)
     * @throws CellNotFoundException                       cell absent from ref.h3_cell (404)
     */
    public CellCrashes execute(String rawCellId, LocalDate from, LocalDate to,
                               String severity, Integer limit) {
        CellId cellId = new CellId(rawCellId);
        int effectiveLimit = resolveLimit(limit);
        String sev = normaliseSeverity(severity);

        if (!port.cellExists(cellId.value())) {
            throw new CellNotFoundException(cellId.value());
        }

        List<CrashPoint> all = port.findCrashes(cellId.value());
        // Provenance is the same for every row of the published run; keep it even
        // when the filter empties the page.
        Provenance provenance = all.isEmpty() ? null : all.getFirst().provenance();

        List<CrashPoint> matched = all.stream()
                .filter(c -> from == null || !c.crashDate().isBefore(from))
                .filter(c -> to == null || !c.crashDate().isAfter(to))
                .filter(c -> sev == null || sev.equals(c.severity()))
                .toList();

        List<CrashPoint> page = matched.size() > effectiveLimit
                ? matched.subList(0, effectiveLimit)
                : matched;

        return new CellCrashes(cellId.value(), matched.size(), page.size(),
                effectiveLimit, provenance, page);
    }

    private int resolveLimit(Integer limit) {
        if (limit == null) {
            return defaultLimit;
        }
        if (limit <= 0 || limit > maxLimit) {
            throw new IllegalArgumentException(
                    "limit must be between 1 and " + maxLimit + " (got " + limit + ").");
        }
        return limit;
    }

    private static String normaliseSeverity(String severity) {
        if (severity == null || severity.isBlank()) {
            return null;
        }
        String s = severity.toLowerCase();
        if (!SEVERITIES.contains(s)) {
            throw new IllegalArgumentException(
                    "Unknown severity: " + severity + ". Must be one of fatal, injury, no_injury.");
        }
        return s;
    }
}
