package dev.citypulse.hotspots.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.domain.model.ClusterRecord;
import dev.citypulse.hotspots.domain.port.ClusterQueryPort;
import dev.citypulse.kernel.Provenance;

@Repository
class ClusterQueryAdapter implements ClusterQueryPort {

    private final JdbcClient jdbc;
    private final String findClustersSql;

    ClusterQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/hotspots/find_clusters.sql") Resource findClustersSql) throws IOException {
        this.jdbc = jdbc;
        this.findClustersSql = findClustersSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<ClusterRecord> findClusters(String timeWindow, String variable) {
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
}
