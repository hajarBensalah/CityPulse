package dev.citypulse.hotspots.geo.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonRawValue;

import java.util.List;

/**
 * A GeoJSON FeatureCollection for GET /api/v1/geo/cells. Each feature's
 * geometry is the raw ST_AsGeoJSON text of the H3 cell boundary; properties
 * carry cellId and the (nullable) nta/borough.
 */
public record FeatureCollectionResponse(
    String type,
    List<Feature> features
) {
    public static FeatureCollectionResponse of(List<Feature> features) {
        return new FeatureCollectionResponse("FeatureCollection", features);
    }

    public record Feature(
        String type,
        @JsonRawValue String geometry,
        CellProperties properties
    ) {
        public static Feature of(String geometry, CellProperties properties) {
            return new Feature("Feature", geometry, properties);
        }
    }

    public record CellProperties(
        String cellId,
        String ntaCode,
        String borough
    ) {}
}
