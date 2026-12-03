package dev.citypulse.hotspots.geo;

import dev.citypulse.hotspots.geo.application.GetCellsUseCase;
import dev.citypulse.hotspots.geo.domain.model.H3CellGeo;
import dev.citypulse.hotspots.geo.domain.port.GeoQueryPort;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GetCellsUseCaseTest {

    private final GeoQueryPort port = mock(GeoQueryPort.class);

    private GetCellsUseCase useCase(int maxCells) {
        return new GetCellsUseCase(port, maxCells, 0.5);
    }

    private static H3CellGeo cell(int i) {
        String id = String.format("%015x", 0x892a100d0000000L + i);
        return new H3CellGeo(id, "BK0101", "BROOKLYN", "h3-4.1.1/nyc-bbox-v1", "{}");
    }

    @Test
    void neitherBboxNorNta_rejected() {
        assertThatThrownBy(() -> useCase(5000).execute(null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Exactly one");
    }

    @Test
    void bothBboxAndNta_rejected() {
        assertThatThrownBy(() -> useCase(5000).execute("-73.97,40.70,-73.95,40.72", "BK0101"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Exactly one");
    }

    @Test
    void bbox_belowCap_returnsCells() {
        when(port.findCellsByBbox(anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyInt()))
                .thenReturn(List.of(cell(1), cell(2)));
        assertThat(useCase(5000).execute("-73.97,40.70,-73.95,40.72", null)).hasSize(2);
    }

    @Test
    void nta_overCap_rejectedWith400Semantics() {
        // Port returns maxCells+1 (the use case fetches one extra to detect overflow)
        when(port.findCellsByNta(eq("BK0101"), anyInt()))
                .thenReturn(IntStream.range(0, 3).mapToObj(GetCellsUseCaseTest::cell).toList());
        assertThatThrownBy(() -> useCase(2).execute(null, "BK0101"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than 2");
    }

    @Test
    void bbox_fetchesCapPlusOne() {
        when(port.findCellsByBbox(anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyInt()))
                .thenReturn(List.of());
        useCase(5000).execute("-73.97,40.70,-73.95,40.72", null);
        verify(port).findCellsByBbox(anyDouble(), anyDouble(), anyDouble(), anyDouble(), eq(5001));
    }
}
