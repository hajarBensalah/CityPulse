package dev.citypulse.hotspots.domain.model;

/**
 * The geographic context of an H3 cell: its NTA (nullable for water/out-of-NTA
 * cells) and borough. Used to label the cell-detail panel.
 */
public record CellContext(
    String cellId,
    String ntaCode,
    String ntaName,
    String borough
) {}
