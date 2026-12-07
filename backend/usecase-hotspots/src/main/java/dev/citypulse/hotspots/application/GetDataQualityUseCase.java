package dev.citypulse.hotspots.application;

import dev.citypulse.hotspots.domain.model.DataQualityReport;
import dev.citypulse.hotspots.domain.model.MonthCompletenessRecord;
import dev.citypulse.hotspots.domain.model.UnlocatedMonthRecord;
import dev.citypulse.hotspots.domain.port.DataQualityQueryPort;
import dev.citypulse.kernel.Provenance;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GetDataQualityUseCase {

    private final DataQualityQueryPort port;

    public GetDataQualityUseCase(DataQualityQueryPort port) {
        this.port = port;
    }

    /**
     * @param borough borough filter, or {@code null} for all boroughs
     */
    public DataQualityReport execute(String borough) {
        List<UnlocatedMonthRecord> unlocated = port.findUnlocatedMonths(borough);
        List<MonthCompletenessRecord> completeness = port.findMonthCompleteness();
        Provenance provenance = port.findPublishedProvenance();
        return new DataQualityReport(borough, unlocated, completeness, provenance);
    }
}
