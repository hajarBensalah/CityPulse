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
     * Clusters for one time window.
     *
     * @param rawWindow   time window code (required)
     * @param rawVariable optional variable code — validated for forward
     *                    compatibility but NOT used to filter, because
     *                    hotspots.cluster has no variable dimension in v1
     *                    (see OPEN QUESTIONS).
     * @throws IllegalArgumentException on bad window or (if present) variable
     */
    public List<ClusterRecord> execute(String rawWindow, String rawVariable) {
        TimeWindow window = TimeWindow.fromCode(rawWindow);
        if (rawVariable != null && !rawVariable.isBlank()) {
            Variable.fromCode(rawVariable); // validate only
        }
        return port.findClusters(window.code());
    }
}
