package dev.citypulse.hotspots;

import dev.citypulse.hotspots.application.GetWindowsUseCase;
import dev.citypulse.hotspots.domain.model.WindowRange;
import dev.citypulse.hotspots.domain.port.WindowQueryPort;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GetWindowsUseCaseTest {

    private final WindowQueryPort port = mock(WindowQueryPort.class);
    private final GetWindowsUseCase useCase = new GetWindowsUseCase(port);

    private Map<String, WindowRange> run() {
        return useCase.execute().stream()
                .collect(Collectors.toMap(WindowRange::code, Function.identity()));
    }

    @Test
    void returnsAllFiveWindows() {
        when(port.latestCompleteMonth()).thenReturn(Optional.of(LocalDate.of(2026, 11, 1)));
        assertThat(run().keySet())
                .containsExactlyInAnyOrder("last36m", "2023", "2024", "2025", "2026");
    }

    @Test
    void yearWindow_spansJanToDecAsFirstOfMonth() {
        when(port.latestCompleteMonth()).thenReturn(Optional.of(LocalDate.of(2026, 11, 1)));
        WindowRange y2024 = run().get("2024");
        assertThat(y2024.from()).isEqualTo(LocalDate.of(2024, 1, 1));
        assertThat(y2024.to()).isEqualTo(LocalDate.of(2024, 12, 1));
        assertThat(y2024.resolved()).isTrue();
    }

    @Test
    void last36m_is36MonthsEndingAtLatestCompleteInclusive() {
        // Latest COMPLETE = 2026-11; 36 months inclusive → 2023-12 .. 2026-11.
        when(port.latestCompleteMonth()).thenReturn(Optional.of(LocalDate.of(2026, 11, 1)));
        WindowRange last36m = run().get("last36m");
        assertThat(last36m.from()).isEqualTo(LocalDate.of(2023, 12, 1));
        assertThat(last36m.to()).isEqualTo(LocalDate.of(2026, 11, 1));
        // Inclusive span is exactly 36 distinct months.
        assertThat(monthsBetweenInclusive(last36m.from(), last36m.to())).isEqualTo(36);
    }

    @Test
    void last36m_unresolvedWhenNoCompletenessPublished() {
        when(port.latestCompleteMonth()).thenReturn(Optional.empty());
        WindowRange last36m = run().get("last36m");
        assertThat(last36m.from()).isNull();
        assertThat(last36m.to()).isNull();
        assertThat(last36m.resolved()).isFalse();
    }

    private static long monthsBetweenInclusive(LocalDate from, LocalDate to) {
        return java.time.temporal.ChronoUnit.MONTHS.between(from, to) + 1;
    }
}
