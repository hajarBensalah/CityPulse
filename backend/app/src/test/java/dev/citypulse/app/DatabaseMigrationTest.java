package dev.citypulse.app;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for the PostGIS database layer.
 *
 * Container: postgis/postgis:17-3.7 extended with postgresql-17-h3.
 * Flyway runs all V1–V9 migrations automatically on context startup.
 * Tests verify: migrations, CHECK constraints, publish() atomicity,
 * and reader-role permission enforcement (no INSERT, no EXECUTE on publish).
 */
@SpringBootTest
@Testcontainers
class DatabaseMigrationTest {

    // Build the custom image (postgis + h3-pg) once per test run.
    private static final String CUSTOM_IMAGE;

    static {
        CUSTOM_IMAGE = new ImageFromDockerfile("citypulse-test/postgis-h3:17-3.7", false)
                .withDockerfileFromBuilder(b -> b
                        .from("postgis/postgis:17-3.7")
                        .run("apt-get update " +
                             "&& apt-get install -y --no-install-recommends postgresql-17-h3 " +
                             "&& rm -rf /var/lib/apt/lists/*")
                        .build())
                .get(); // blocks until Docker image is built
    }

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse(CUSTOM_IMAGE).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("citypulse")
            .withUsername("citypulse")
            .withPassword("citypulse_test");

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbcClient;

    // ── Setup: create login users for role-based tests ──────────────────────

    @BeforeAll
    static void createLoginRoles(@Autowired DataSource ds) throws SQLException {
        try (Connection c = ds.getConnection()) {
            c.createStatement().execute(
                "DO $$ BEGIN " +
                "  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'cp_writer_test') THEN " +
                "    CREATE USER cp_writer_test PASSWORD 'writer' IN ROLE citypulse_writer; " +
                "  END IF; " +
                "END $$");
            c.createStatement().execute(
                "DO $$ BEGIN " +
                "  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'cp_reader_test') THEN " +
                "    CREATE USER cp_reader_test PASSWORD 'reader' IN ROLE citypulse_reader; " +
                "  END IF; " +
                "END $$");
        }
    }

    // ── 1. Migrations apply cleanly ─────────────────────────────────────────

    @Test
    void allMigrationsApplyCleanly() {
        // Spring context started → Flyway ran V1–V7 → no exception.
        // Verify PostGIS extension is present.
        String version = jdbcClient.sql("SELECT PostGIS_Full_Version()")
                .query(String.class).single();
        assertThat(version).contains("POSTGIS=");

        // Verify h3 extension is present.
        long h3Count = jdbcClient.sql(
                "SELECT COUNT(*) FROM pg_extension WHERE extname = 'h3'")
                .query(Long.class).single();
        assertThat(h3Count).isEqualTo(1);

        // Verify all schemas exist.
        for (String schema : new String[]{"ref", "ops", "hotspots", "staging"}) {
            long cnt = jdbcClient.sql(
                    "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = :s")
                    .param("s", schema)
                    .query(Long.class).single();
            assertThat(cnt).as("schema %s exists", schema).isEqualTo(1);
        }
    }

    // ── 2. CHECK constraints ────────────────────────────────────────────────

