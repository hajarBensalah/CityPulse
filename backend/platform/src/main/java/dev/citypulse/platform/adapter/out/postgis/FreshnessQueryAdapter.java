package dev.citypulse.platform.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.platform.domain.model.GridLineage;
import dev.citypulse.platform.domain.model.LatestSnapshot;
import dev.citypulse.platform.domain.model.PublishedRunEntry;
import dev.citypulse.platform.domain.port.FreshnessQueryPort;

@Repository
class FreshnessQueryAdapter implements FreshnessQueryPort {

    private final JdbcClient jdbc;
    private final String findLatestSnapshotsSql;
    private final String findPublishedRunsSql;
    private final String findGridLineageSql;

    FreshnessQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/platform/find_latest_snapshots.sql") Resource snapshotSql,
            @Value("classpath:sql/platform/find_published_runs.sql") Resource publishedSql,
            @Value("classpath:sql/platform/find_grid_lineage.sql") Resource gridSql) throws IOException {
        this.jdbc = jdbc;
        this.findLatestSnapshotsSql = snapshotSql.getContentAsString(StandardCharsets.UTF_8);
        this.findPublishedRunsSql = publishedSql.getContentAsString(StandardCharsets.UTF_8);
        this.findGridLineageSql = gridSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<LatestSnapshot> findLatestSnapshots() {
        return jdbc.sql(findLatestSnapshotsSql)
                .query((rs, rowNum) -> new LatestSnapshot(
                        rs.getString("source"),
                        rs.getObject("retrieved_at", java.time.OffsetDateTime.class),
                        rs.getObject("data_as_of", java.time.LocalDate.class)
                ))
                .list();
    }

    @Override
    public List<PublishedRunEntry> findPublishedRuns() {
        return jdbc.sql(findPublishedRunsSql)
                .query((rs, rowNum) -> new PublishedRunEntry(
                        rs.getString("table_name"),
                        rs.getObject("run_id", java.util.UUID.class),
                        rs.getObject("published_at", java.time.OffsetDateTime.class)
                ))
                .list();
    }

    @Override
    public List<GridLineage> findGridLineage() {
        return jdbc.sql(findGridLineageSql)
                .query((rs, rowNum) -> new GridLineage(
                        rs.getString("table_name"),
                        rs.getObject("run_id", java.util.UUID.class),
                        rs.getObject("published_at", java.time.OffsetDateTime.class),
                        rs.getString("grid_version"),
                        rs.getInt("h3_resolution")
                ))
                .list();
    }
}