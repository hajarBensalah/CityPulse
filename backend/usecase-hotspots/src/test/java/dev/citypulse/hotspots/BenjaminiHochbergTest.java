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

    private static int countTrue(boolean[] a) {
        int n = 0;
        for (boolean b : a) if (b) n++;
        return n;
    }
}
