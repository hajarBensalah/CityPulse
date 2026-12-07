package dev.citypulse.hotspots.domain.port;

import dev.citypulse.hotspots.domain.model.CellContext;
import dev.citypulse.hotspots.domain.model.CrashPoint;

import java.util.List;
import java.util.Optional;

public interface CrashPointQueryPort {

    /** True if the cell exists in {@code ref.h3_cell} (independent of any crash data). */
    boolean cellExists(String cellId);

    /** The cell's NTA/borough context, or empty if the cell is unknown. */
    Optional<CellContext> findCellContext(String cellId);

    /**
     * Every published crash inside one cell, newest first (crash_date desc, then
     * time, then collision_id). Only rows of the live {@code ops.published_run} for
     * {@code hotspots.crash_point} are returned; the full per-cell list is cached by
     * run_id so date/severity filtering and paging happen in the application layer.
     */
    List<CrashPoint> findCrashes(String cellId);
}
