package dev.citypulse.hotspots.domain.port;

import dev.citypulse.hotspots.domain.model.GistarCell;

import java.util.List;

public interface GistarQueryPort {

    /**
     * All published Gi* results for one (time_window, variable) family — the
     * complete, dense set of tests the backend needs for p-value correction.
     * Only rows whose run_id matches ops.published_run for hotspots.cell_gistar
     * are returned. No borough filter or limit is applied here.
     */
    List<GistarCell> findGistar(String timeWindow, String variable);

    /**
     * Whether the cell id exists at all in ref.h3_cell. Lets the per-cell Gi*
     * endpoint tell an unknown cell (404) apart from a known cell that is simply
     * outside the Gi* universe for the requested window/variable (200, no data).
     */
    boolean cellExists(String cellId);
}
