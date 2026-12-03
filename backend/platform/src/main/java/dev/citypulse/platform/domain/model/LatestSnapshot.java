package dev.citypulse.platform.domain.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Most-recent source_snapshot entry for a given source, as returned by the port. */
public record LatestSnapshot(
    String source,
    OffsetDateTime retrievedAt,
    LocalDate dataAsOf
) {}
