package dev.citypulse.hotspots.geo.adapter.in.web;

import dev.citypulse.hotspots.geo.application.GetCellUseCase;
import dev.citypulse.hotspots.geo.application.GetCellsUseCase;
import dev.citypulse.hotspots.geo.application.GetNtaDetailUseCase;
import dev.citypulse.hotspots.geo.application.GetNtasUseCase;
import dev.citypulse.hotspots.geo.domain.model.H3CellGeo;
import dev.citypulse.hotspots.geo.domain.model.NtaDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/geo")
@Tag(name = "Geography", description = "Reference geography reads: NTAs and the H3 grid (GeoJSON)")
public class GeoController {

    private final GetNtasUseCase getNtas;
    private final GetNtaDetailUseCase getNtaDetail;
    private final GetCellsUseCase getCells;
    private final GetCellUseCase getCell;

    public GeoController(GetNtasUseCase getNtas, GetNtaDetailUseCase getNtaDetail,
                         GetCellsUseCase getCells, GetCellUseCase getCell) {
        this.getNtas = getNtas;
        this.getNtaDetail = getNtaDetail;
        this.getCells = getCells;
        this.getCell = getCell;
    }

    @GetMapping("/ntas")
    @Operation(summary = "List NTAs",
               description = "Neighborhood Tabulation Areas without geometry. Optional borough filter "
                       + "(MANHATTAN, BROOKLYN, QUEENS, BRONX, STATEN ISLAND). Example: /api/v1/geo/ntas?borough=BROOKLYN")
    public ResponseEntity<List<NtaResponse>> listNtas(
            @Parameter(description = "Borough filter, case-insensitive", example = "BROOKLYN")
            @RequestParam(required = false) String borough) {
        List<NtaResponse> body = getNtas.execute(borough).stream()
                .map(n -> new NtaResponse(n.ntaCode(), n.ntaName(), n.borough()))
                .toList();
        return ResponseEntity.ok(body);
    }

    @GetMapping("/ntas/{ntaCode}")
    @Operation(summary = "NTA detail with GeoJSON boundary",
               description = "One NTA with its boundary as GeoJSON. Optional ?simplify=<deg> applies "
                       + "Douglas-Peucker simplification, bounded to [0, 0.01] degrees. Example: /api/v1/geo/ntas/BK0101?simplify=0.0005")
    public ResponseEntity<NtaDetailResponse> getNta(
            @PathVariable String ntaCode,
            @Parameter(description = "Simplify tolerance in degrees (0..0.01)", example = "0.0005")
            @RequestParam(required = false) Double simplify) {
        NtaDetail d = getNtaDetail.execute(ntaCode, simplify);
        return ResponseEntity.ok(new NtaDetailResponse(
                d.ntaCode(), d.ntaName(), d.borough(), d.geometryGeoJson()));
    }

    @GetMapping("/cells")
    @Operation(summary = "H3 cells as a GeoJSON FeatureCollection",
               description = "Cells within a bbox OR one NTA (exactly one is required). "
                       + "bbox is minLon,minLat,maxLon,maxLat (WGS84). Capped at citypulse.geo.max-cells "
                       + "(default 5000) -> 400 if exceeded. Example: /api/v1/geo/cells?bbox=-73.97,40.70,-73.95,40.72")
    public ResponseEntity<FeatureCollectionResponse> getCells(
            @Parameter(description = "minLon,minLat,maxLon,maxLat (WGS84)", example = "-73.97,40.70,-73.95,40.72")
            @RequestParam(required = false) String bbox,
            @Parameter(description = "NTA code", example = "BK0101")
            @RequestParam(required = false) String nta) {
        List<FeatureCollectionResponse.Feature> features = getCells.execute(bbox, nta).stream()
                .map(c -> FeatureCollectionResponse.Feature.of(
                        c.geometryGeoJson(),
                        new FeatureCollectionResponse.CellProperties(c.cellId(), c.ntaCode(), c.borough())))
                .toList();
        return ResponseEntity.ok(FeatureCollectionResponse.of(features));
    }

    @GetMapping("/cells/{cellId}")
    @Operation(summary = "One H3 cell with GeoJSON",
               description = "A single cell with its NTA/borough (nullable) and grid version. "
                       + "400 on bad id format; 404 if absent. Example: /api/v1/geo/cells/892a100d67bffff")
    public ResponseEntity<CellResponse> getCell(@PathVariable String cellId) {
        H3CellGeo c = getCell.execute(cellId);
        return ResponseEntity.ok(new CellResponse(
                c.cellId(), c.ntaCode(), c.borough(), c.gridVersion(), c.geometryGeoJson()));
    }
}
