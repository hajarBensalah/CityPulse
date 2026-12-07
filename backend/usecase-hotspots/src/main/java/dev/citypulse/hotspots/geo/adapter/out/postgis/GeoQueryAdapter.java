package dev.citypulse.hotspots.geo.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.geo.domain.model.H3CellGeo;
import dev.citypulse.hotspots.geo.domain.model.Nta;
import dev.citypulse.hotspots.geo.domain.model.NtaDetail;
import dev.citypulse.hotspots.geo.domain.port.GeoQueryPort;

@Repository
class GeoQueryAdapter implements GeoQueryPort {

    private final JdbcClient jdbc;
    private final String findNtasSql;
    private final String findNtaDetailSql;
    private final String findCellsByBboxSql;
    private final String findCellsByNtaSql;
    private final String findCellSql;

    GeoQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/geo/find_ntas.sql") Resource findNtasSql,
            @Value("classpath:sql/geo/find_nta_detail.sql") Resource findNtaDetailSql,
            @Value("classpath:sql/geo/find_cells_by_bbox.sql") Resource findCellsByBboxSql,
            @Value("classpath:sql/geo/find_cells_by_nta.sql") Resource findCellsByNtaSql,
            @Value("classpath:sql/geo/find_cell.sql") Resource findCellSql) throws IOException {
        this.jdbc = jdbc;
        this.findNtasSql = findNtasSql.getContentAsString(StandardCharsets.UTF_8);
        this.findNtaDetailSql = findNtaDetailSql.getContentAsString(StandardCharsets.UTF_8);
        this.findCellsByBboxSql = findCellsByBboxSql.getContentAsString(StandardCharsets.UTF_8);
        this.findCellsByNtaSql = findCellsByNtaSql.getContentAsString(StandardCharsets.UTF_8);
        this.findCellSql = findCellSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public List<Nta> findNtas(String borough) {
        return jdbc.sql(findNtasSql)
                .param("borough", borough)
                .query((rs, rowNum) -> new Nta(
                        rs.getString("nta_code"),
                        rs.getString("nta_name"),
                        rs.getString("borough")))
                .list();
    }

    @Override
    public Optional<NtaDetail> findNtaDetail(String ntaCode, double simplifyToleranceDeg) {
        return jdbc.sql(findNtaDetailSql)
                .param("ntaCode", ntaCode)
                .param("simplify", simplifyToleranceDeg)
                .query((rs, rowNum) -> new NtaDetail(
                        rs.getString("nta_code"),
                        rs.getString("nta_name"),
                        rs.getString("borough"),
                        rs.getString("geometry")))
                .optional();
    }

    @Override
    public List<H3CellGeo> findCellsByBbox(
            double minLon, double minLat, double maxLon, double maxLat, int limit) {
        return jdbc.sql(findCellsByBboxSql)
                .param("minLon", minLon)
                .param("minLat", minLat)
                .param("maxLon", maxLon)
                .param("maxLat", maxLat)
                .param("limit", limit)
                .query(cellMapper())
                .list();
    }

    @Override
    public List<H3CellGeo> findCellsByNta(String ntaCode, int limit) {
        return jdbc.sql(findCellsByNtaSql)
                .param("ntaCode", ntaCode)
                .param("limit", limit)
                .query(cellMapper())
                .list();
    }

    @Override
    public Optional<H3CellGeo> findCell(String cellId) {
        return jdbc.sql(findCellSql)
                .param("cellId", cellId)
                .query(cellMapper())
                .optional();
    }

    private static org.springframework.jdbc.core.RowMapper<H3CellGeo> cellMapper() {
        return (rs, rowNum) -> new H3CellGeo(
                rs.getString("cell_id"),
                rs.getString("nta_code"),
                rs.getString("borough"),
                rs.getString("grid_version"),
                rs.getString("geometry"));
    }
}
