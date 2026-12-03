package dev.citypulse.hotspots.domain.model;

import dev.citypulse.kernel.Provenance;

/**
 * A contiguous cluster of significant hotspot cells for one time window and
 * outcome {@code variable} (contract v1.1 / V9: PK is
 * (cluster_id, time_window, variable)). {@code geometryGeoJson} is the raw
 * ST_AsGeoJSON text of the cluster boundary.
 */
public record ClusterRecord(
    String clusterId,
    String timeWindow,
    String variable,
    int nCells,
    String geometryGeoJson,
    Provenance provenance
) {}
