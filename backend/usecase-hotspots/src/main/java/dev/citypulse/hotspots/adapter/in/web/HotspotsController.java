package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.hotspots.application.CellGistarResult;
import dev.citypulse.hotspots.application.GetCellGistarUseCase;
import dev.citypulse.hotspots.application.GetCellMonthsUseCase;
import dev.citypulse.hotspots.application.GetClustersUseCase;
import dev.citypulse.hotspots.application.GetDataQualityUseCase;
import dev.citypulse.hotspots.application.GetGistarRankingUseCase;
import dev.citypulse.hotspots.application.GistarRanking;
import dev.citypulse.hotspots.domain.model.CellMonthRecord;
import dev.citypulse.hotspots.domain.model.DataQualityReport;
import dev.citypulse.kernel.DataNature;
import dev.citypulse.kernel.Month;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
    private final GetCellGistarUseCase getCellGistar;
    private final GetClustersUseCase getClusters;

    public HotspotsController(GetCellMonthsUseCase getCellMonths, GetDataQualityUseCase getDataQuality,
                              GetGistarRankingUseCase getGistarRanking, GetCellGistarUseCase getCellGistar,
                              GetClustersUseCase getClusters) {
        this.getCellMonths = getCellMonths;
        this.getDataQuality = getDataQuality;
        this.getGistarRanking = getGistarRanking;
        this.getCellGistar = getCellGistar;
        this.getClusters = getClusters;
    }

    @GetMapping("/cells/{cellId}/months")
    @Operation(summary = "Monthly counts for one H3 cell",
               description = "Returns raw crash counts per month for one H3 cell. Nature=OBSERVED. No scoring.")
    public ResponseEntity<CellMonthsResponse> getCellMonths(
            @PathVariable String cellId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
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
               description = "Unlocated crash share per borough/month and month completeness flags.")
    public ResponseEntity<DataQualityResponse> getDataQuality(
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
                       + "the corrected result and 'totalTests' is the family size. Optional borough filter and "
                       + "limit (default 100). Example: /api/v1/hotspots/gistar?window=last36m&variable=n_fatal&limit=50")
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

    @GetMapping("/cells/{cellId}/gistar")
    @Operation(summary = "Gi* statistics for one cell",
               description = "Getis-Ord Gi* result for a single cell in a (window, variable) family. "
                       + "Three outcomes: (1) an unknown cell id → 404; (2) a real grid cell that the Gi* "
                       + "job did not score for this window/variable → 200 with hasData=false and null "
                       + "stats — it lies outside the Gi* universe (cells with an NTA or ≥1 crash), which is "
                       + "a successful answer, not a missing resource; (3) a scored cell → 200 with "
                       + "hasData=true, z-score, raw p-value, the family-wide Benjamini-Hochberg 'significant' "
                       + "flag, 'hotspot' (z>0 AND significant) and 'rank' over the full family. "
                       + "Example: /api/v1/hotspots/cells/892a100d67bffff/gistar?window=last36m&variable=n_fatal")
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
                       + "dimension). An invalid variable is a 400. "
                       + "Example: /api/v1/hotspots/clusters?window=last36m&variable=n_fatal")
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
}
