package dev.citypulse.hotspots.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.domain.model.ClusterRecord;
import dev.citypulse.hotspots.domain.port.ClusterQueryPort;
import dev.citypulse.kernel.Provenance;

@Repository
class ClusterQueryAdapter implements ClusterQueryPort {

    private static final String TABLE = "hotspots.cluster";

    private final JdbcClient jdbc;
    private final String findClustersSql;
    private final String publishedRunIdSql;

    // Lazy self-reference: the cached read must go through the Spring proxy
    // (a direct this.* call would skip the @Cacheable interceptor).
    private final ClusterQueryAdapter self;

    ClusterQueryAdapter(
            JdbcClient jdbc,
            @Lazy ClusterQueryAdapter self,
            @Value("classpath:sql/hotspots/find_clusters.sql") Resource findClustersSql,
            @Value("classpath:sql/hotspots/published_run_id.sql") Resource publishedRunIdSql) throws IOException {
        this.jdbc = jdbc;
        this.self = self;
        this.findClustersSql = findClustersSql.getContentAsString(StandardCharsets.UTF_8);
        this.publishedRunIdSql = publishedRunIdSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<ClusterRecord> findClusters(String timeWindow, String variable) {
        UUID runId = currentPublishedRunId();
        if (runId == null) {
            return List.of();
        }
        return self.clustersForRun(runId, timeWindow, variable);
    }

    /**
     * Published clusters cached under the live run_id; a republish changes the
     * run_id and invalidates the cache. The optional variable filter is part of
     * the key ('*' when null).
     */
    @Cacheable(cacheNames = "clusterList",
               key = "#runId + '|' + #timeWindow + '|' + (#variable == null ? '*' : #variable)")
    public List<ClusterRecord> clustersForRun(UUID runId, String timeWindow, String variable) {
        return jdbc.sql(findClustersSql)
                .param("timeWindow", timeWindow)
                .param("variable", variable)
                .query((rs, rowNum) -> new ClusterRecord(
                        rs.getString("cluster_id"),
                        rs.getString("time_window"),
                        rs.getString("variable"),
                        rs.getInt("n_cells"),
                        rs.getString("geometry"),
                        new Provenance(
                                rs.getObject("run_id", java.util.UUID.class),
                                rs.getObject("published_at", java.time.OffsetDateTime.class),
                                rs.getObject("data_as_of", java.time.LocalDate.class)
                        )
                ))
                .list();
    }

    private UUID currentPublishedRunId() {
        return jdbc.sql(publishedRunIdSql)
                .param("tableName", TABLE)
                .query(UUID.class)
                .optional()
                .orElse(null);
    }
}
