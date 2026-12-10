package com.bnpp.export;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.oracle.OracleContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Locale;

/**
 * The Oracle database the tests run on, and a schema of its own for each test class.
 *
 * <p>By default one Oracle Database Free container (gvenzl/oracle-free) is started for the whole test run (Docker is
 * needed). To run on an Oracle database you already have instead, give its URL and its SYSTEM password:
 * {@code mvn test -Dtest.oracle.url=jdbc:oracle:thin:@//host:1521/FREEPDB1 -Dtest.oracle.system-password=...}.
 *
 * <p>{@link #schema} creates a new Oracle user (dropping one left by an earlier run), creates the module's tables in
 * it with db/oracle/ver-export-schema.sql and the test source tables with the given scripts, and points the
 * application at it. Nothing else creates rows: the tests start from empty ver_export_ tables.
 */
public final class OracleTestDatabase {

    static final String IMAGE = "gvenzl/oracle-free:23-slim-faststart";
    private static final String PASSWORD = "Test_pw1";

    private static String url;
    private static String systemPassword;

    private OracleTestDatabase() {
    }

    /** Creates schema {@code name} with the module's tables and these scripts, and points the application at it. */
    public static void schema(DynamicPropertyRegistry registry, String name, String... scripts) {
        String user = name.toUpperCase(Locale.ROOT);
        String jdbcUrl = start();
        try (Connection system = DriverManager.getConnection(jdbcUrl, "system", systemPassword);
             Statement statement = system.createStatement()) {
            try {
                statement.execute("DROP USER " + user + " CASCADE");
            } catch (SQLException ignored) {
                // no user left by an earlier run
            }
            statement.execute("CREATE USER " + user + " IDENTIFIED BY \"" + PASSWORD + "\" QUOTA UNLIMITED ON USERS");
            statement.execute("GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE, CREATE VIEW TO " + user);
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not create the test schema " + user + ": " + ex.getMessage(), ex);
        }
        try (Connection connection = DriverManager.getConnection(jdbcUrl, user, PASSWORD)) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/oracle/ver-export-schema.sql"));
            for (String script : scripts) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource(script));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not create the tables of " + user + ": " + ex.getMessage(), ex);
        }
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    /**
     * Creates schema {@code name} holding source tables (these scripts) the application's user {@code reader} may read,
     * as REGLISS's tables are in production: in another schema than the module's own tables. Returns the schema name.
     */
    public static String sourceSchema(String name, String reader, String... scripts) {
        String owner = name.toUpperCase(Locale.ROOT);
        String jdbcUrl = start();
        try (Connection system = DriverManager.getConnection(jdbcUrl, "system", systemPassword);
             Statement statement = system.createStatement()) {
            try {
                statement.execute("DROP USER " + owner + " CASCADE");
            } catch (SQLException ignored) {
                // no user left by an earlier run
            }
            statement.execute("CREATE USER " + owner + " IDENTIFIED BY \"" + PASSWORD + "\" QUOTA UNLIMITED ON USERS");
            statement.execute("GRANT CREATE SESSION, CREATE TABLE TO " + owner);
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not create the source schema " + owner + ": " + ex.getMessage(), ex);
        }
        try (Connection connection = DriverManager.getConnection(jdbcUrl, owner, PASSWORD);
             Statement statement = connection.createStatement()) {
            for (String script : scripts) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource(script));
            }
            try (var tables = statement.executeQuery("SELECT table_name FROM user_tables")) {
                java.util.List<String> names = new java.util.ArrayList<>();
                while (tables.next()) {
                    names.add(tables.getString(1));
                }
                for (String table : names) {
                    statement.execute("GRANT SELECT ON " + table + " TO " + reader.toUpperCase(Locale.ROOT));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not create the tables of " + owner + ": " + ex.getMessage(), ex);
        }
        return owner;
    }

    /** Runs one statement as the owner of schema {@code name} (to change source data during a test). */
    public static void update(String name, String sql, Object... values) {
        try (Connection connection = DriverManager.getConnection(start(), name.toUpperCase(Locale.ROOT), PASSWORD);
             java.sql.PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            statement.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException(ex.getMessage(), ex);
        }
    }

    private static synchronized String start() {
        if (url == null) {
            String given = System.getProperty("test.oracle.url");
            if (given != null && !given.isBlank()) {
                url = given;
                systemPassword = System.getProperty("test.oracle.system-password", "");
            } else {
                OracleContainer oracle = new OracleContainer(IMAGE).withPassword(PASSWORD)
                        .withStartupTimeout(Duration.ofMinutes(5)); // the default minute is too short on a busy machine
                oracle.start(); // stopped when the test run ends
                url = oracle.getJdbcUrl();
                systemPassword = PASSWORD;
            }
        }
        return url;
    }
}
