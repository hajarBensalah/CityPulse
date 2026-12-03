package dev.citypulse.platform.domain.port;

import dev.citypulse.platform.domain.model.PipelineRunSummary;

import java.util.List;

public interface PipelineRunQueryPort {

    /**
     * Returns the most-recent pipeline runs, ordered by started_at DESC.
     *
     * @param job   filter by job name, or {@code null} for all jobs
     * @param limit max number of rows to return (capped at 100 by the use case)
     */
    List<PipelineRunSummary> findLatestRuns(String job, int limit);
}
