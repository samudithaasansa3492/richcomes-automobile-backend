
package com.richcomes.garage.customer.service;

import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;

import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("isolated-pg")
@EnabledIfEnvironmentVariable(
        named = "RICHCOMES_LOCAL_PG_TESTS",
        matches = "YES"
)
class CustomerCreationPostgresIT {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private JdbcTemplate sql;

    @BeforeEach
    void assertIsolatedPostgres() throws Exception {

        try (var connection = dataSource.getConnection()) {

            String url = connection.getMetaData().getURL();

            assertTrue(
                    url.matches(
                            "^jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context(?:\\?.*)?$"
                    ),
                    "Refusing test outside disposable PostgreSQL"
            );
        }
    }

    @Test
    void concurrentPersonalCustomersWithSameNicAllowOnlyOneRegistration()
            throws Exception {

        String nic = generateUnusedNic();

        var executor = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);

        try {

            var first = executor.submit(() -> {

                start.await(10, TimeUnit.SECONDS);

                return registerCustomer(
                        personalRequest(nic)
                );
            });

            var second = executor.submit(() -> {

                start.await(10, TimeUnit.SECONDS);

                return registerCustomer(
                        personalRequest(nic)
                );
            });

            int firstStatus =
                    first.get(30, TimeUnit.SECONDS);

            int secondStatus =
                    second.get(30, TimeUnit.SECONDS);

            assertTrue(
                    (firstStatus == 201 && secondStatus == 409)
                            || (firstStatus == 409 && secondStatus == 201),
                    "Expected one successful registration and one conflict"
            );

            Long customerCount = sql.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM garage.customers
                    WHERE nic = ?
                    """,
                    Long.class,
                    nic
            );

            assertEquals(1L, customerCount);

        } finally {

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            30,
                            TimeUnit.SECONDS
                    ),
                    "Registration tasks did not terminate"
            );
        }
    }

    @Test
    void allowsMultipleCompanyCustomersWithoutNic() {

        CustomerCreateRequest firstRequest =
                companyRequest();

        CustomerCreateRequest secondRequest =
                companyRequest();

        var first =
                customerService.createCustomer(firstRequest);

        var second =
                customerService.createCustomer(secondRequest);

        assertNotNull(first.getId());
        assertNotNull(second.getId());

        assertNotEquals(
                first.getId(),
                second.getId()
        );

        assertEquals(
                CustomerType.COMPANY,
                first.getCustomerType()
        );

        assertEquals(
                CustomerType.COMPANY,
                second.getCustomerType()
        );

        assertNull(first.getNic());
        assertNull(second.getNic());

        Long customerCount = sql.queryForObject(
                """
                SELECT COUNT(*)
                FROM garage.customers
                WHERE id IN (?, ?)
                  AND customer_type = 'COMPANY'
                  AND nic IS NULL
                """,
                Long.class,
                first.getId(),
                second.getId()
        );

        assertEquals(2L, customerCount);
    }

    private int registerCustomer(
            CustomerCreateRequest request) {

        try {

            customerService.createCustomer(request);

            return HttpStatus.CREATED.value();

        } catch (ResponseStatusException exception) {

            return exception.getStatusCode().value();
        }
    }

    private String generateUnusedNic() {

        for (int attempt = 0; attempt < 100; attempt++) {

            long number = Math.floorMod(
                    UUID.randomUUID().getMostSignificantBits(),
                    1_000_000_000L
            );

            String nic = String.format(
                    java.util.Locale.ROOT,
                    "%09dV",
                    number
            );

            if (!customerRepository.existsByNic(nic)) {
                return nic;
            }
        }

        throw new IllegalStateException(
                "Unable to generate unused synthetic NIC"
        );
    }

    private CustomerCreateRequest personalRequest(
            String nic) {

        CustomerCreateRequest request =
                new CustomerCreateRequest();

        request.setCustomerType(CustomerType.PERSONAL);
        request.setName("Synthetic Personal Customer");
        request.setNic(nic);
        request.setAddress("Synthetic Test Address");
        request.setMobile("0700000000");
        request.setCity("Colombo");

        return request;
    }

    private CustomerCreateRequest companyRequest() {

        CustomerCreateRequest request =
                new CustomerCreateRequest();

        request.setCustomerType(CustomerType.COMPANY);

        request.setName(
                "Synthetic Company " + UUID.randomUUID()
        );

        request.setNic(null);
        request.setAddress("Synthetic Test Address");
        request.setMobile("0700000000");
        request.setCity("Colombo");

        return request;
    }
}
