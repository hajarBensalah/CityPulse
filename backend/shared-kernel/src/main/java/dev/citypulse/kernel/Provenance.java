package dev.citypulse.kernel;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Traces every API response back to the pipeline run that produced it.
 * Answers: "where did this number come from, and how fresh is it?"
 */
public record Provenance(
    UUID runId,
    OffsetDateTime publishedAt,
    LocalDate dataAsOf
) {}
