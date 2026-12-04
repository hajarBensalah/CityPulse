package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.WindowRange;
import dev.citypulse.hotspots.domain.port.WindowQueryPort;
import dev.citypulse.kernel.TimeWindow;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Resolves every named {@link TimeWindow} to its calendar range (contract v1.2
 * G2) so the frontend can label maps with the same dates the {@code gistar} job
 * used. Year windows are static (Jan–Dec of the year, as first-of-month dates);
 * {@code last36m} is the 36 months ending at the latest {@code COMPLETE} month
 * of the published {@code hotspots.month_completeness}, inclusive.
 */
@Service
public class GetWindowsUseCase {

    private static final int LAST36M_MONTHS = 36;

    private final WindowQueryPort port;

    public GetWindowsUseCase(WindowQueryPort port) {
        this.port = port;
    }

    public List<WindowRange> execute() {
        Optional<LocalDate> latestComplete = port.latestCompleteMonth();
        List<WindowRange> ranges = new ArrayList<>();
        for (TimeWindow window : TimeWindow.values()) {
            ranges.add(resolve(window, latestComplete));
        }
        return ranges;
    }

    private static WindowRange resolve(TimeWindow window, Optional<LocalDate> latestComplete) {
        String code = window.code();
        if (window == TimeWindow.LAST36M) {
            return latestComplete
                    .map(to -> new WindowRange(code, to.minusMonths(LAST36M_MONTHS - 1L), to))
                    .orElseGet(() -> new WindowRange(code, null, null));
        }
        // Year windows: the code is the 4-digit calendar year.
        int year = Integer.parseInt(code);
        return new WindowRange(code, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 1));
    }
}
