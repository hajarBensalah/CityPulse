package dev.citypulse.hotspots.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonRawValue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * GET /api/v1/hotspots/clusters as a GeoJSON FeatureCollection. Each feature's
 * geometry is the raw ST_AsGeoJSON cluster boundary; properties carry the
 * cluster id, window, cell count and the published-run provenance.
 */
public record ClustersResponse(
    String type,
    List<Feature> features
) {
    public static ClustersResponse of(List<Feature> features) {
        return new ClustersResponse("FeatureCollection", features);
    }

    public record Feature(
        String type,
        @JsonRawValue String geometry,
        ClusterProperties properties
    ) {
        public static Feature of(String geometry, ClusterProperties properties) {
            return new Feature("Feature", geometry, properties);
        }
    }

    public record ClusterProperties(
        String clusterId,
        String timeWindow,
        String variable,
        int nCells,
        UUID runId,
        OffsetDateTime publishedAt
    ) {}
}
