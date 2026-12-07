package dev.citypulse.hotspots.geo.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonRawValue;

/**
 * GET /api/v1/geo/ntas/{ntaCode}. {@code geometry} is raw GeoJSON text
 * (ST_AsGeoJSON output) written verbatim into the response as a JSON object.
 */
public record NtaDetailResponse(
    String ntaCode,
    String ntaName,
    String borough,
    @JsonRawValue String geometry
) {}
