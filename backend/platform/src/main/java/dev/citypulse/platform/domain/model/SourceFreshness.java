package dev.citypulse.platform.domain.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Per-source freshness status as computed by GetFreshnessUseCase. */
public record SourceFreshness(
    String source,
    OffsetDateTime retrievedAt,
    LocalDate dataAsOf,
    FreshnessStatus status
) {}
