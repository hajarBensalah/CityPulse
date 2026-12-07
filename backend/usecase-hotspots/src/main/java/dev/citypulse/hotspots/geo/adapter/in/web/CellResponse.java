package dev.citypulse.hotspots.geo.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonRawValue;

/**
 * GET /api/v1/geo/cells/{cellId}. {@code ntaCode}/{@code borough} are null
 * together for cells outside every NTA. {@code geometry} is raw GeoJSON text.
 */
public record CellResponse(
    String cellId,
    String ntaCode,
    String borough,
    String gridVersion,
    @JsonRawValue String geometry
) {}
