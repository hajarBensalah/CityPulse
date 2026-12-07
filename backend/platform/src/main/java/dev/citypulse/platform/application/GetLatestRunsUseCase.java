package dev.citypulse.platform.application;

import dev.citypulse.platform.domain.model.PipelineRunSummary;
import dev.citypulse.platform.domain.port.PipelineRunQueryPort;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GetLatestRunsUseCase {

    private static final int MAX_LIMIT = 100;

    private final PipelineRunQueryPort port;

    public GetLatestRunsUseCase(PipelineRunQueryPort port) {
        this.port = port;
    }

    public List<PipelineRunSummary> execute(String job, int limit) {
        return port.findLatestRuns(job, Math.min(limit, MAX_LIMIT));
    }
}
