package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.hotspots.application.CellGistarResult;
import dev.citypulse.hotspots.application.GetCellGistarUseCase;
import dev.citypulse.hotspots.application.GetCellMonthsUseCase;
import dev.citypulse.hotspots.application.GetClustersUseCase;
import dev.citypulse.hotspots.application.GetDataQualityUseCase;
import dev.citypulse.hotspots.application.GetGistarLayerUseCase;
import dev.citypulse.hotspots.application.GetGistarRankingUseCase;
import dev.citypulse.hotspots.application.GetWindowsUseCase;
import dev.citypulse.hotspots.application.GistarLayer;
import dev.citypulse.hotspots.application.GistarRanking;
import dev.citypulse.hotspots.domain.model.CellMonthRecord;
import dev.citypulse.hotspots.domain.model.DataQualityReport;
import dev.citypulse.kernel.DataNature;
import dev.citypulse.kernel.Month;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/hotspots")
@Tag(name = "Hotspots", description = "Accident hotspot read endpoints (raw data, no scoring)")
public class HotspotsController {

    private final GetCellMonthsUseCase getCellMonths;
    private final GetDataQualityUseCase getDataQuality;
    private final GetGistarRankingUseCase getGistarRanking;
    private final GetGistarLayerUseCase getGistarLayer;
    private final GetCellGistarUseCase getCellGistar;
    private final GetClustersUseCase getClusters;
    private final GetWindowsUseCase getWindows;

    public HotspotsController(GetCellMonthsUseCase getCellMonths, GetDataQualityUseCase getDataQuality,
                              GetGistarRankingUseCase getGistarRanking, GetGistarLayerUseCase getGistarLayer,
                              GetCellGistarUseCase getCellGistar, GetClustersUseCase getClusters,
                              GetWindowsUseCase getWindows) {
        this.getCellMonths = getCellMonths;
        this.getDataQuality = getDataQuality;
        this.getGistarRanking = getGistarRanking;
        this.getGistarLayer = getGistarLayer;
        this.getCellGistar = getCellGistar;
        this.getClusters = getClusters;
        this.getWindows = getWindows;
    }

