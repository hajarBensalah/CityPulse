package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.CellMonthRecord;
import dev.citypulse.hotspots.domain.model.CellNotFoundException;
import dev.citypulse.hotspots.domain.port.CellMonthFactQueryPort;
import dev.citypulse.kernel.CellId;
import dev.citypulse.kernel.Month;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GetCellMonthsUseCase {

    private final CellMonthFactQueryPort port;

    public GetCellMonthsUseCase(CellMonthFactQueryPort port) {
        this.port = port;
    }

    /**
     * @param rawCellId raw string — validated here; throws InvalidCellIdException on bad format
     * @param from      inclusive lower month bound
     * @param to        inclusive upper month bound
     * @throws dev.citypulse.kernel.InvalidCellIdException if cellId format is invalid
     * @throws CellNotFoundException                       if cell not found in ref.h3_cell
     */
    public List<CellMonthRecord> execute(String rawCellId, Month from, Month to) {
        CellId cellId = new CellId(rawCellId);
        if (!port.cellExists(cellId.value())) {
            throw new CellNotFoundException(cellId.value());
        }
        return port.findCellMonths(cellId.value(), from, to);
    }
}
