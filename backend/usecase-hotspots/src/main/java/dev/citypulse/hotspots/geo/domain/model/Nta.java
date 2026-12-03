package dev.citypulse.hotspots.geo.domain.model;

/** A Neighborhood Tabulation Area without geometry (list view). */
public record Nta(
    String ntaCode,
    String ntaName,
    String borough
) {}
