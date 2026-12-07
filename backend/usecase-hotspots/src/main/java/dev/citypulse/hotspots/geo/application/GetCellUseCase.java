package dev.citypulse.hotspots.geo.application;

import dev.citypulse.hotspots.domain.model.CellNotFoundException;
import dev.citypulse.hotspots.geo.domain.model.H3CellGeo;
import dev.citypulse.hotspots.geo.domain.port.GeoQueryPort;
import dev.citypulse.kernel.CellId;
import org.springframework.stereotype.Service;

@Service
public class GetCellUseCase {

    private final GeoQueryPort port;

    public GetCellUseCase(GeoQueryPort port) {
        this.port = port;
    }

    /**
     * @param rawCellId raw H3 id string, validated here
     * @throws dev.citypulse.kernel.InvalidCellIdException on bad format (HTTP 400)
     * @throws CellNotFoundException                       if absent from ref.h3_cell (HTTP 404)
     */
    public H3CellGeo execute(String rawCellId) {
        CellId cellId = new CellId(rawCellId);
        return port.findCell(cellId.value())
                .orElseThrow(() -> new CellNotFoundException(cellId.value()));
    }
}