    @Test
    void checkConstraint_negativeCrashCount_isRejected() {
        // Insert a valid source_snapshot + pipeline_run so the FK is satisfied.
        UUID snapshotId = insertSnapshot();
        UUID runId      = insertRunning(snapshotId);
        String validCell = insertValidCell();

        assertThatThrownBy(() ->
            jdbcClient.sql("""
                INSERT INTO hotspots.cell_month_fact
                    (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id)
                VALUES (:cell, '2025-01-01', -1, 0, 1, 0, :run)
                """)
            .param("cell", validCell)
            .param("run",  runId)
            .update()
        ).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void checkConstraint_uppercaseCellId_isRejected() {
        assertThatThrownBy(() ->
            jdbcClient.sql("""
                INSERT INTO ref.h3_cell (cell_id, resolution, geom, grid_version)
                VALUES ('892A100D67BFFFF', 9,
                        ST_GeomFromText('POLYGON((0 0,1 0,1 1,0 1,0 0))', 4326),
                        'test-v1')
                """)
            .update()
        ).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void checkConstraint_pValueOutOfRange_isRejected() {
        UUID snapshotId = insertSnapshot();
        UUID runId      = insertRunning(snapshotId);
        String validCell = insertValidCell();

        assertThatThrownBy(() ->
            jdbcClient.sql("""
                INSERT INTO hotspots.cell_gistar
                    (cell_id, time_window, variable, z_score, p_value, run_id)
                VALUES (:cell, 'last36m', 'n_fatal', 2.5, 1.5, :run)
                """)
            .param("cell", validCell)
            .param("run",  runId)
            .update()
        ).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void checkConstraint_monthNotFirstOfMonth_isRejected() {
        UUID snapshotId = insertSnapshot();
        UUID runId      = insertRunning(snapshotId);
        String validCell = insertValidCell();

        assertThatThrownBy(() ->
            jdbcClient.sql("""
                INSERT INTO hotspots.cell_month_fact
                    (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id)
                VALUES (:cell, '2026-01-15', 0, 0, 1, 0, :run)
                """)
            .param("cell", validCell)
            .param("run",  runId)
            .update()
        ).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ── 3. publish() atomicity ──────────────────────────────────────────────

    @Test
    void publish_rollsBackOnConstraintViolation() {
        // Arrange: pre-existing fact row.
        UUID snap1   = insertSnapshot();
        UUID run1    = insertRunning(snap1);
        String cell  = insertValidCell();
        finaliseRun(run1, 1, 1, 0);

        jdbcClient.sql("""
            INSERT INTO hotspots.cell_month_fact
                (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id)
            VALUES (:cell, '2024-01-01', 1, 0, 0, 0, :run)
            """)
            .param("cell", cell)
            .param("run",  run1)
            .update();
        // Mark run1 SUCCESS manually (bypassing publish) so the initial row is "live".
        jdbcClient.sql("UPDATE ops.pipeline_run SET status='SUCCESS', finished_at=now() WHERE run_id=:r")
                .param("r", run1).update();

        // Act: second run loads a row with n_fatal = -1 (violates CHECK).
        UUID snap2 = insertSnapshot();
        UUID run2  = insertRunning(snap2);
        finaliseRun(run2, 1, 0, 1);

        jdbcClient.sql("""
            INSERT INTO ops.pipeline_rejection (run_id, reason, n_rows)
            VALUES (:r, 'NEGATIVE_COUNT', 1)
            """).param("r", run2).update();

        jdbcClient.sql("""
            INSERT INTO staging.cell_month_fact
                (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id)
            VALUES (:cell, '2024-01-01', -1, 0, 1, 0, :run)
            """)
            .param("cell", cell)
            .param("run",  run2)
            .update();

        // publish() should raise because staging row violates CHECK on the target.
        assertThatThrownBy(() ->
            jdbcClient.sql("SELECT ops.publish(:r, ARRAY['hotspots.cell_month_fact']::text[])")
                .param("r", run2)
                .query(Void.class).optional()
        ).isInstanceOf(Exception.class);

        // Assert: original row (n_fatal=1 from run1) is still present.
        Integer nFatal = jdbcClient.sql("""
                SELECT n_fatal FROM hotspots.cell_month_fact
                WHERE cell_id = :cell AND month = '2024-01-01'
                """)
                .param("cell", cell)
                .query(Integer.class).single();
        assertThat(nFatal).isEqualTo(1);
    }

    // ── 4. Reader role cannot INSERT ────────────────────────────────────────

    @Test
    void readerRole_cannotInsertIntoCellMonthFact() throws SQLException {
        Properties props = new Properties();
        props.setProperty("user",     "cp_reader_test");
        props.setProperty("password", "reader");

        String jdbcUrl = POSTGRES.getJdbcUrl();

        try (Connection readerConn = DriverManager.getConnection(jdbcUrl, props)) {
            assertThatThrownBy(() ->
                readerConn.createStatement().execute(
                    "INSERT INTO hotspots.cell_month_fact " +
                    "(cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id) " +
                    "VALUES ('892a100d67bffff', '2025-01-01', 0, 0, 1, 0, gen_random_uuid())")
            ).isInstanceOf(SQLException.class)
             .hasMessageContaining("permission denied");
        }
    }

    // ── 5. Reader role cannot EXECUTE ops.publish ───────────────────────────

    @Test
    void readerRole_cannotExecutePublish() throws SQLException {
        // V9 REVOKEs EXECUTE on ops.publish from PUBLIC and grants it only to
        // citypulse_writer; EXECUTE is checked before the body runs, so the
        // dummy run_id never matters.
        Properties props = new Properties();
        props.setProperty("user",     "cp_reader_test");
        props.setProperty("password", "reader");

        String jdbcUrl = POSTGRES.getJdbcUrl();

        try (Connection readerConn = DriverManager.getConnection(jdbcUrl, props)) {
            assertThatThrownBy(() ->
                readerConn.createStatement().execute(
                    "SELECT ops.publish(gen_random_uuid(), ARRAY['hotspots.cluster']::text[])")
            ).isInstanceOf(SQLException.class)
             .hasMessageContaining("permission denied");
        }
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private UUID insertSnapshot() {
        return jdbcClient.sql("""
            INSERT INTO ops.source_snapshot
                (source, source_uri, format, checksum, retrieved_at, row_count)
            VALUES ('test', 'http://example.com', 'csv',
                    lower(encode(gen_random_bytes(32),'hex')), now(), 100)
            RETURNING snapshot_id
            """).query(UUID.class).single();
    }

    private UUID insertRunning(UUID snapshotId) {
        return jdbcClient.sql("""
            INSERT INTO ops.pipeline_run
                (run_id, job, git_sha, spark_version, sedona_version,
                 method_version, grid_version, h3_resolution,
                 snapshot_id, status, started_at)
            VALUES (gen_random_uuid(), 'collisions', 'abc123', '4.0.5', '1.9.1',
                    'collisions-v1', 'h3-4.1.0/nyc-bbox-v1', 9,
                    :snap, 'RUNNING', now())
            RETURNING run_id
            """).param("snap", snapshotId).query(UUID.class).single();
    }

    private void finaliseRun(UUID runId, int read, int valid, int rejected) {
        jdbcClient.sql("""
            UPDATE ops.pipeline_run
            SET rows_read=:r, rows_valid=:v, rows_rejected=:rej
            WHERE run_id=:id
            """)
            .param("r",   read)
            .param("v",   valid)
            .param("rej", rejected)
            .param("id",  runId)
            .update();
    }

    /** Inserts a valid ref.h3_cell row (lowercase 15-char hex) and returns its cell_id. */
    private String insertValidCell() {
        // Use a known valid lowercase H3 resolution-9 cell id.
        String cellId = "892a100d67bffff";
        long existing = jdbcClient.sql(
                "SELECT COUNT(*) FROM ref.h3_cell WHERE cell_id = :c")
                .param("c", cellId).query(Long.class).single();
        if (existing == 0) {
            jdbcClient.sql("""
                INSERT INTO ref.h3_cell (cell_id, resolution, geom, grid_version)
                VALUES (:c, 9,
                        ST_GeomFromText('POLYGON((0 0,0.001 0,0.001 0.001,0 0.001,0 0))', 4326),
                        'h3-4.1.0/nyc-bbox-v1')
                """).param("c", cellId).update();
        }
        return cellId;
    }
}
