package dev.citypulse.hotspots.geo.application;

import dev.citypulse.hotspots.geo.domain.model.H3CellGeo;
import dev.citypulse.hotspots.geo.domain.port.GeoQueryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GetCellsUseCase {

    private final GeoQueryPort port;
    private final int maxCells;
    private final double maxBboxAreaSqDeg;

    public GetCellsUseCase(
            GeoQueryPort port,
            @Value("${citypulse.geo.max-cells:5000}") int maxCells,
            @Value("${citypulse.geo.max-bbox-area-sq-deg:0.5}") double maxBboxAreaSqDeg) {
        this.port = port;
        this.maxCells = maxCells;
        this.maxBboxAreaSqDeg = maxBboxAreaSqDeg;
    }

    /**
     * Exactly one of {@code bbox} or {@code nta} must be supplied.
     *
     * @param bbox "minLon,minLat,maxLon,maxLat" (WGS84), or null
     * @param nta  NTA code, or null
     * @throws IllegalArgumentException if neither or both are supplied, the bbox
     *                                  is invalid, or the result exceeds max-cells
     */
    public List<H3CellGeo> execute(String bbox, String nta) {
        boolean hasBbox = bbox != null && !bbox.isBlank();
        boolean hasNta = nta != null && !nta.isBlank();
        if (hasBbox == hasNta) {
            throw new IllegalArgumentException(
                    "Exactly one of 'bbox' or 'nta' is required.");
        }

        // Fetch one more than the cap so we can detect overflow without a count query.
        List<H3CellGeo> cells;
        if (hasBbox) {
            Bbox b = Bbox.parse(bbox, maxBboxAreaSqDeg);
            cells = port.findCellsByBbox(b.minLon(), b.minLat(), b.maxLon(), b.maxLat(), maxCells + 1);
        } else {
            cells = port.findCellsByNta(nta, maxCells + 1);
        }

        if (cells.size() > maxCells) {
            throw new IllegalArgumentException(
                    "Query matches more than " + maxCells + " cells; narrow the bbox or use a smaller NTA.");
        }
        return cells;
    }
}
