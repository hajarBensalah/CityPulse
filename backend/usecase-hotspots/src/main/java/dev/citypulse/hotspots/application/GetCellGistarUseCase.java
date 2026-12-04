package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.CellNotFoundException;
import dev.citypulse.hotspots.domain.model.GistarCell;
import dev.citypulse.hotspots.domain.port.GistarQueryPort;
import dev.citypulse.kernel.CellId;
import dev.citypulse.kernel.Provenance;
import dev.citypulse.kernel.TimeWindow;
import dev.citypulse.kernel.Variable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Gi* statistics for one cell. Reuses the same family fetch and
 * {@link BenjaminiHochberg} correction as {@link GetGistarRankingUseCase}, so a
 * cell's {@code significant} flag is identical whether read here or in the
 * ranked list.
 */
@Service
public class GetCellGistarUseCase {

    private final GistarQueryPort port;
    private final double alpha;

    public GetCellGistarUseCase(
            GistarQueryPort port,
            @Value("${citypulse.hotspots.alpha:0.05}") double alpha) {
        this.port = port;
        this.alpha = alpha;
    }

    /**
     * @param rawCellId   raw H3 id — validated here (bad format → 400)
     * @param rawWindow   time window code (required)
     * @param rawVariable variable code (required)
     * @throws dev.citypulse.kernel.InvalidCellIdException on bad cell id format (400)
     * @throws IllegalArgumentException                    on bad window/variable (400)
     * @throws CellNotFoundException                       if the cell is absent from ref.h3_cell (404)
     */
    public CellGistarResult execute(String rawCellId, String rawWindow, String rawVariable) {
        CellId cellId = new CellId(rawCellId);
        TimeWindow window = TimeWindow.fromCode(rawWindow);
        Variable variable = Variable.fromCode(rawVariable);

        // Unknown cell (not a real grid cell) is a 404; a known cell with no Gi*
        // row is a successful "no data" answer below.
        if (!port.cellExists(cellId.value())) {
            throw new CellNotFoundException(cellId.value());
        }

        List<GistarCell> family = port.findGistar(window.code(), variable.code());
        int totalTests = family.size();
        Provenance provenance = family.isEmpty() ? null : family.getFirst().provenance();

        int idx = indexOfCell(family, cellId.value());
        if (idx < 0) {
            // Known cell, outside the Gi* universe for this window/variable.
            return CellGistarResult.noData(
                    cellId.value(), window.code(), variable.code(), alpha, totalTests, provenance);
        }

        boolean[] significant = BenjaminiHochberg.significant(
                family.stream().mapToDouble(GistarCell::pValue).toArray(), alpha);

        GistarCell cell = family.get(idx);
        boolean sig = significant[idx];
        boolean hotspot = cell.zScore() > 0 && sig;
        int rank = rankOf(family, cell);

        return CellGistarResult.withData(
                cellId.value(), window.code(), variable.code(), alpha, totalTests,
                cell.zScore(), cell.pValue(), sig, hotspot, rank, provenance);
    }

    private static int indexOfCell(List<GistarCell> family, String cellId) {
        for (int i = 0; i < family.size(); i++) {
            if (family.get(i).cellId().equals(cellId)) {
                return i;
            }
        }
        return -1;
    }

    /** 1-based rank over the full family by z-score desc, cellId asc (same order as the ranked list). */
    private static int rankOf(List<GistarCell> family, GistarCell cell) {
        int rank = 1;
        for (GistarCell other : family) {
            if (other == cell) {
                continue;
            }
            boolean before = other.zScore() > cell.zScore()
                    || (other.zScore() == cell.zScore() && other.cellId().compareTo(cell.cellId()) < 0);
            if (before) {
                rank++;
            }
        }
        return rank;
    }
}
