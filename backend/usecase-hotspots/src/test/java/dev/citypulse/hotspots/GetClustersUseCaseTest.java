package dev.citypulse.hotspots;

import dev.citypulse.hotspots.application.GetClustersUseCase;
import dev.citypulse.hotspots.domain.model.ClusterRecord;
import dev.citypulse.hotspots.domain.port.ClusterQueryPort;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class GetClustersUseCaseTest {

    private final ClusterQueryPort port = mock(ClusterQueryPort.class);
    private final GetClustersUseCase useCase = new GetClustersUseCase(port);

    private static ClusterRecord cluster(String id, String variable, int nCells) {
        return new ClusterRecord(id, "last36m", variable, nCells, "{}", null);
    }

    @Test
    void noVariable_queriesWithoutFilter() {
        when(port.findClusters("last36m", null)).thenReturn(List.of(
                cluster("last36m-001", "n_fatal", 3),
                cluster("last36m-003", "n_injury", 2)));

        List<ClusterRecord> result = useCase.execute("last36m", null);

        assertThat(result).hasSize(2);
        verify(port).findClusters("last36m", null);
    }

    @Test
    void blankVariable_treatedAsNoFilter() {
        when(port.findClusters("last36m", null)).thenReturn(List.of());

        useCase.execute("last36m", "   ");

        verify(port).findClusters(eq("last36m"), isNull());
    }

    @Test
    void variable_filtersAndIsCanonicalised() {
        when(port.findClusters("last36m", "n_fatal")).thenReturn(List.of(
                cluster("last36m-001", "n_fatal", 3)));

        List<ClusterRecord> result = useCase.execute("last36m", "n_fatal");

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().variable()).isEqualTo("n_fatal");
        verify(port).findClusters("last36m", "n_fatal");
    }

    @Test
    void badWindow_rejected() {
        assertThatThrownBy(() -> useCase.execute("2099", null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(port);
    }

    @Test
    void badVariable_rejected() {
        assertThatThrownBy(() -> useCase.execute("last36m", "n_bogus"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(port);
    }
}
