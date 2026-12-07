package dev.citypulse.hotspots.adapter.out.postgis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.citypulse.hotspots.domain.port.WindowQueryPort;

@Repository
class WindowQueryAdapter implements WindowQueryPort {

    private final JdbcClient jdbc;
    private final String latestCompleteMonthSql;

    WindowQueryAdapter(
            JdbcClient jdbc,
            @Value("classpath:sql/hotspots/latest_complete_month.sql") Resource latestCompleteMonthSql)
            throws IOException {
        this.jdbc = jdbc;
        this.latestCompleteMonthSql = latestCompleteMonthSql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Override
    public Optional<LocalDate> latestCompleteMonth() {
        // max(...) over an empty/absent published set yields a single NULL row.
        return jdbc.sql(latestCompleteMonthSql)
                .query(LocalDate.class)
                .optional();
    }
}
