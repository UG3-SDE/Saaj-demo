package edu.ukh.connect;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;

/** Owns a fresh test schema on the explicitly configured PostgreSQL 18 test database. */
final class TestDatabase implements AutoCloseable {
    private final String url;
    final String schema = "test_" + UUID.randomUUID().toString().replace("-", "");

    TestDatabase() {
        url = verifiedUrl(System.getenv("UKH_TEST_DB_URL"), "true".equals(System.getenv("GITHUB_ACTIONS")));
        try (var connection = connect(); var statement = connection.createStatement()) {
            try (var result = statement.executeQuery("""
                    select current_database(), current_setting('server_version_num')::int / 10000
                    """)) {
                if (!result.next() || !"ukh_demo_test".equals(result.getString(1))
                        || result.getInt(2) != 18) {
                    throw new IllegalStateException("Unexpected test database or PostgreSQL major version");
                }
            }
            statement.execute("create schema " + schema);
        } catch (SQLException e) {
            throw new IllegalStateException("Test schema preflight failed (SQLState " + e.getSQLState() + ")");
        }
    }

    /** Accepts a direct Neon test URL or the disposable loopback GitHub Actions service. */
    static String verifiedUrl(String raw, boolean ci) {
        if (raw == null || !raw.startsWith("jdbc:postgresql://")) {
            throw new IllegalArgumentException("A PostgreSQL test JDBC URL is required");
        }
        if (ci && isLocalCi(raw)) {
            return raw;
        }
        URI uri;
        try {
            uri = URI.create(raw.substring(5));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Malformed test JDBC URL");
        }
        String host = uri.getHost();
        if (host == null || !host.endsWith(".neon.tech") || host.contains("-pooler")
                || uri.getUserInfo() != null || uri.getFragment() != null
                || !"/ukh_demo_test".equals(uri.getRawPath())
                || (uri.getRawQuery() != null && !uri.getRawQuery().matches("sslmode=(require|verify-full)"))) {
            throw new IllegalArgumentException("Expected a direct Neon ukh_demo_test URL");
        }
        return "jdbc:postgresql://" + uri.getRawAuthority() + "/ukh_demo_test"
                + "?sslmode=verify-full&sslrootcert=/etc/ssl/certs/ca-certificates.crt";
    }

    private static boolean isLocalCi(String value) {
        return "jdbc:postgresql://127.0.0.1:5432/ukh_demo_test".equals(value);
    }

    String url() {
        return url;
    }

    private Connection connect() throws SQLException {
        var properties = new Properties();
        properties.setProperty("user", System.getenv("UKH_TEST_DB_USER"));
        properties.setProperty("password", System.getenv("UKH_TEST_DB_PASSWORD"));
        properties.setProperty("connectTimeout", "10");
        return DriverManager.getConnection(url, properties);
    }

    @Override
    public void close() {
        try (var connection = connect(); var statement = connection.createStatement()) {
            statement.execute("drop schema " + schema + " cascade");
        } catch (SQLException e) {
            throw new IllegalStateException("Test schema cleanup failed: " + schema + " (SQLState " + e.getSQLState() + ")");
        }
    }
}
