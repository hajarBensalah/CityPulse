package dev.citypulse.hotspots.domain.port;

import dev.citypulse.hotspots.domain.model.CellMonthRecord;
import dev.citypulse.kernel.Month;

import java.util.List;

public interface CellMonthFactQueryPort {

    /** Returns true if the cell exists in ref.h3_cell (independent of data). */
    boolean cellExists(String cellId);

    /**
     * Returns published monthly facts for one cell in [from, to], ordered by month ASC.
     * Only rows whose run_id matches ops.published_run for hotspots.cell_month_fact are returned.
     */
    List<CellMonthRecord> findCellMonths(String cellId, Month from, Month to);
}
