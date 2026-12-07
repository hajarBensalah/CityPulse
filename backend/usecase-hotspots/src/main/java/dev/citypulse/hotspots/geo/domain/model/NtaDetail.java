package dev.citypulse.hotspots.geo.domain.model;

/**
 * A single NTA with its boundary as raw GeoJSON geometry text
 * (output of ST_AsGeoJSON). The web layer embeds it as a JSON object.
 */
public record NtaDetail(
    String ntaCode,
    String ntaName,
    String borough,
    String geometryGeoJson
) {}
