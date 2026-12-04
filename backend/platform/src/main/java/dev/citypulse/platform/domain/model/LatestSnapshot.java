package dev.citypulse.platform.domain.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * The source_snapshot of the run currently published for a given source
 * (contract v1.1, Decision 6), as returned by the port. The snapshot of a
 * SUCCESS run that published nothing is never returned here.
 */
public record LatestSnapshot(
    String source,
    OffsetDateTime retrievedAt,
    LocalDate dataAsOf
) {}
