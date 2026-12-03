package dev.citypulse.hotspots.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.domain.model.GistarCell;
import dev.citypulse.hotspots.domain.port.GistarQueryPort;
import dev.citypulse.kernel.Provenance;

@Repository
class GistarQueryAdapter implements GistarQueryPort {

    private final JdbcClient jdbc;
    private final String findGistarSql;

    GistarQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/hotspots/find_gistar.sql") Resource findGistarSql) throws IOException {
        this.jdbc = jdbc;
        this.findGistarSql = findGistarSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<GistarCell> findGistar(String timeWindow, String variable) {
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
}
