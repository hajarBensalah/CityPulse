package dev.citypulse.platform.domain.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One row from ops.published_run — which pipeline run is live for a table. */
public record PublishedRunEntry(
    String tableName,
    UUID runId,
    @Schema(description = "time of the last publish of this table")
    OffsetDateTime publishedAt
) {}
