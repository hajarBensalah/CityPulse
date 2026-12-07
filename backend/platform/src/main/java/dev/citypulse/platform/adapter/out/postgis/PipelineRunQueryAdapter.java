package dev.citypulse.platform.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.platform.domain.model.PipelineRunSummary;
import dev.citypulse.platform.domain.port.PipelineRunQueryPort;

@Repository
class PipelineRunQueryAdapter implements PipelineRunQueryPort {

    private final JdbcClient jdbc;
    private final String findLatestRunsSql;

    PipelineRunQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/platform/find_latest_runs.sql") Resource sql) throws IOException {
        this.jdbc = jdbc;
        this.findLatestRunsSql = sql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<PipelineRunSummary> findLatestRuns(String job, int limit) {
        return jdbc.sql(findLatestRunsSql)
                .param("job", job)
                .param("limit", limit)
                .query((rs, rowNum) -> new PipelineRunSummary(
                        rs.getObject("run_id", java.util.UUID.class),
                        rs.getString("job"),
                        rs.getString("git_sha"),
                        rs.getString("spark_version"),
                        rs.getString("sedona_version"),
                        rs.getString("method_version"),
                        rs.getString("grid_version"),
                        rs.getInt("h3_resolution"),
                        (Integer) rs.getObject("rows_read"),
                        (Integer) rs.getObject("rows_valid"),
                        (Integer) rs.getObject("rows_rejected"),
                        rs.getString("status"),
                        rs.getString("error_message"),
                        rs.getObject("started_at", java.time.OffsetDateTime.class),
                        rs.getObject("finished_at", java.time.OffsetDateTime.class)
                ))
                .list();
    }
}