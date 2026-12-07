package dev.citypulse.hotspots.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonRawValue;
import dev.citypulse.kernel.Provenance;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * GeoJSON FeatureCollection for GET /api/v1/hotspots/cells/{id}/crashes. Each
 * feature is one crash (its point geometry is the raw {@code ST_AsGeoJSON} text).
 * {@code total} is how many crashes matched the filters before the page cap;
 * {@code returned} is how many features are in this response ({@code <= limit}).
 */
public record CellCrashesResponse(
    String type,
    String cellId,
    int total,
    int returned,
    int limit,
    Provenance provenance,
    List<Feature> features
) {
    public static CellCrashesResponse of(String cellId, int total, int returned, int limit,
                                         Provenance provenance, List<Feature> features) {
        return new CellCrashesResponse("FeatureCollection", cellId, total, returned, limit,
                provenance, features);
    }

    public record Feature(
        String type,
        @JsonRawValue String geometry,
        CrashProperties properties
    ) {
        public static Feature of(String geometry, CrashProperties properties) {
            return new Feature("Feature", geometry, properties);
        }
    }

    public record CrashProperties(
        String collisionId,
        LocalDate crashDate,
        LocalTime crashTime,
        String severity,
        int nKilled,
        int nInjured,
        int nPedInjured,
        int nCycInjured,
        int nMotoInjured,
        String onStreet,
        String crossStreet,
        String factor1,
        String vehicleType1
    ) {}
}
