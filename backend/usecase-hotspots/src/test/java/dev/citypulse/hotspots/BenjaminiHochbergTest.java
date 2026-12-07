package dev.citypulse.hotspots;

import dev.citypulse.hotspots.application.BenjaminiHochberg;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BenjaminiHochbergTest {

    @Test
    void textbookExample_rejectsFour() {
        // Classic Benjamini-Hochberg worked example (m=15, Q=0.05): the four
        // smallest p-values are rejected; the fifth (0.0201 vs 5/15*0.05=0.01667)
        // is not.
        double[] p = {
                0.0001, 0.0004, 0.0019, 0.0095, 0.0201, 0.0278, 0.0298, 0.0344,
                0.0459, 0.3240, 0.4262, 0.5719, 0.6528, 0.7590, 1.000
        };

        boolean[] sig = BenjaminiHochberg.significant(p, 0.05);

        assertThat(countTrue(sig)).isEqualTo(4);
        for (int i = 0; i < 4; i++) {
            assertThat(sig[i]).as("p=%s", p[i]).isTrue();
        }
        for (int i = 4; i < p.length; i++) {
            assertThat(sig[i]).as("p=%s", p[i]).isFalse();
        }
    }

    @Test
    void stepUp_rejectsNonMonotonicRun() {
        // Even though p(2) fails its own threshold, a later rank passing lifts
        // all lower ranks: p=0.04 at rank 2 (0.025) fails, but rank 3 (0.045 vs
        // 3/3*0.05=0.05) passes, so all three are rejected.
        double[] p = {0.001, 0.04, 0.045};
        boolean[] sig = BenjaminiHochberg.significant(p, 0.05);
        assertThat(sig).containsExactly(true, true, true);
    }

    @Test
    void noneSignificant() {
        double[] p = {0.2, 0.5, 0.9};
        assertThat(countTrue(BenjaminiHochberg.significant(p, 0.05))).isZero();
    }

    @Test
    void emptyInput() {
        assertThat(BenjaminiHochberg.significant(new double[0], 0.05)).isEmpty();
    }

    @Test
    void singleTest_m1_rejectedWhenBelowAlpha() {
        // m=1: the only threshold is 1/1*alpha = alpha, so p<=alpha is rejected.
        assertThat(BenjaminiHochberg.significant(new double[]{0.04}, 0.05)).containsExactly(true);
        assertThat(BenjaminiHochberg.significant(new double[]{0.06}, 0.05)).containsExactly(false);
        // Boundary: p == alpha is rejected (comparison is <=).
        assertThat(BenjaminiHochberg.significant(new double[]{0.05}, 0.05)).containsExactly(true);
    }

    @Test
    void ties_partialRejection_keepsTiedPairTogether() {
        // m=4, alpha=0.05. Sorted p = [0.01, 0.01, 0.80, 0.90].
        // thresholds k/m*alpha = [0.0125, 0.025, 0.0375, 0.05].
        // rank1: 0.01<=0.0125 ✓, rank2: 0.01<=0.025 ✓, rank3: 0.80 ✗, rank4: 0.90 ✗ → maxK=2.
        // Both tied 0.01 entries are rejected together; the two large ones are not.
        double[] p = {0.01, 0.80, 0.01, 0.90};
        assertThat(BenjaminiHochberg.significant(p, 0.05)).containsExactly(true, false, true, false);
    }

    @Test
    void ties_stepUpLiftsAFailingMiddleRank() {
        // m=4, alpha=0.05. Sorted p = [0.01, 0.01, 0.04, 0.04].
        // thresholds = [0.0125, 0.025, 0.0375, 0.05].
        // rank3: 0.04<=0.0375 ✗ (fails its own threshold) but rank4: 0.04<=0.05 ✓ → maxK=4,
        // so the step-up rule rejects every rank up to 4 — all four significant.
        double[] p = {0.04, 0.01, 0.04, 0.01};
        assertThat(BenjaminiHochberg.significant(p, 0.05)).containsExactly(true, true, true, true);
    }

    private static int countTrue(boolean[] a) {
        int n = 0;
        for (boolean b : a) if (b) n++;
        return n;
    }
}
