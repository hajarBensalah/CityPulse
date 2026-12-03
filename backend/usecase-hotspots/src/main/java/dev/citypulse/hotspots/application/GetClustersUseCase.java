package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.ClusterRecord;
import dev.citypulse.hotspots.domain.port.ClusterQueryPort;
import dev.citypulse.kernel.TimeWindow;
import dev.citypulse.kernel.Variable;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GetClustersUseCase {

    private final ClusterQueryPort port;

    public GetClustersUseCase(ClusterQueryPort port) {
        this.port = port;
    }

    /**
     * Clusters for one time window, optionally narrowed to one outcome variable.
     *
     * @param rawWindow   time window code (required)
     * @param rawVariable optional variable code — when present it is validated
     *                    and filters the result; when absent every variable for
     *                    the window is returned. Since v1.1 / V9 hotspots.cluster
     *                    carries a variable dimension (PK is
     *                    (cluster_id, time_window, variable)).
     * @throws IllegalArgumentException on bad window or (if present) variable
     */
    public List<ClusterRecord> execute(String rawWindow, String rawVariable) {
        TimeWindow window = TimeWindow.fromCode(rawWindow);
        String variableFilter = (rawVariable == null || rawVariable.isBlank())
                ? null
                : Variable.fromCode(rawVariable).code();
        return port.findClusters(window.code(), variableFilter);
    }
}
