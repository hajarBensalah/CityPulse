package dev.citypulse.hotspots.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.domain.model.CellContext;
import dev.citypulse.hotspots.domain.model.CrashPoint;
import dev.citypulse.hotspots.domain.port.CrashPointQueryPort;
import dev.citypulse.kernel.Provenance;

@Repository
class CrashPointQueryAdapter implements CrashPointQueryPort {

    private static final String TABLE = "hotspots.crash_point";

    private final JdbcClient jdbc;
    private final String findCrashesSql;
    private final String findCellContextSql;
    private final String cellExistsSql;
    private final String publishedRunIdSql;

    // Self-reference (lazy) so the cached per-cell read goes through the Spring
    // proxy — the same pattern as GistarQueryAdapter.
    private final CrashPointQueryAdapter self;

    CrashPointQueryAdapter(
            JdbcClient jdbc,
            @Lazy CrashPointQueryAdapter self,
            @Value("classpath:sql/hotspots/find_crashes.sql") Resource findCrashesSql,
            @Value("classpath:sql/hotspots/find_cell_context.sql") Resource findCellContextSql,
            @Value("classpath:sql/hotspots/cell_exists.sql") Resource cellExistsSql,
            @Value("classpath:sql/hotspots/published_run_id.sql") Resource publishedRunIdSql)
            throws IOException {
        this.jdbc = jdbc;
        this.self = self;
        this.findCrashesSql = findCrashesSql.getContentAsString(StandardCharsets.UTF_8);
        this.findCellContextSql = findCellContextSql.getContentAsString(StandardCharsets.UTF_8);
        this.cellExistsSql = cellExistsSql.getContentAsString(StandardCharsets.UTF_8);
        this.publishedRunIdSql = publishedRunIdSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public boolean cellExists(String cellId) {
        return Boolean.TRUE.equals(
                jdbc.sql(cellExistsSql).param("cellId", cellId).query(Boolean.class).single());
    }

    @Override
    public Optional<CellContext> findCellContext(String cellId) {
        return jdbc.sql(findCellContextSql)
                .param("cellId", cellId)
                .query((rs, rowNum) -> new CellContext(
                        rs.getString("cell_id"),
                        rs.getString("nta_code"),
                        rs.getString("nta_name"),
                        rs.getString("borough")))
                .optional();
    }

    @Override
    public List<CrashPoint> findCrashes(String cellId) {
        UUID runId = currentPublishedRunId();
        if (runId == null) {
            return List.of();   // nothing published → no crashes, nothing to cache
        }
        return self.crashesForRun(runId, cellId);
    }

    /**
     * The whole published crash history of one cell, cached under the live run_id.
     * A republish rewrites that run_id (see published_run_id.sql), so stale entries
     * are never served and no explicit eviction is needed.
     */
    @Cacheable(cacheNames = "cellCrashes", key = "#runId + '|' + #cellId")
    public List<CrashPoint> crashesForRun(UUID runId, String cellId) {
        return jdbc.sql(findCrashesSql)
                .param("cellId", cellId)
                .query((rs, rowNum) -> new CrashPoint(
                        rs.getString("collision_id"),
                        rs.getString("cell_id"),
                        rs.getObject("crash_date", LocalDate.class),
                        rs.getObject("crash_time", LocalTime.class),
                        rs.getString("geometry"),
                        rs.getString("severity"),
                        rs.getInt("n_killed"),
                        rs.getInt("n_injured"),
                        rs.getInt("n_ped_injured"),
                        rs.getInt("n_cyc_injured"),
                        rs.getInt("n_moto_injured"),
                        rs.getString("on_street"),
                        rs.getString("cross_street"),
                        rs.getString("factor_1"),
                        rs.getString("vehicle_type_1"),
                        new Provenance(
                                rs.getObject("run_id", UUID.class),
                                rs.getObject("published_at", OffsetDateTime.class),
                                rs.getObject("data_as_of", LocalDate.class))))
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
