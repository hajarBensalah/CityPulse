package dev.citypulse.hotspots.domain.model;

import dev.citypulse.kernel.Provenance;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * One located crash inside an H3 cell (contract {@code hotspots.crash_point},
 * v1.3). {@code geometryGeoJson} is the raw {@code ST_AsGeoJSON(geom)} text of the
 * point, embedded verbatim in the GeoJSON response. {@code crashTime} is null when
 * the source had no time of day. {@code severity} is one of {@code fatal},
 * {@code injury}, {@code no_injury} (same classes as {@code cell_month_fact}).
 */
public record CrashPoint(
    String collisionId,
    String cellId,
    LocalDate crashDate,
    LocalTime crashTime,
    String geometryGeoJson,
    String severity,
    int nKilled,
    int nInjured,
    int nPedInjured,
    int nCycInjured,
    int nMotoInjured,
    String onStreet,
    String crossStreet,
    String factor1,
    String vehicleType1,
    Provenance provenance
) {}
