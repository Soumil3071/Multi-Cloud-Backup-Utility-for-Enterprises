package edu.cool.backup;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import edu.cool.backup.util.DbConnectionManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Phase 2: Database Connection & Schema Verification Tests")
class Phase2DatabaseTest {

    private static final Logger log = LoggerFactory.getLogger(Phase2DatabaseTest.class);

    @BeforeAll
    static void setUp() {
        // Initialize connection and schema
        try {
            DbConnectionManager.initSchema();
        } catch (Exception e) {
            log.error("Could not initialize schema in @BeforeAll: {}", e.getMessage());
        }
    }

    @AfterAll
    static void tearDown() {
        DbConnectionManager.shutdown();
    }

    @Test
    @DisplayName("Verify HikariCP successfully provides an active connection")
    void testConnectionAcquisition() throws SQLException {
        try (Connection conn = DbConnectionManager.getConnection()) {
            assertNotNull(conn, "Acquired connection should not be null");
            assertFalse(conn.isClosed(), "Acquired connection should be open and active");
            assertTrue(conn.isValid(2), "Connection should be valid within 2 seconds");
            log.info("Successfully connected to MySQL database: {}", conn.getMetaData().getDatabaseProductName());
        }
    }

    @Test
    @DisplayName("Verify all 5 tables from Section 7 exist in MySQL")
    void testAllFiveTablesExist() throws SQLException {
        Set<String> expectedTables = Set.of(
                "users",
                "watched_folders",
                "backup_files",
                "sync_jobs",
                "restore_log"
        );

        Set<String> actualTables = new HashSet<>();

        try (Connection conn = DbConnectionManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(
                     "SELECT table_name FROM information_schema.tables WHERE table_schema = 'multicloud_backup'")) {

            while (rs.next()) {
                actualTables.add(rs.getString("table_name").toLowerCase());
            }
        }

        log.info("Found tables in multicloud_backup: {}", actualTables);

        for (String expected : expectedTables) {
            assertTrue(actualTables.contains(expected),
                    "Database must contain table: '" + expected + "'. Found: " + actualTables);
        }
    }

    @Test
    @DisplayName("Verify failure path: Invalid credentials trigger SQLException")
    void testConnectionFailureInvalidCredentials() {
        HikariConfig badConfig = new HikariConfig();
        badConfig.setJdbcUrl("jdbc:mysql://localhost:3306/multicloud_backup?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        badConfig.setUsername("wrong_user_xyz");
        badConfig.setPassword("wrong_password_xyz");
        badConfig.setDriverClassName("com.mysql.cj.jdbc.Driver");
        badConfig.setConnectionTimeout(2000); // Fail fast in 2 seconds

        Exception ex = assertThrows(Exception.class, () -> {
            try (HikariDataSource badDs = new HikariDataSource(badConfig);
                 Connection ignored = badDs.getConnection()) {
                fail("Connection with bad credentials must not succeed");
            }
        }, "Connecting with invalid credentials must throw an exception");

        assertTrue(ex instanceof SQLException || (ex.getCause() != null && ex.getCause() instanceof SQLException),
                "Failure should be caused by an underlying SQLException");
    }

    @Test
    @DisplayName("Verify failure path: Unreachable database host triggers connection timeout exception")
    void testConnectionFailureUnreachableHost() {
        HikariConfig badConfig = new HikariConfig();
        // Point to an invalid local port that nothing listens on
        badConfig.setJdbcUrl("jdbc:mysql://127.0.0.1:49999/nonexistent?useSSL=false");
        badConfig.setUsername("root");
        badConfig.setPassword("root");
        badConfig.setDriverClassName("com.mysql.cj.jdbc.Driver");
        badConfig.setConnectionTimeout(1500); // Fail fast in 1.5 seconds

        Exception ex = assertThrows(Exception.class, () -> {
            try (HikariDataSource badDs = new HikariDataSource(badConfig);
                 Connection ignored = badDs.getConnection()) {
                fail("Connection to unreachable port must not succeed");
            }
        }, "Connecting to unreachable host/port must throw an exception");

        assertTrue(ex instanceof SQLException || (ex.getCause() != null && ex.getCause() instanceof SQLException),
                "Failure should be caused by an underlying SQLException");
    }
}

