package dev.citypulse.hotspots;

import dev.citypulse.hotspots.application.GetGistarRankingUseCase;
import dev.citypulse.hotspots.application.GistarRanking;
import dev.citypulse.hotspots.domain.model.GistarCell;
import dev.citypulse.hotspots.domain.port.GistarQueryPort;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GetGistarRankingUseCaseTest {

    private final GistarQueryPort port = mock(GistarQueryPort.class);
    private final GetGistarRankingUseCase useCase = new GetGistarRankingUseCase(port, 0.05, 500);

    private static GistarCell cell(String id, String borough, double z, double p) {
        return new GistarCell(id, borough, z, p, null);
    }

    // Family of 4: BH(alpha=0.05) marks the two smallest-p cells significant.
    private void stubFamily() {
        when(port.findGistar("last36m", "n_fatal")).thenReturn(List.of(
                cell("892a100d67bffff", "BROOKLYN", 3.5, 0.001),
                cell("892a100d677ffff", "BROOKLYN", 2.8, 0.004),
                cell("892a1072827ffff", "MANHATTAN", 1.0, 0.20),
                cell("892a1072823ffff", "MANHATTAN", 0.2, 0.50)));
    }

    @Test
    void ranksByZDescending_andCorrectsSignificance() {
        stubFamily();
        GistarRanking r = useCase.execute("last36m", "n_fatal", null, null);

        assertThat(r.totalTests()).isEqualTo(4);
        assertThat(r.alpha()).isEqualTo(0.05);
        assertThat(r.cells()).hasSize(4);

        assertThat(r.cells().get(0).cellId()).isEqualTo("892a100d67bffff");
        assertThat(r.cells().get(0).rank()).isEqualTo(1);
        assertThat(r.cells().get(0).significant()).isTrue();
        assertThat(r.cells().get(1).significant()).isTrue();
        assertThat(r.cells().get(2).significant()).isFalse();
        assertThat(r.cells().get(3).significant()).isFalse();
        // z-score monotonically non-increasing
        assertThat(r.cells().get(0).zScore()).isGreaterThan(r.cells().get(3).zScore());
    }

    @Test
    void boroughFilter_keepsFamilySizeForCorrection() {
        stubFamily();
        GistarRanking r = useCase.execute("last36m", "n_fatal", "brooklyn", null);

        assertThat(r.cells()).hasSize(2);
        assertThat(r.cells()).allMatch(c -> c.borough().equals("BROOKLYN"));
        assertThat(r.cells()).allMatch(GistarRanking.RankedCell::significant);
        assertThat(r.totalTests()).isEqualTo(4); // correction ran over the full family
    }

    @Test
    void limit_capsReturnedRows() {
        stubFamily();
        assertThat(useCase.execute("last36m", "n_fatal", null, 1).cells()).hasSize(1);
    }

    @Test
    void tieBrokenByCellId() {
        when(port.findGistar("last36m", "n_fatal")).thenReturn(List.of(
                cell("bbbbbbbbbbbbbbb", "BROOKLYN", 5.0, 0.01),
                cell("aaaaaaaaaaaaaaa", "BROOKLYN", 5.0, 0.01)));
        GistarRanking r = useCase.execute("last36m", "n_fatal", null, null);
        assertThat(r.cells().get(0).cellId()).isEqualTo("aaaaaaaaaaaaaaa");
        assertThat(r.cells().get(1).cellId()).isEqualTo("bbbbbbbbbbbbbbb");
    }

    @Test
    void badWindow_rejected() {
        assertThatThrownBy(() -> useCase.execute("2099", "n_fatal", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badVariable_rejected() {
        assertThatThrownBy(() -> useCase.execute("last36m", "n_bogus", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nonPositiveLimit_rejected() {
        assertThatThrownBy(() -> useCase.execute("last36m", "n_fatal", null, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void limitAboveMaxPageSize_rejected() {
        GetGistarRankingUseCase capped = new GetGistarRankingUseCase(port, 0.05, 10);
        assertThatThrownBy(() -> capped.execute("last36m", "n_fatal", null, 11))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum page size");
    }

    @Test
    void emptyFamily_returnsNoCellsAndNullProvenance() {
        when(port.findGistar("2024", "n_injury")).thenReturn(List.of());
        GistarRanking r = useCase.execute("2024", "n_injury", null, null);
        assertThat(r.cells()).isEmpty();
        assertThat(r.totalTests()).isZero();
        assertThat(r.provenance()).isNull();
    }
}
