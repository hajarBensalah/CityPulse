package dev.citypulse.platform.application;

import dev.citypulse.platform.domain.model.FreshnessStatus;
import dev.citypulse.platform.domain.model.GridLineage;
import dev.citypulse.platform.domain.model.LatestSnapshot;
import dev.citypulse.platform.domain.model.PublishedRunEntry;
import dev.citypulse.platform.domain.model.SourceFreshness;
import dev.citypulse.platform.domain.port.FreshnessQueryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
public class GetFreshnessUseCase {

    private final FreshnessQueryPort port;
    private final int staleDays;

    public GetFreshnessUseCase(
            FreshnessQueryPort port,
            @Value("${citypulse.freshness.stale-threshold-days:14}") int staleDays) {
        this.port = port;
        this.staleDays = staleDays;
    }

    public FreshnessResponse execute() {
        LocalDate threshold = LocalDate.now().minusDays(staleDays);

        List<SourceFreshness> sources = port.findLatestSnapshots().stream()
                .map(ss -> toFreshness(ss, threshold))
                .toList();

        List<PublishedRunEntry> published = port.findPublishedRuns();
        List<GridLineage> grid = port.findGridLineage();
        return new FreshnessResponse(sources, published, grid);
    }

    private SourceFreshness toFreshness(LatestSnapshot ss, LocalDate threshold) {
        FreshnessStatus status;
        if (ss.dataAsOf() == null) {
            status = FreshnessStatus.UNKNOWN;
        } else if (ss.dataAsOf().isBefore(threshold)) {
            status = FreshnessStatus.STALE;
        } else {
            status = FreshnessStatus.OK;
        }
        return new SourceFreshness(ss.source(), ss.retrievedAt(), ss.dataAsOf(), status);
    }
}
