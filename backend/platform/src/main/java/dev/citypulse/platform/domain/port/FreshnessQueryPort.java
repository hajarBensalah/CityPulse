package dev.citypulse.platform.domain.port;

import dev.citypulse.platform.domain.model.LatestSnapshot;
import dev.citypulse.platform.domain.model.PublishedRunEntry;

import java.util.List;

public interface FreshnessQueryPort {

    /** Latest snapshot record per source (most-recently retrieved). */
    List<LatestSnapshot> findLatestSnapshots();

    /** All rows from ops.published_run (one per published table). */
    List<PublishedRunEntry> findPublishedRuns();
}
