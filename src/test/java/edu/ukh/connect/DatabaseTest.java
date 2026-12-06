package edu.ukh.connect;

import org.junit.jupiter.api.AfterAll;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Each Maven run migrates a fresh schema in the dedicated PostgreSQL test database. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles("test")
public abstract class DatabaseTest {
    private static TestDatabase database;

    @AfterAll
    static void cleanSchema() {
        if (database != null) {
            database.close();
            database = null;
        }
    }

    @DynamicPropertySource
    static void testSchema(DynamicPropertyRegistry properties) {
        if (database != null) {
            database.close();
        }
        database = new TestDatabase();
        properties.add("spring.datasource.url", database::url);
        properties.add("spring.flyway.schemas", () -> database.schema);
        properties.add("spring.datasource.hikari.connection-init-sql", () -> "set search_path to " + database.schema);
        properties.add("spring.jpa.properties.hibernate.default_schema", () -> database.schema);
    }
}
