package com.richcomes.garage.billing.integration;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("isolated-pg")
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnabledIfEnvironmentVariable(
        named = "RICHCOMES_LOCAL_PG_TESTS",
        matches = "YES"
)
class BillingConcurrencyPostgresIT {

    @Autowired
    DataSource dataSource;

    @Test
    @Order(1)
    void usesOnlyTheIsolatedPostgresDatabase() throws SQLException {
        assertIsolatedPostgres();
    }

    private void assertIsolatedPostgres() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            var url = connection.getMetaData().getURL();

            assertTrue(
                    url.matches(
                            "^jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context(?:\\?.*)?$"
                    ),
                    "Refusing Billing integration test outside disposable local PostgreSQL"
            );
        }
    }
}