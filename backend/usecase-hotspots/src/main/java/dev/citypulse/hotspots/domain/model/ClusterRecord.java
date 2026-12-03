package dev.citypulse.hotspots.domain.model;

import dev.citypulse.kernel.Provenance;

/**
 * A contiguous cluster of significant hotspot cells for one time window.
 * {@code geometryGeoJson} is the raw ST_AsGeoJSON text of the cluster boundary.
 */
public record ClusterRecord(
    String clusterId,
    String timeWindow,
    int nCells,
    String geometryGeoJson,
    Provenance provenance
) {}
