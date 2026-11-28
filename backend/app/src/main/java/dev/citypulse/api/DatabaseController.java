package dev.citypulse.api;


import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/database")
public class DatabaseController {

    private final JdbcClient jdbcClient;

    public DatabaseController(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @GetMapping("/postgis")
    public String checkPostGIS() {

        return jdbcClient.sql(
                "SELECT PostGIS_Full_Version()"
        ).query(String.class).single();
    }
}