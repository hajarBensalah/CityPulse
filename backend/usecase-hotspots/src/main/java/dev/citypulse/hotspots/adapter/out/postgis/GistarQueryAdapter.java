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

import dev.citypulse.hotspots.domain.model.GistarCell;
import dev.citypulse.hotspots.domain.port.GistarQueryPort;
import dev.citypulse.kernel.Provenance;

@Repository
class GistarQueryAdapter implements GistarQueryPort {

    private static final String TABLE = "hotspots.cell_gistar";

    private final JdbcClient jdbc;
    private final String findGistarSql;
    private final String cellExistsSql;
    private final String publishedRunIdSql;

    // Self-reference (lazy to break the construction cycle) so the cached family
    // read goes through the Spring proxy — a plain this.familyForRun(...) call
    // would bypass the @Cacheable interceptor.
    private final GistarQueryAdapter self;

    GistarQueryAdapter(
            JdbcClient jdbc,
            @Lazy GistarQueryAdapter self,
            @Value("classpath:sql/hotspots/find_gistar.sql") Resource findGistarSql,
            @Value("classpath:sql/hotspots/cell_exists.sql") Resource cellExistsSql,
            @Value("classpath:sql/hotspots/published_run_id.sql") Resource publishedRunIdSql) throws IOException {
        this.jdbc = jdbc;
        this.self = self;
        this.findGistarSql = findGistarSql.getContentAsString(StandardCharsets.UTF_8);
        this.cellExistsSql = cellExistsSql.getContentAsString(StandardCharsets.UTF_8);
        this.publishedRunIdSql = publishedRunIdSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<GistarCell> findGistar(String timeWindow, String variable) {
        UUID runId = currentPublishedRunId();
        if (runId == null) {
            return List.of();   // nothing published → no family, and nothing to cache
        }
        return self.familyForRun(runId, timeWindow, variable);
    }

    /**
     * The published Gi* family, cached under the live run_id. A republish changes
     * the run_id (see published_run_id.sql), so old entries are never served.
     */
    @Cacheable(cacheNames = "gistarFamily", key = "#runId + '|' + #timeWindow + '|' + #variable")
    public List<GistarCell> familyForRun(UUID runId, String timeWindow, String variable) {
        return jdbc.sql(findGistarSql)
                .param("timeWindow", timeWindow)
                .param("variable", variable)
                .query((rs, rowNum) -> new GistarCell(
                        rs.getString("cell_id"),
                        rs.getString("borough"),
                        rs.getDouble("z_score"),
                        rs.getDouble("p_value"),
                        new Provenance(
                                rs.getObject("run_id", java.util.UUID.class),
                                rs.getObject("published_at", java.time.OffsetDateTime.class),
                                rs.getObject("data_as_of", java.time.LocalDate.class)
                        )
                ))
                .list();
    }

    @Override
    public boolean cellExists(String cellId) {
        return Boolean.TRUE.equals(
                jdbc.sql(cellExistsSql)
                        .param("cellId", cellId)
                        .query(Boolean.class)
                        .single());
    }

    private UUID currentPublishedRunId() {
        return jdbc.sql(publishedRunIdSql)
                .param("tableName", TABLE)
                .query(UUID.class)
                .optional()
                .orElse(null);
    }
}
