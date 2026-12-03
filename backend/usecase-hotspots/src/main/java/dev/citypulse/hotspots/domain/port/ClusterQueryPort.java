package dev.citypulse.hotspots.domain.port;

import dev.citypulse.hotspots.domain.model.ClusterRecord;

import java.util.List;

public interface ClusterQueryPort {

    /**
     * Published clusters for one time window, largest first. Only rows whose
     * run_id matches ops.published_run for hotspots.cluster are returned.
     */
    List<ClusterRecord> findClusters(String timeWindow);
}