    @GetMapping("/cells/{cellId}/months")
    @Operation(summary = "Monthly counts for one H3 cell",
               description = "Raw monthly crash counts for one H3 cell over an inclusive [from, to] month "
                       + "range (Nature=OBSERVED, no scoring). The facts are sparse: months with no crash in "
                       + "the cell are omitted, not returned as zero. An unknown but well-formed cell id yields "
                       + "200 with an empty 'months' array and null provenance; a malformed id is 400. "
                       + "Example: /api/v1/hotspots/cells/892a100d6bbffff/months?from=2024-01-01&to=2026-12-01")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Monthly counts (possibly empty)",
            content = @Content(schema = @Schema(implementation = CellMonthsResponse.class),
                examples = @ExampleObject(value = """
                    {
                      "cellId": "892a100d6bbffff",
                      "nature": "OBSERVED",
                      "provenance": {"runId": "cf31dd0e-37fa-4e5b-be2b-4307c4ac9799",
                                     "publishedAt": "2026-12-04T09:20:30.346264Z", "dataAsOf": "2026-11-30"},
                      "months": [
                        {"month": "2026-09-01", "nFatal": 0, "nInjury": 4, "nNoInjury": 13, "nCyclistHurt": 1},
                        {"month": "2026-10-01", "nFatal": 1, "nInjury": 3, "nNoInjury": 10, "nCyclistHurt": 0}
                      ]
                    }"""))),
        @ApiResponse(responseCode = "400", description = "Malformed cell id or non-ISO date (RFC 9457 ProblemDetail)",
            content = @Content(examples = @ExampleObject(value = """
                {"type": "about:blank", "title": "Invalid Cell ID", "status": 400,
                 "detail": "Cell id must be 15 lowercase hex chars: NOTACELL"}""")))
    })
    public ResponseEntity<CellMonthsResponse> getCellMonths(
            @Parameter(description = "Lowercase H3 res-9 cell id (15 hex chars)", example = "892a100d6bbffff")
            @PathVariable String cellId,
            @Parameter(description = "First month in range, inclusive (ISO date, any day; truncated to month)",
                       example = "2024-01-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "Last month in range, inclusive (ISO date)", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

        List<CellMonthRecord> records = getCellMonths.execute(cellId, Month.parse(from.toString()), Month.parse(to.toString()));

        List<CellMonthsResponse.MonthEntry> entries = records.stream()
                .map(r -> new CellMonthsResponse.MonthEntry(
                        r.month(), r.nFatal(), r.nInjury(), r.nNoInjury(), r.nCyclistHurt()))
                .toList();

        var provenance = records.isEmpty() ? null : records.getFirst().provenance();

        return ResponseEntity.ok(new CellMonthsResponse(cellId, DataNature.OBSERVED, provenance, entries));
    }

    @GetMapping("/data-quality")
    @Operation(summary = "Data quality report",
               description = "Unlocated-crash share per borough/month plus month-completeness flags. "
                       + "'unlocatedShare' = nUnlocated / nTotal (0 when nTotal is 0). Completeness "
                       + "'status' is COMPLETE or INCOMPLETE_MONTH (n_crashes < baseline_median * 0.5). "
                       + "The optional 'borough' filter (case-sensitive, matches the stored value incl. "
                       + "UNKNOWN) narrows the unlocated rows only; completeness is grid-wide. "
                       + "Example: /api/v1/hotspots/data-quality?borough=BROOKLYN")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Unlocated shares and completeness flags",
            content = @Content(schema = @Schema(implementation = DataQualityResponse.class),
                examples = @ExampleObject(value = """
                    {
                      "borough": "BROOKLYN",
                      "provenance": {"runId": "cf31dd0e-37fa-4e5b-be2b-4307c4ac9799",
                                     "publishedAt": "2026-12-04T09:20:30.346264Z", "dataAsOf": "2026-11-30"},
                      "unlocatedMonths": [
                        {"borough": "BROOKLYN", "month": "2026-10-01", "nUnlocated": 18, "nTotal": 940,
                         "unlocatedShare": 0.019}
                      ],
                      "monthCompleteness": [
                        {"month": "2026-10-01", "nCrashes": 8200, "baselineMedian": 9000.0, "status": "COMPLETE"},
                        {"month": "2026-11-01", "nCrashes": 300, "baselineMedian": 9000.0, "status": "INCOMPLETE_MONTH"}
                      ]
                    }""")))
    })
    public ResponseEntity<DataQualityResponse> getDataQuality(
            @Parameter(description = "Borough filter (MANHATTAN, BROOKLYN, QUEENS, BRONX, STATEN ISLAND, UNKNOWN)",
                       example = "BROOKLYN")
            @RequestParam(required = false) String borough) {

        DataQualityReport report = getDataQuality.execute(borough);

        List<DataQualityResponse.UnlocatedEntry> unlocated = report.unlocatedMonths().stream()
                .map(u -> new DataQualityResponse.UnlocatedEntry(
                        u.borough(), u.month(), u.nUnlocated(), u.nTotal(),
                        u.nTotal() == 0 ? 0.0 : (double) u.nUnlocated() / u.nTotal()))
                .toList();

        List<DataQualityResponse.CompletenessEntry> completeness = report.monthCompleteness().stream()
                .map(c -> new DataQualityResponse.CompletenessEntry(
                        c.month(), c.nCrashes(), c.baselineMedian(), c.status()))
                .toList();

        return ResponseEntity.ok(new DataQualityResponse(borough, report.provenance(), unlocated, completeness));
    }

    @GetMapping("/gistar")
    @Operation(summary = "Ranked Gi* hotspot cells",
               description = "Getis-Ord Gi* cells for a (window, variable) family, ranked by z-score "
                       + "descending (cellId breaks ties). Benjamini-Hochberg FDR correction is applied over "
                       + "the whole family at citypulse.hotspots.alpha (default 0.05); 'significant' reflects "
                       + "the corrected result and 'totalTests' is the family size. Optional borough filter "
                       + "(applied after correction, so 'totalTests' is unchanged) and 'limit' (default 100, "
                       + "max citypulse.hotspots.max-page-size=500; a larger limit or a non-positive one is a "
                       + "400). Example: /api/v1/hotspots/gistar?window=last36m&variable=n_fatal&limit=50")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Ranked cells for the family (may be empty)",
            content = @Content(schema = @Schema(implementation = GistarResponse.class),
                examples = @ExampleObject(name = "last36m / n_fatal (dev-seed)", value = """
                    {
                      "window": "last36m", "variable": "n_fatal", "alpha": 0.05, "totalTests": 15,
                      "provenance": {"runId": "b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1",
                                     "publishedAt": "2026-12-04T09:38:45.962597Z", "dataAsOf": "2026-11-19"},
                      "cells": [
                        {"cellId": "892a100ded7ffff", "borough": "BROOKLYN", "zScore": 3.6,
                         "pValue": 0.000318, "significant": true,  "rank": 1},
                        {"cellId": "892a100d16fffff", "borough": "BROOKLYN", "zScore": 3.1,
                         "pValue": 0.001936, "significant": true,  "rank": 2},
                        {"cellId": "892a100dec7ffff", "borough": "BROOKLYN", "zScore": -0.8,
                         "pValue": 0.423711, "significant": false, "rank": 15}
                      ]
                    }"""))),
        @ApiResponse(responseCode = "400",
            description = "Unknown window/variable/borough, or limit outside 1..max (RFC 9457 ProblemDetail)",
            content = @Content(examples = @ExampleObject(value = """
                {"type": "about:blank", "title": "Bad Request", "status": 400,
                 "detail": "limit 999 exceeds the maximum page size of 500."}""")))
    })
    public ResponseEntity<GistarResponse> getGistar(
            @Parameter(description = "Time window code", example = "last36m")
            @RequestParam String window,
            @Parameter(description = "Variable code", example = "n_fatal")
            @RequestParam String variable,
            @Parameter(description = "Borough filter, case-insensitive", example = "BROOKLYN")
            @RequestParam(required = false) String borough,
            @Parameter(description = "Max cells returned", example = "100")
            @RequestParam(required = false) Integer limit) {

        GistarRanking r = getGistarRanking.execute(window, variable, borough, limit);
        List<GistarResponse.Cell> cells = r.cells().stream()
                .map(c -> new GistarResponse.Cell(
                        c.cellId(), c.borough(), c.zScore(), c.pValue(), c.significant(), c.rank()))
                .toList();
        return ResponseEntity.ok(new GistarResponse(
                r.window(), r.variable(), r.alpha(), r.totalTests(), r.provenance(), cells));
    }

    @GetMapping("/gistar/layer")
    @Operation(summary = "Full Gi* family for a map layer",
               description = "The complete, unranked Gi* family for a (window, variable) pair — every scored "
                       + "cell of the window's universe (up to ~7,600 cells for the densest window), with no "
                       + "geometry and no pagination, so a choropleth can colour the whole family rather than "
                       + "just the top 500 that /gistar caps at. Each cell carries its z-score, raw p-value, "
                       + "the family-wide Benjamini-Hochberg 'significant' flag (same correction and alpha as "
                       + "/gistar) and the derived 'hotspot' (z>0 AND significant). Field names are short "
                       + "('z', 'p') to keep the payload compact; the client rebuilds each H3 boundary from "
                       + "the cell id. Read only from the published run and cached by run_id. "
                       + "Example: /api/v1/hotspots/gistar/layer?window=last36m&variable=n_fatal")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "The whole family (cells may be empty)",
            content = @Content(schema = @Schema(implementation = GistarLayerResponse.class),
                examples = @ExampleObject(name = "last36m / n_fatal (dev-seed)", value = """
                    {
                      "window": "last36m", "variable": "n_fatal", "totalTests": 15,
                      "provenance": {"runId": "b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1",
                                     "publishedAt": "2026-12-04T09:38:45.962597Z", "dataAsOf": "2026-11-19"},
                      "cells": [
                        {"cellId": "892a100ded7ffff", "z": 3.6,  "p": 0.000318, "significant": true,  "hotspot": true},
                        {"cellId": "892a100dec7ffff", "z": -0.8, "p": 0.423711, "significant": false, "hotspot": false}
                      ]
                    }"""))),
        @ApiResponse(responseCode = "400", description = "Unknown window or variable (RFC 9457 ProblemDetail)",
            content = @Content(examples = @ExampleObject(value = """
                {"type": "about:blank", "title": "Bad Request", "status": 400,
                 "detail": "Unknown variable: n_bogus"}""")))
    })
    public ResponseEntity<GistarLayerResponse> getGistarLayer(
            @Parameter(description = "Time window code", example = "last36m")
            @RequestParam String window,
            @Parameter(description = "Variable code", example = "n_fatal")
            @RequestParam String variable) {

        GistarLayer layer = getGistarLayer.execute(window, variable);
        List<GistarLayerResponse.Cell> cells = layer.cells().stream()
                .map(c -> new GistarLayerResponse.Cell(
                        c.cellId(), c.zScore(), c.pValue(), c.significant(), c.hotspot()))
                .toList();
        return ResponseEntity.ok(new GistarLayerResponse(
                layer.window(), layer.variable(), layer.totalTests(), layer.provenance(), cells));
    }

    @GetMapping("/cells/{cellId}/gistar")
    @Operation(summary = "Gi* statistics for one cell",
               description = "Getis-Ord Gi* result for a single cell in a (window, variable) family. "
                       + "Three outcomes: (1) an unknown cell id → 404; (2) a real grid cell that the Gi* "
                       + "job did not score for this window/variable → 200 with hasData=false and null "
                       + "stats — it lies outside the Gi* universe (cells with an NTA or ≥1 crash), which is "
                       + "a successful answer, not a missing resource; (3) a scored cell → 200 with "
                       + "hasData=true, z-score, raw p-value, the family-wide Benjamini-Hochberg 'significant' "
                       + "flag, 'hotspot' (z>0 AND significant) and 'rank' over the full family. "
                       + "Example: /api/v1/hotspots/cells/892a100ded7ffff/gistar?window=last36m&variable=n_fatal")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Scored cell, or a known cell outside the Gi* universe",
            content = @Content(schema = @Schema(implementation = CellGistarResponse.class),
                examples = {
                    @ExampleObject(name = "Scored hotspot (hasData=true)", value = """
                        {
                          "cellId": "892a100ded7ffff", "window": "last36m", "variable": "n_fatal",
                          "hasData": true, "alpha": 0.05, "totalTests": 15, "zScore": 3.6,
                          "pValue": 0.000318, "significant": true, "hotspot": true, "rank": 1,
                          "provenance": {"runId": "b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1",
                                         "publishedAt": "2026-12-04T09:38:45.962597Z", "dataAsOf": "2026-11-19"}
                        }"""),
                    @ExampleObject(name = "Known cell, outside universe (hasData=false)", value = """
                        {
                          "cellId": "892a1075613ffff", "window": "last36m", "variable": "n_fatal",
                          "hasData": false, "alpha": 0.05, "totalTests": 15, "zScore": null,
                          "pValue": null, "significant": null, "hotspot": null, "rank": null,
                          "provenance": null
                        }""")})),
        @ApiResponse(responseCode = "404", description = "Unknown cell id (not in ref.h3_cell)",
            content = @Content(examples = @ExampleObject(value = """
                {"type": "about:blank", "title": "Cell Not Found", "status": 404,
                 "detail": "Cell not found: 892afffffffffff"}"""))),
        @ApiResponse(responseCode = "400", description = "Malformed cell id or unknown window/variable",
            content = @Content(examples = @ExampleObject(value = """
                {"type": "about:blank", "title": "Invalid Cell ID", "status": 400,
                 "detail": "Cell id must be 15 lowercase hex chars: NOTACELL"}""")))
    })
    public ResponseEntity<CellGistarResponse> getCellGistar(
            @PathVariable String cellId,
            @Parameter(description = "Time window code", example = "last36m")
            @RequestParam String window,
            @Parameter(description = "Variable code", example = "n_fatal")
            @RequestParam String variable) {

        CellGistarResult r = getCellGistar.execute(cellId, window, variable);
        return ResponseEntity.ok(new CellGistarResponse(
                r.cellId(), r.window(), r.variable(), r.hasData(), r.alpha(), r.totalTests(),
                r.zScore(), r.pValue(), r.significant(), r.hotspot(), r.rank(), r.provenance()));
    }

    @GetMapping("/clusters")
    @Operation(summary = "Hotspot clusters as GeoJSON",
               description = "Contiguous clusters of significant hotspot cells for a time window, as a "
                       + "GeoJSON FeatureCollection ordered by cell count descending. The optional 'variable' "
                       + "param narrows to one outcome (n_fatal, n_injury, n_no_injury, n_cyclist_hurt); omit it "
                       + "to return every variable (contract v1.1 / V9 gave hotspots.cluster a variable "
                       + "dimension). An invalid variable is a 400. Each feature's geometry is the raw "
                       + "GeoJSON union of the cluster's cells; properties carry the cluster_id "
                       + "(sha256('<window>|<variable>|<sorted cell_ids>')[:16]), timeWindow, variable, nCells "
                       + "and provenance. Example: /api/v1/hotspots/clusters?window=last36m&variable=n_fatal")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "GeoJSON FeatureCollection (features may be empty)",
            content = @Content(schema = @Schema(implementation = ClustersResponse.class),
                examples = @ExampleObject(name = "last36m / n_fatal (dev-seed)", value = """
                    {
                      "type": "FeatureCollection",
                      "features": [
                        {
                          "type": "Feature",
                          "geometry": {"type": "MultiPolygon", "coordinates": [[[[-73.95,40.71],[-73.94,40.71],
                                       [-73.94,40.72],[-73.95,40.72],[-73.95,40.71]]]]},
                          "properties": {
                            "clusterId": "9f70c7fabc2b2c64", "timeWindow": "last36m", "variable": "n_fatal",
                            "nCells": 4, "runId": "b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1",
                            "publishedAt": "2026-12-04T09:38:45.962597Z"
                          }
                        }
                      ]
                    }"""))),
        @ApiResponse(responseCode = "400", description = "Unknown window or variable (RFC 9457 ProblemDetail)",
            content = @Content(examples = @ExampleObject(value = """
                {"type": "about:blank", "title": "Bad Request", "status": 400,
                 "detail": "Unknown variable: n_bogus"}""")))
    })
    public ResponseEntity<ClustersResponse> getClusters(
            @Parameter(description = "Time window code", example = "last36m")
            @RequestParam String window,
            @Parameter(description = "Variable code (optional outcome filter)", example = "n_fatal")
            @RequestParam(required = false) String variable) {

        List<ClustersResponse.Feature> features = getClusters.execute(window, variable).stream()
                .map(cl -> ClustersResponse.Feature.of(
                        cl.geometryGeoJson(),
                        new ClustersResponse.ClusterProperties(
                                cl.clusterId(), cl.timeWindow(), cl.variable(), cl.nCells(),
                                cl.provenance() == null ? null : cl.provenance().runId(),
                                cl.provenance() == null ? null : cl.provenance().publishedAt())))
                .toList();
        return ResponseEntity.ok(ClustersResponse.of(features));
    }

    @GetMapping("/windows")
    @Operation(summary = "Resolved date range of each Gi* time window",
               description = "The calendar range each named time_window covers (contract v1.2 G2), so a map "
                       + "built from /gistar or /clusters can be labelled with the exact dates the Gi* job used. "
                       + "Dates are first-of-month. Year windows span Jan–Dec of the year; 'last36m' is the 36 "
                       + "months ending at the latest COMPLETE month of hotspots.month_completeness (inclusive), "
                       + "so a partly loaded current month never enters it. 'last36m' has null from/to until a "
                       + "completeness run is published.")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Resolved ranges for all five windows",
        content = @Content(schema = @Schema(implementation = WindowsResponse.class),
            examples = @ExampleObject(value = """
                {
                  "windows": [
                    {"code": "last36m", "from": "2023-12-01", "to": "2026-11-01"},
                    {"code": "2023", "from": "2023-01-01", "to": "2023-12-01"},
                    {"code": "2024", "from": "2024-01-01", "to": "2024-12-01"},
                    {"code": "2025", "from": "2025-01-01", "to": "2025-12-01"},
                    {"code": "2026", "from": "2026-01-01", "to": "2026-12-01"}
                  ]
                }"""))))
    public ResponseEntity<WindowsResponse> getWindows() {
        List<WindowsResponse.Window> windows = getWindows.execute().stream()
                .map(w -> new WindowsResponse.Window(w.code(), w.from(), w.to()))
                .toList();
        return ResponseEntity.ok(new WindowsResponse(windows));
    }
}
