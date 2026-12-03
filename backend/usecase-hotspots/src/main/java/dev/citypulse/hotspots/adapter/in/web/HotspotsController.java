package dev.citypulse.hotspots.adapter.in.web;

import dev.citypulse.hotspots.application.GetCellMonthsUseCase;
import dev.citypulse.hotspots.application.GetDataQualityUseCase;
import dev.citypulse.hotspots.domain.model.CellMonthRecord;
import dev.citypulse.hotspots.domain.model.DataQualityReport;
import dev.citypulse.kernel.DataNature;
import dev.citypulse.kernel.Month;
import io.swagger.v3.oas.annotations.Operation;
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

    public HotspotsController(GetCellMonthsUseCase getCellMonths, GetDataQualityUseCase getDataQuality) {
        this.getCellMonths = getCellMonths;
        this.getDataQuality = getDataQuality;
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
}
