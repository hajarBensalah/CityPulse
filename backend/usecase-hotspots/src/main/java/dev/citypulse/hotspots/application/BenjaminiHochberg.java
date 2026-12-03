package dev.citypulse.hotspots.application;

import java.util.Comparator;
import java.util.stream.IntStream;

/**
 * Benjamini-Hochberg false-discovery-rate correction.
 *
 * <p>Given m raw p-values and a target FDR level alpha, a hypothesis at sorted
 * rank i (1-based, p ascending) is rejected (significant) when it is at or
 * below the largest rank k for which {@code p(k) <= (k/m) * alpha}; all ranks
 * up to that k are rejected.
 */
public final class BenjaminiHochberg {

    private BenjaminiHochberg() {}

    /**
     * @param pValues raw p-values (any order)
     * @param alpha   target false-discovery rate (e.g. 0.05)
     * @return a boolean[] aligned to {@code pValues}: true where the hypothesis
     *         is significant after correction
     */
    public static boolean[] significant(double[] pValues, double alpha) {
        int m = pValues.length;
        boolean[] result = new boolean[m];
        if (m == 0) {
            return result;
        }

        // Indices of pValues sorted by p ascending.
        Integer[] order = IntStream.range(0, m).boxed()
                .sorted(Comparator.comparingDouble(i -> pValues[i]))
                .toArray(Integer[]::new);

        // Largest rank k (1-based) with p(k) <= (k/m)*alpha.
        int maxK = 0;
        for (int k = 1; k <= m; k++) {
            double threshold = ((double) k / m) * alpha;
            if (pValues[order[k - 1]] <= threshold) {
                maxK = k;
            }
        }

        // Reject all hypotheses up to rank maxK.
        for (int k = 1; k <= maxK; k++) {
            result[order[k - 1]] = true;
        }
        return result;
    }
}
