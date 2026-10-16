package edu.cool.backup.util;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.stream.Collectors;

/**
 * Database connection pool manager using HikariCP.
 * MERN equivalent: Mongoose connection manager and pool.
 */
public final class DbConnectionManager {

    private static final Logger log = LoggerFactory.getLogger(DbConnectionManager.class);
    private static volatile HikariDataSource dataSource;

    private DbConnectionManager() {
        // Prevent instantiation
    }

    /**
     * Initializes and returns the HikariCP DataSource singleton.
     */
    public static DataSource getDataSource() {
        if (dataSource == null || dataSource.isClosed()) {
            synchronized (DbConnectionManager.class) {
                if (dataSource == null || dataSource.isClosed()) {
                    dataSource = createDataSource();
                }
            }
        }
        return dataSource;
    }

    private static HikariDataSource createDataSource() {
        String dbUrl = ConfigLoader.get("DB_URL", "jdbc:mysql://localhost:3306/multicloud_backup?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        String dbUser = ConfigLoader.get("DB_USER", "root");
        String dbPass = ConfigLoader.get("DB_PASSWORD", "root");

        log.info("Initializing HikariCP connection pool for database: {}", dbUrl);

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(dbUrl);
        config.setUsername(dbUser);
        config.setPassword(dbPass);
        config.setDriverClassName("com.mysql.cj.jdbc.Driver");

        // Pool configuration
        config.setMaximumPoolSize(ConfigLoader.getInt("DB_POOL_MAX_SIZE", 10));
        config.setMinimumIdle(ConfigLoader.getInt("DB_POOL_MIN_IDLE", 2));
        config.setConnectionTimeout(ConfigLoader.getLong("DB_POOL_TIMEOUT_MS", 30000));
        config.setIdleTimeout(ConfigLoader.getLong("DB_POOL_IDLE_TIMEOUT_MS", 600000));
        config.setMaxLifetime(ConfigLoader.getLong("DB_POOL_MAX_LIFETIME_MS", 1800000));
        config.setPoolName("MultiCloudHikariPool");

        // MySQL performance optimizations
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        config.addDataSourceProperty("useServerPrepStmts", "true");

        return new HikariDataSource(config);
    }

    /**
     * Acquires a database connection from the pool.
     * Callers MUST close the connection (or use try-with-resources) to return it to the pool.
     */
    public static Connection getConnection() throws SQLException {
        return getDataSource().getConnection();
    }

    /**
     * Executes the SQL statements in schema.sql to ensure all tables exist.
     */
    public static void initSchema() throws SQLException {
        try (InputStream in = DbConnectionManager.class.getClassLoader().getResourceAsStream("schema.sql")) {
            if (in == null) {
                throw new IllegalStateException("schema.sql not found on classpath!");
            }
            String sqlContent;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                sqlContent = reader.lines()
                        .map(String::trim)
                        .filter(line -> !line.startsWith("--") && !line.isEmpty())
                        .collect(Collectors.joining(" "));
            }

            try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
                for (String rawSql : sqlContent.split(";")) {
                    String sql = rawSql.trim();
                    if (!sql.isEmpty()) {
                        try {
                            stmt.execute(sql);
                        } catch (SQLException ex) {
                            // Error 1061 is "Duplicate key name" (index already exists)
                            if (ex.getErrorCode() == 1061) {
                                log.debug("Index already exists, skipping: {}", ex.getMessage());
                            } else {
                                throw ex;
                            }
                        }
                    }
                }
                log.info("Database schema initialized successfully.");
            }
        } catch (Exception e) {
            log.error("Failed to initialize database schema: {}", e.getMessage(), e);
            throw new SQLException("Schema initialization failed", e);
        }
    }

    /**
     * Closes the connection pool gracefully when the application stops.
     */
    public static synchronized void shutdown() {
        if (dataSource != null && !dataSource.isClosed()) {
            log.info("Closing HikariCP connection pool...");
            dataSource.close();
            dataSource = null;
        }
    }
}

