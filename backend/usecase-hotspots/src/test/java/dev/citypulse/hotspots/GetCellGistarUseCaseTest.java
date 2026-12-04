package dev.citypulse.hotspots;

import dev.citypulse.hotspots.application.CellGistarResult;
import dev.citypulse.hotspots.application.GetCellGistarUseCase;
import dev.citypulse.hotspots.domain.model.CellNotFoundException;
import dev.citypulse.hotspots.domain.model.GistarCell;
import dev.citypulse.hotspots.domain.port.GistarQueryPort;
import dev.citypulse.kernel.InvalidCellIdException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class GetCellGistarUseCaseTest {

    private final GistarQueryPort port = mock(GistarQueryPort.class);
    private final GetCellGistarUseCase useCase = new GetCellGistarUseCase(port, 0.05);

    private static GistarCell cell(String id, String borough, double z, double p) {
        return new GistarCell(id, borough, z, p, null);
    }

    private void stubFamily() {
        when(port.findGistar("last36m", "n_fatal")).thenReturn(List.of(
                cell("892a100d67bffff", "BROOKLYN", 3.5, 0.001),
                cell("892a100d677ffff", "BROOKLYN", 2.8, 0.004),
                cell("892a1072827ffff", "MANHATTAN", 1.0, 0.20),
                cell("892a1072823ffff", "MANHATTAN", 0.5, 0.50)));
    }

    @Test
    void scoredCell_returnsStatsRankSignificantAndHotspot() {
        stubFamily();
        when(port.cellExists("892a100d67bffff")).thenReturn(true);

        CellGistarResult r = useCase.execute("892a100d67bffff", "last36m", "n_fatal");

        assertThat(r.hasData()).isTrue();
        assertThat(r.totalTests()).isEqualTo(4);
        assertThat(r.zScore()).isEqualTo(3.5);
        assertThat(r.pValue()).isEqualTo(0.001);
        assertThat(r.significant()).isTrue();     // BH over the family
        assertThat(r.hotspot()).isTrue();         // z>0 AND significant
        assertThat(r.rank()).isEqualTo(1);        // highest z over the family
    }

    @Test
    void scoredButNotSignificant_isNotHotspot() {
        stubFamily();
        when(port.cellExists("892a1072827ffff")).thenReturn(true);

        CellGistarResult r = useCase.execute("892a1072827ffff", "last36m", "n_fatal");

        assertThat(r.hasData()).isTrue();
        assertThat(r.significant()).isFalse();
        assertThat(r.hotspot()).isFalse();
        assertThat(r.rank()).isEqualTo(3);
    }

    @Test
    void knownCellOutsideUniverse_returnsNoData() {
        stubFamily();
        // Cell exists in ref.h3_cell but has no row in the family.
        when(port.cellExists("892a1072800ffff")).thenReturn(true);

        CellGistarResult r = useCase.execute("892a1072800ffff", "last36m", "n_fatal");

        assertThat(r.hasData()).isFalse();
        assertThat(r.zScore()).isNull();
        assertThat(r.pValue()).isNull();
        assertThat(r.significant()).isNull();
        assertThat(r.hotspot()).isNull();
        assertThat(r.rank()).isNull();
        assertThat(r.totalTests()).isEqualTo(4);  // family still reported
    }

    @Test
    void unknownCell_throwsNotFound() {
        when(port.cellExists("892afffffffffff")).thenReturn(false);
        assertThatThrownBy(() -> useCase.execute("892afffffffffff", "last36m", "n_fatal"))
                .isInstanceOf(CellNotFoundException.class);
        verify(port, never()).findGistar(any(), any());
    }

    @Test
    void badCellIdFormat_throwsInvalid() {
        assertThatThrownBy(() -> useCase.execute("NOT-A-CELL", "last36m", "n_fatal"))
                .isInstanceOf(InvalidCellIdException.class);
    }

    @Test
    void badWindow_rejected() {
        assertThatThrownBy(() -> useCase.execute("892a100d67bffff", "2099", "n_fatal"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badVariable_rejected() {
        assertThatThrownBy(() -> useCase.execute("892a100d67bffff", "last36m", "n_bogus"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
