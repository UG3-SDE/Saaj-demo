package edu.ukh.connect;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies database isolation before any network connection is made. */
class TestDatabaseUrlTest {
    @ParameterizedTest
    @ValueSource(strings = {
        "jdbc:postgresql://sample.neon.tech/ukh_demo",
        "jdbc:postgresql://sample-pooler.neon.tech/ukh_demo_test",
        "jdbc:postgresql://sample.neon.tech/ukh_demo_test?sslmode=disable",
        "jdbc:postgresql://example.org/ukh_demo_test",
        "jdbc:postgresql://127.0.0.1:5432/ukh_demo_test"
    })
    void rejectsUnsafeTarget(String value) {
        assertThrows(IllegalArgumentException.class, () -> TestDatabase.verifiedUrl(value, false));
    }

    @Test
    void requiresCertificateAndHostnameVerificationForNeon() {
        String value = TestDatabase.verifiedUrl("jdbc:postgresql://sample.neon.tech/ukh_demo_test?sslmode=require", false);
        assertTrue(value.contains("sslmode=verify-full&sslrootcert="));
    }

    @Test
    void rejectsUnownedOrSharedSchemaNamesFromCleanup() {
        assertFalse(TestDatabase.isOwnedSchemaName(null));
        assertFalse(TestDatabase.isOwnedSchemaName("public"));
        assertFalse(TestDatabase.isOwnedSchemaName("pg_catalog"));
        assertFalse(TestDatabase.isOwnedSchemaName("test_00000000000000000000000000000000"));
    }
}
