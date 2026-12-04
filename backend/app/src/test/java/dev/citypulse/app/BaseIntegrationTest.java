package dev.citypulse.app;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
abstract class BaseIntegrationTest {

    private static final String CUSTOM_IMAGE;

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES;

    static {
        CUSTOM_IMAGE = new ImageFromDockerfile("citypulse-test/postgis-h3:17-3.7", false)
                .withDockerfileFromBuilder(b -> b
                        .from("postgis/postgis:17-3.7")
                        .run("apt-get update " +
                             "&& apt-get install -y --no-install-recommends postgresql-17-h3 " +
                             "&& rm -rf /var/lib/apt/lists/*")
                        .build())
                .get();

        POSTGRES = new PostgreSQLContainer(
                DockerImageName.parse(CUSTOM_IMAGE).asCompatibleSubstituteFor("postgres"))
                .withDatabaseName("citypulse")
                .withUsername("citypulse")
                .withPassword("citypulse_test");
        POSTGRES.start();
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcClient jdbcClient;

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected CacheManager cacheManager;

    @BeforeAll
    static void createLoginRoles(@Autowired DataSource ds) throws SQLException {
        try (Connection c = ds.getConnection()) {
            c.createStatement().execute(
                "DO $$ BEGIN " +
                "  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'cp_writer_test') THEN " +
                "    CREATE USER cp_writer_test PASSWORD 'writer' IN ROLE citypulse_writer; " +
                "  END IF; " +
                "END $$");
        }
    }

    protected void loadFixture(String classpathResource) {
        var populator = new ResourceDatabasePopulator(new ClassPathResource(classpathResource));
        populator.setSeparator(";");
        populator.setIgnoreFailedDrops(false);
        populator.execute(dataSource);
    }

    @AfterEach
    void cleanUp() {
        loadFixture("fixtures/cleanup.sql");
        // Caches are keyed by published run_id, but fixtures reuse run_ids across
        // tests — clear so one test's published data can't leak into the next.
        for (String name : cacheManager.getCacheNames()) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        }
    }

    protected String baseUrl() {
        return "http://localhost:" + port;
    }
}