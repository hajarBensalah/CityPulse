package dev.citypulse.platform.adapter.in.web;

import dev.citypulse.platform.application.FreshnessResponse;
import dev.citypulse.platform.application.GetFreshnessUseCase;
import dev.citypulse.platform.application.GetLatestRunsUseCase;
import dev.citypulse.platform.domain.model.PipelineRunSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
    @Operation(summary = "List latest pipeline runs",
               description = "Most-recent pipeline runs ordered by start time descending. Optional 'job' filter "
                       + "(reference_geo, collisions, gistar, cluster); 'limit' defaults to 20. "
                       + "Example: /api/v1/platform/runs?job=collisions&limit=5")
    public ResponseEntity<List<PipelineRunSummary>> getRuns(
            @Parameter(description = "Job name filter", example = "collisions")
            @RequestParam(required = false) String job,
            @Parameter(description = "Max rows (newest first)", example = "20")
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(getLatestRuns.execute(job, limit));
    }

    @GetMapping("/freshness")
    @Operation(summary = "Data freshness report",
               description = "Freshness 'status' per data source (OK / STALE / UNKNOWN, STALE past "
                       + "citypulse.freshness.stale-threshold-days from dataAsOf), the live published run per "
                       + "table, and a grid block (live run, publishedAt, gridVersion, h3Resolution) for ref.nta "
                       + "and ref.h3_cell. No parameters. Example: /api/v1/platform/freshness")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Freshness report",
        content = @Content(schema = @Schema(implementation = FreshnessResponse.class),
            examples = @ExampleObject(value = """
                {
                  "sources": [
                    {"source": "nyc-collisions-h9gi-nx95", "retrievedAt": "2026-12-04T09:15:12.998152Z",
                     "dataAsOf": "2026-11-30", "status": "OK"},
                    {"source": "nyc-nta-9nt8-h7nd", "retrievedAt": "2026-12-04T09:08:57.387126Z",
                     "dataAsOf": null, "status": "UNKNOWN"}
                  ],
                  "publishedRuns": [
                    {"tableName": "hotspots.cell_month_fact", "runId": "cf31dd0e-37fa-4e5b-be2b-4307c4ac9799",
                     "publishedAt": "2026-12-04T09:20:30.346264Z"}
                  ],
                  "grid": [
                    {"tableName": "ref.h3_cell", "runId": "49393db0-0af3-4a73-8fd2-3f26693cfa3c",
                     "publishedAt": "2026-12-04T09:16:21.756045Z",
                     "gridVersion": "h3-4.1.1/nyc-bbox-v1", "h3Resolution": 9},
                    {"tableName": "ref.nta", "runId": "49393db0-0af3-4a73-8fd2-3f26693cfa3c",
                     "publishedAt": "2026-12-04T09:16:21.756045Z",
                     "gridVersion": "h3-4.1.1/nyc-bbox-v1", "h3Resolution": 9}
                  ]
                }"""))))
    public ResponseEntity<FreshnessResponse> getFreshness() {
        return ResponseEntity.ok(getFreshness.execute());
    }
}
