package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.GistarCell;
import dev.citypulse.hotspots.domain.port.GistarQueryPort;
import dev.citypulse.kernel.Provenance;
import dev.citypulse.kernel.TimeWindow;
import dev.citypulse.kernel.Variable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * The complete Gi* family for a (window, variable) pair, for the map choropleth.
 *
 * <p>Reuses the same family fetch and {@link BenjaminiHochberg} correction as
 * {@link GetGistarRankingUseCase} and {@link GetCellGistarUseCase}, so a cell's
 * {@code significant} / {@code hotspot} flags are identical whether read here,
 * in the ranked list, or per-cell. Unlike the ranking, this applies no borough
 * filter, no sort and no page-size cap: the whole family (~7.6 k cells for the
 * densest window) is returned so the map can colour every scored cell, not just
 * the top 500. The family fetch itself is cached by published {@code run_id} in
 * the adapter, so repeated layer loads never re-hit the database.
 */
@Service
public class GetGistarLayerUseCase {

    private final GistarQueryPort port;
    private final double alpha;

    public GetGistarLayerUseCase(
            GistarQueryPort port,
            @Value("${citypulse.hotspots.alpha:0.05}") double alpha) {
        this.port = port;
        this.alpha = alpha;
    }

    /**
     * @param rawWindow   time window code (required)
     * @param rawVariable variable code (required)
     * @throws IllegalArgumentException on bad window/variable (400)
     */
    public GistarLayer execute(String rawWindow, String rawVariable) {
        TimeWindow window = TimeWindow.fromCode(rawWindow);
        Variable variable = Variable.fromCode(rawVariable);

        List<GistarCell> family = port.findGistar(window.code(), variable.code());
        int totalTests = family.size();

        // Benjamini-Hochberg over the complete family — identical to the ranking.
        boolean[] significant = BenjaminiHochberg.significant(
                family.stream().mapToDouble(GistarCell::pValue).toArray(), alpha);

        List<GistarLayer.Cell> cells = new ArrayList<>(family.size());
        for (int i = 0; i < family.size(); i++) {
            GistarCell c = family.get(i);
            boolean sig = significant[i];
            boolean hotspot = c.zScore() > 0 && sig;
            cells.add(new GistarLayer.Cell(c.cellId(), c.zScore(), c.pValue(), sig, hotspot));
        }

        Provenance provenance = family.isEmpty() ? null : family.getFirst().provenance();
        return new GistarLayer(window.code(), variable.code(), totalTests, provenance, cells);
    }
}
