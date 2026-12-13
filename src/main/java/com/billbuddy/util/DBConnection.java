package com.billbuddy.util;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Central JDBC connection provider shared by the console application and the
 * Spring Boot website.
 *
 * <p>Credentials are read from {@code application.properties} on the classpath
 * and fall back to environment variables ({@code DB_URL}, {@code DB_USERNAME},
 * {@code DB_PASSWORD}) so that no password ever has to live in source code.</p>
 *
 * <p>A HikariCP pool is created lazily on first use. The console application
 * never calls {@link #close()}, which is fine because the JVM tears the pool
 * down on exit. The website closes the pool via Spring's shutdown hook.</p>
 *
 * <p>Syllabus: JDBC architecture, static initialisation, lazy initialisation,
 * double-checked locking, try-with-resources, exceptions.</p>
 */
public final class DBConnection {

    private static final Properties PROPERTIES = new Properties();

    /** Lazily created pool; guarded by {@code POOL_LOCK}. */
    private static volatile HikariDataSource dataSource;
    private static final Object POOL_LOCK = new Object();

    /** When true every executed statement is echoed to the console (viva demo). */
    private static boolean sqlLoggingEnabled;

    static {
        try (InputStream input = DBConnection.class.getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (input != null) {
                PROPERTIES.load(input);
            }
            sqlLoggingEnabled = Boolean.parseBoolean(
                    firstNonBlank(PROPERTIES.getProperty("app.sql-log.enabled"),
                            System.getenv("APP_SQL_LOG"),
                            "false"));
        } catch (IOException e) {
            throw new ExceptionInInitializerError(
                    "Failed to load database configuration: " + e.getMessage());
        }
    }

    private DBConnection() {
        // utility class
    }

    /** Resolves the JDBC URL: properties file first, then env var. */
    public static String url() {
        return firstNonBlank(PROPERTIES.getProperty("db.url"), System.getenv("DB_URL"));
    }

    public static String username() {
        return firstNonBlank(PROPERTIES.getProperty("db.username"), System.getenv("DB_USERNAME"), "root");
    }

    public static String password() {
        return firstNonBlank(PROPERTIES.getProperty("db.password"), System.getenv("DB_PASSWORD"), "");
    }

    private static HikariDataSource pool() {
        HikariDataSource local = dataSource;
        if (local != null) {
            return local;
        }
        synchronized (POOL_LOCK) {
            if (dataSource == null) {
                String jdbcUrl = url();
                if (jdbcUrl == null || jdbcUrl.isBlank()) {
                    throw new IllegalStateException(
                            "Database URL is not configured. Create src/main/resources/application.properties "
                                    + "from application.properties.example (see SETUP_WINDOWS.md).");
                }
                HikariConfig config = new HikariConfig();
                config.setJdbcUrl(jdbcUrl);
                config.setUsername(username());
                config.setPassword(password());
                config.setPoolName("BillBuddyPool");
                config.setMaximumPoolSize(5);
                config.setMinimumIdle(0);
                config.setConnectionTimeout(8_000);
                config.setIdleTimeout(120_000);
                config.setAutoCommit(true);
                dataSource = new HikariDataSource(config);
                local = dataSource;
            }
            return local;
        }
    }

    /**
     * Returns a pooled connection. Callers must use try-with-resources so the
     * connection is returned to the pool.
     */
    public static Connection getConnection() throws SQLException {
        return pool().getConnection();
    }

    /** Used by the console application at startup to fail fast with a friendly message. */
    public static boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn != null && !conn.isClosed();
        } catch (SQLException | RuntimeException e) {
            System.err.println("Connection test failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Echoes a SQL statement to the console when {@code app.sql-log.enabled=true}.
     * Called by DAO classes before preparing a statement. Hides nothing sensitive:
     * statements only ever contain {@code ?} placeholders, never values.
     */
    public static void log(String sql) {
        if (sqlLoggingEnabled) {
            System.out.println("[SQL] " + sql.replaceAll("\\s+", " ").trim());
        }
    }

    /** Closes the pool. Safe to call more than once. */
    public static void close() {
        synchronized (POOL_LOCK) {
            if (dataSource != null) {
                dataSource.close();
                dataSource = null;
            }
        }
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
