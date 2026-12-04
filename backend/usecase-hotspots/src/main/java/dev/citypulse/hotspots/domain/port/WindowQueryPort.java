package dev.citypulse.hotspots.domain.port;

import java.time.LocalDate;
import java.util.Optional;

/** Reads the facts needed to resolve dynamic time windows (contract v1.2 G2). */
public interface WindowQueryPort {

    /**
     * The latest month flagged {@code COMPLETE} in the published
     * {@code hotspots.month_completeness}, as a first-of-month date. Empty when
     * no completeness run is published. This anchors the {@code last36m} window:
     * a partly loaded current month (flagged {@code INCOMPLETE_MONTH}) is never
     * its upper bound.
     */
    Optional<LocalDate> latestCompleteMonth();
}
