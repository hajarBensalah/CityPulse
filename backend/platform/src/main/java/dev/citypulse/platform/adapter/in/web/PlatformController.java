package dev.citypulse.platform.adapter.in.web;

import dev.citypulse.platform.application.FreshnessResponse;
import dev.citypulse.platform.application.GetFreshnessUseCase;
import dev.citypulse.platform.application.GetLatestRunsUseCase;
import dev.citypulse.platform.domain.model.PipelineRunSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/platform")
@Tag(name = "Platform", description = "Pipeline monitoring endpoints")
public class PlatformController {

    private final GetLatestRunsUseCase getLatestRuns;
    private final GetFreshnessUseCase getFreshness;

    public PlatformController(GetLatestRunsUseCase getLatestRuns, GetFreshnessUseCase getFreshness) {
        this.getLatestRuns = getLatestRuns;
        this.getFreshness = getFreshness;
    }

    @GetMapping("/runs")
    @Operation(summary = "List latest pipeline runs", description = "Returns the most-recent pipeline runs ordered by start time descending.")
    public ResponseEntity<List<PipelineRunSummary>> getRuns(
            @RequestParam(required = false) String job,
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(getLatestRuns.execute(job, limit));
    }

    @GetMapping("/freshness")
    @Operation(summary = "Data freshness report",
               description = "Returns freshness status per data source, the published run per table, and a "
                       + "grid block with the live run, published time, grid version and H3 resolution for "
                       + "ref.nta and ref.h3_cell.")
    public ResponseEntity<FreshnessResponse> getFreshness() {
        return ResponseEntity.ok(getFreshness.execute());
    }
}
