package dev.citypulse.platform.domain.port;

import dev.citypulse.platform.domain.model.GridLineage;
import dev.citypulse.platform.domain.model.LatestSnapshot;
import dev.citypulse.platform.domain.model.PublishedRunEntry;

import java.util.List;

public interface FreshnessQueryPort {

    /**
     * Freshness per source, derived only from ops.published_run: the snapshot of
     * the most-recently published run for each source. Sources whose only runs
     * never published (contract v1.1, Decision 6) do not appear.
     */
    List<LatestSnapshot> findLatestSnapshots();

    /** All rows from ops.published_run (one per published table). */
    List<PublishedRunEntry> findPublishedRuns();

    /** Grid provenance for the published reference tables (ref.nta, ref.h3_cell). */
    List<GridLineage> findGridLineage();
}
