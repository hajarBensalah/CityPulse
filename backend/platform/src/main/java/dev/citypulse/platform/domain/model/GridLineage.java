package dev.citypulse.platform.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Grid provenance for a published reference table (ref.nta / ref.h3_cell):
 * which run is live and the grid it was built against. Sourced from
 * ops.published_run joined to ops.pipeline_run.
 */
public record GridLineage(
    String tableName,
    UUID runId,
    OffsetDateTime publishedAt,
    String gridVersion,
    int h3Resolution
) {}
