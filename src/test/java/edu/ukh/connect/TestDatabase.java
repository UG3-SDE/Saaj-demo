package edu.ukh.connect;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/** Owns a fresh test schema on the explicitly configured PostgreSQL 18 test database. */
final class TestDatabase implements AutoCloseable {
    private static final Pattern OWNED_SCHEMA_PATTERN = Pattern.compile("^test_[0-9a-f]{32}$");
    private static final Set<String> OWNED_SCHEMAS = ConcurrentHashMap.newKeySet();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(TestDatabase::cleanupResidualSchemas, "test-schema-cleanup"));
    }

    private final String url;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    final String schema = "test_" + UUID.randomUUID().toString().replace("-", "");

    TestDatabase() {
        if (!OWNED_SCHEMA_PATTERN.matcher(schema).matches()) {
            throw new IllegalStateException("Generated test schema name failed safety validation");
        }
        url = verifiedUrl(System.getenv("UKH_TEST_DB_URL"), "true".equals(System.getenv("GITHUB_ACTIONS")));
        boolean created = false;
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
            OWNED_SCHEMAS.add(schema);
            created = true;
        } catch (SQLException e) {
            if (created) {
                safeDropIfOwned(url, schema);
            }
            throw new IllegalStateException("Test schema preflight failed (SQLState " + e.getSQLState() + ")");
        } catch (RuntimeException e) {
            if (created) {
                safeDropIfOwned(url, schema);
            }
            throw e;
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

    static boolean isOwnedSchemaName(String candidate) {
        return candidate != null && OWNED_SCHEMA_PATTERN.matcher(candidate).matches()
                && OWNED_SCHEMAS.contains(candidate);
    }

    private static boolean isLocalCi(String value) {
        return "jdbc:postgresql://127.0.0.1:5432/ukh_demo_test".equals(value);
    }

    String url() {
        return url;
    }

    private Connection connect() throws SQLException {
        return connectTo(url);
    }

    private static Connection connectTo(String targetUrl) throws SQLException {
        var properties = new Properties();
        String user = System.getenv("UKH_TEST_DB_USER");
        String password = System.getenv("UKH_TEST_DB_PASSWORD");
        if (user != null) {
            properties.setProperty("user", user);
        }
        if (password != null) {
            properties.setProperty("password", password);
        }
        properties.setProperty("connectTimeout", "10");
        return DriverManager.getConnection(targetUrl, properties);
    }

    private static void safeDropIfOwned(String targetUrl, String schemaName) {
        if (schemaName == null || !OWNED_SCHEMA_PATTERN.matcher(schemaName).matches()
                || !OWNED_SCHEMAS.remove(schemaName)) {
            return;
        }
        try (var connection = connectTo(targetUrl); var statement = connection.createStatement()) {
            statement.execute("drop schema if exists " + schemaName + " cascade");
        } catch (SQLException ignored) {
            // Shutdown/preflight best-effort cleanup; never leak credentials in error messages.
        }
    }

    private static void cleanupResidualSchemas() {
        if (OWNED_SCHEMAS.isEmpty()) {
            return;
        }
        String raw = System.getenv("UKH_TEST_DB_URL");
        if (raw == null) {
            return;
        }
        String targetUrl;
        try {
            targetUrl = verifiedUrl(raw, "true".equals(System.getenv("GITHUB_ACTIONS")));
        } catch (RuntimeException e) {
            return;
        }
        for (String pending : Set.copyOf(OWNED_SCHEMAS)) {
            safeDropIfOwned(targetUrl, pending);
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        if (!OWNED_SCHEMA_PATTERN.matcher(schema).matches() || !OWNED_SCHEMAS.remove(schema)) {
            return;
        }
        try (var connection = connect(); var statement = connection.createStatement()) {
            statement.execute("drop schema if exists " + schema + " cascade");
        } catch (SQLException e) {
            throw new IllegalStateException("Test schema cleanup failed: " + schema + " (SQLState " + e.getSQLState() + ")");
        }
    }
}
