package dev.citypulse.hotspots.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.domain.model.MonthCompletenessRecord;
import dev.citypulse.hotspots.domain.model.UnlocatedMonthRecord;
import dev.citypulse.hotspots.domain.port.DataQualityQueryPort;
import dev.citypulse.kernel.Provenance;

@Repository
class DataQualityQueryAdapter implements DataQualityQueryPort {

    private final JdbcClient jdbc;
    private final String findUnlocatedSql;
    private final String findCompletenessSql;
    private final String findProvenanceSql;

    DataQualityQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/hotspots/find_unlocated_months.sql") Resource unlocatedSql,
            @Value("classpath:sql/hotspots/find_month_completeness.sql") Resource completenessSql,
            @Value("classpath:sql/hotspots/find_published_provenance.sql") Resource provenanceSql) throws IOException {
        this.jdbc = jdbc;
        this.findUnlocatedSql = unlocatedSql.getContentAsString(StandardCharsets.UTF_8);
        this.findCompletenessSql = completenessSql.getContentAsString(StandardCharsets.UTF_8);
        this.findProvenanceSql = provenanceSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<UnlocatedMonthRecord> findUnlocatedMonths(String borough) {
        return jdbc.sql(findUnlocatedSql)
                .param("borough", borough)
                .query((rs, rowNum) -> new UnlocatedMonthRecord(
                        rs.getString("borough"),
                        rs.getObject("month", java.time.LocalDate.class),
                        rs.getInt("n_unlocated"),
                        rs.getInt("n_total")
                ))
                .list();
    }

    @Override
    public List<MonthCompletenessRecord> findMonthCompleteness() {
        return jdbc.sql(findCompletenessSql)
                .query((rs, rowNum) -> new MonthCompletenessRecord(
                        rs.getObject("month", java.time.LocalDate.class),
                        rs.getInt("n_crashes"),
                        rs.getBigDecimal("baseline_median"),
                        rs.getString("status")
                ))
                .list();
    }

    @Override
    public Provenance findPublishedProvenance() {
        return jdbc.sql(findProvenanceSql)
                .query((rs, rowNum) -> new Provenance(
                        rs.getObject("run_id", java.util.UUID.class),
                        rs.getObject("published_at", java.time.OffsetDateTime.class),
                        rs.getObject("data_as_of", java.time.LocalDate.class)
                ))
                .optional()
                .orElse(null);
    }
}