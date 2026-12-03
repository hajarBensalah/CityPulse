package dev.citypulse.platform.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One row from ops.published_run — which pipeline run is live for a table. */
public record PublishedRunEntry(
    String tableName,
    UUID runId,
    OffsetDateTime publishedAt
) {}
