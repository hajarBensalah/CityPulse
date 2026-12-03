package dev.citypulse.platform.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Lightweight view of one ops.pipeline_run row for the health dashboard. */
public record PipelineRunSummary(
    UUID runId,
    String job,
    String gitSha,
    String sparkVersion,
    String sedonaVersion,
    String methodVersion,
    String gridVersion,
    int h3Resolution,
    Integer rowsRead,
    Integer rowsValid,
    Integer rowsRejected,
    String status,
    String errorMessage,
    OffsetDateTime startedAt,
    OffsetDateTime finishedAt
) {}
