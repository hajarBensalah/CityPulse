package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.GistarCell;
import dev.citypulse.hotspots.domain.port.GistarQueryPort;
import dev.citypulse.kernel.Borough;
import dev.citypulse.kernel.Provenance;
import dev.citypulse.kernel.TimeWindow;
import dev.citypulse.kernel.Variable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class GetGistarRankingUseCase {

    static final int DEFAULT_LIMIT = 100;

    private final GistarQueryPort port;
    private final double alpha;
    private final int maxPageSize;

    public GetGistarRankingUseCase(
            GistarQueryPort port,
            @Value("${citypulse.hotspots.alpha:0.05}") double alpha,
            @Value("${citypulse.hotspots.max-page-size:500}") int maxPageSize) {
        this.port = port;
        this.alpha = alpha;
        this.maxPageSize = maxPageSize;
    }

    /**
     * Ranks Gi* cells for a (window, variable) family. Benjamini-Hochberg
     * correction runs over the full family; {@code borough} and {@code limit}
     * only affect which rows are returned, not the correction.
     *
     * @param rawWindow   time window code (required)
     * @param rawVariable variable code (required)
     * @param rawBorough  optional borough filter (case-insensitive)
     * @param limit       optional max rows (default 100, must be positive)
     * @throws IllegalArgumentException on bad window/variable/borough or non-positive limit
     */
    public GistarRanking execute(String rawWindow, String rawVariable, String rawBorough, Integer limit) {
        TimeWindow window = TimeWindow.fromCode(rawWindow);
        Variable variable = Variable.fromCode(rawVariable);
        String boroughFilter = (rawBorough == null || rawBorough.isBlank())
                ? null
                : Borough.fromValue(rawBorough).value();
        int max = (limit == null) ? DEFAULT_LIMIT : limit;
        if (max <= 0) {
            throw new IllegalArgumentException("limit must be positive. Got: " + limit);
        }
        if (max > maxPageSize) {
            throw new IllegalArgumentException(
                    "limit " + max + " exceeds the maximum page size of " + maxPageSize + ".");
        }

        List<GistarCell> family = port.findGistar(window.code(), variable.code());
        int totalTests = family.size();

        // BH correction over the complete family.
        double[] pValues = family.stream().mapToDouble(GistarCell::pValue).toArray();
        boolean[] significant = BenjaminiHochberg.significant(pValues, alpha);

        // Pair each cell with its significance, filter by borough, rank by z desc then cellId.
        record Scored(GistarCell cell, boolean significant) {}
        List<Scored> scored = new ArrayList<>();
        for (int i = 0; i < family.size(); i++) {
            GistarCell c = family.get(i);
            if (boroughFilter == null || boroughFilter.equals(c.borough())) {
                scored.add(new Scored(c, significant[i]));
            }
        }
        scored.sort(Comparator
                .comparingDouble((Scored s) -> s.cell().zScore()).reversed()
                .thenComparing(s -> s.cell().cellId()));

        List<GistarRanking.RankedCell> ranked = new ArrayList<>();
        int rank = 1;
        for (Scored s : scored) {
            if (ranked.size() >= max) {
                break;
            }
            ranked.add(new GistarRanking.RankedCell(
                    s.cell().cellId(), s.cell().borough(),
                    s.cell().zScore(), s.cell().pValue(),
                    s.significant(), rank++));
        }

        Provenance provenance = family.isEmpty() ? null : family.getFirst().provenance();
        return new GistarRanking(window.code(), variable.code(), alpha, totalTests, provenance, ranked);
    }
}
