package dev.citypulse.hotspots.geo.adapter.in.web;

/** One row of GET /api/v1/geo/ntas (no geometry). */
public record NtaResponse(
    String ntaCode,
    String ntaName,
    String borough
) {}
