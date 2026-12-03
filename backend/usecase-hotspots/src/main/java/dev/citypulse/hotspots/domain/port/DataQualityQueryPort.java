package dev.citypulse.hotspots.domain.port;

import dev.citypulse.hotspots.domain.model.MonthCompletenessRecord;
import dev.citypulse.hotspots.domain.model.UnlocatedMonthRecord;
import dev.citypulse.kernel.Provenance;

import java.util.List;

public interface DataQualityQueryPort {

    /**
     * Unlocated crash share per borough per month.
     * Pass null to get all boroughs.
     */
    List<UnlocatedMonthRecord> findUnlocatedMonths(String borough);

    /** All month completeness flags for the published run. */
    List<MonthCompletenessRecord> findMonthCompleteness();

    /** Provenance of the currently published hotspots run. */
    Provenance findPublishedProvenance();
}
