package dev.citypulse.hotspots.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.domain.model.CellMonthRecord;
import dev.citypulse.hotspots.domain.port.CellMonthFactQueryPort;
import dev.citypulse.kernel.DataNature;
import dev.citypulse.kernel.Month;
import dev.citypulse.kernel.Provenance;

@Repository
class CellMonthFactQueryAdapter implements CellMonthFactQueryPort {

    private final JdbcClient jdbc;
    private final String cellExistsSql;
    private final String findCellMonthsSql;

    CellMonthFactQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/hotspots/cell_exists.sql") Resource cellExistsSql,
            @Value("classpath:sql/hotspots/find_cell_months.sql") Resource findCellMonthsSql) throws IOException {
        this.jdbc = jdbc;
        this.cellExistsSql = cellExistsSql.getContentAsString(StandardCharsets.UTF_8);
        this.findCellMonthsSql = findCellMonthsSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public boolean cellExists(String cellId) {
        return Boolean.TRUE.equals(
                jdbc.sql(cellExistsSql)
                        .param("cellId", cellId)
                        .query(Boolean.class)
                        .single()
        );
    }

    @Override
    public List<CellMonthRecord> findCellMonths(String cellId, Month from, Month to) {
        return jdbc.sql(findCellMonthsSql)
                .param("cellId", cellId)
                .param("from", from.value())
                .param("to", to.value())
                .query((rs, rowNum) -> new CellMonthRecord(
                        rs.getString("cell_id"),
                        rs.getObject("month", java.time.LocalDate.class),
                        rs.getInt("n_fatal"),
                        rs.getInt("n_injury"),
                        rs.getInt("n_no_injury"),
                        rs.getInt("n_cyclist_hurt"),
                        DataNature.OBSERVED,
                        new Provenance(
                                rs.getObject("run_id", java.util.UUID.class),
                                rs.getObject("published_at", java.time.OffsetDateTime.class),
                                rs.getObject("data_as_of", java.time.LocalDate.class)
                        )
                ))
                .list();
    }
}