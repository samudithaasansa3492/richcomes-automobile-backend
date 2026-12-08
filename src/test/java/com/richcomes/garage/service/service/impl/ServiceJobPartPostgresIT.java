package com.richcomes.garage.service.service.impl;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.richcomes.garage.service.dto.ServiceJobPartDTO;
import com.richcomes.garage.service.service.ServiceJobPartService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.env.Environment;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;

import javax.sql.DataSource;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@org.springframework.test.context.ContextConfiguration(initializers = ServiceJobPartPostgresIT.DisposableGuard.class)
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
@ActiveProfiles("isolated-pg")
@EnabledIfEnvironmentVariable(
        named = "RICHCOMES_LOCAL_PG_TESTS",
        matches = "YES"
)
class ServiceJobPartPostgresIT {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Environment environment;

    @Autowired
    private JdbcTemplate sql;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ServiceJobPartService jobPartService;

    private Long stockItemId;
    private Long storeId;
    private Long firstJobId;
    private Long secondJobId;

    // =====================================================
    // ISOLATED DATABASE SAFETY
    // =====================================================

    public static final class DisposableGuard implements
            org.springframework.context.ApplicationContextInitializer<org.springframework.context.ConfigurableApplicationContext> {
        @Override
        public void initialize(org.springframework.context.ConfigurableApplicationContext context) {
            var env = context.getEnvironment();
            try (var connection = connectVerified(env)) {
                // Verify the runner-created identity before Spring initializes its data source.
            } catch (SQLException ex) {
                throw new IllegalStateException("Disposable database verification failed", ex);
            }
        }
    }

    private static void verifyIdentity(Connection connection) throws SQLException {
        String marker = System.getenv("RICHCOMES_INVENTORY_DB_MARKER");
        assertNotNull(marker, "Use the dedicated disposable inventory runner");
        assertTrue(marker.matches("[a-f0-9]{32}"));
        assertTrue(connection.getMetaData().getURL().matches(
                "^jdbc:postgresql://127[.]0[.]0[.]1:[0-9]{1,5}/richcomes_context[?]sslmode=disable$"));
        try (var statement = connection.createStatement();
             var rs = statement.executeQuery("""
                     SELECT current_database(), current_user,
                            shobj_description(oid, 'pg_database')
                     FROM pg_database WHERE datname = current_database()
                     """)) {
            assertTrue(rs.next());
            assertEquals("richcomes_context", rs.getString(1));
            assertEquals("postgres", rs.getString(2));
            assertEquals("inventory-it-" + marker, rs.getString(3));
        }
    }

    private static Connection connectVerified(Environment env) throws SQLException {
        String url = env.getRequiredProperty("spring.datasource.url");
        assertTrue("YES".equals(System.getenv("RICHCOMES_LOCAL_PG_TESTS")));
        assertTrue(url.matches("^jdbc:postgresql://127[.]0[.]0[.]1:[0-9]{1,5}/richcomes_context[?]sslmode=disable$"));
        assertEquals("postgres", env.getRequiredProperty("spring.datasource.username"));
        String password = env.getRequiredProperty("spring.datasource.password");
        assertTrue(password.matches("synthetic-[0-9]+-[0-9]+-[0-9]+"));
        assertNotNull(System.getenv("RICHCOMES_INVENTORY_DB_MARKER"));
        Connection connection = DriverManager.getConnection(url, "postgres", password);
        try {
            verifyIdentity(connection);
            return connection;
        } catch (SQLException | RuntimeException | Error ex) {
            connection.close();
            throw ex;
        }
    }

    private void assertIsolatedDatabase() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            verifyIdentity(connection);
        }
    }

    // =====================================================
    // SYNTHETIC FIXTURES
    // =====================================================
    @BeforeAll
    void prepareLocalSchema() throws Exception {

        assertIsolatedDatabase();

        var resource = new FileSystemResource(
                "local-job-schema-draft.sql"
        );

        assertTrue(
                resource.exists(),
                "Local schema draft is required"
        );

        // Create synthetic legacy jobs BEFORE applying the draft.
        List<Long> legacyIds = new java.util.ArrayList<>();

        for (int i = 1; i <= 5; i++) {

            Long id = sql.queryForObject("""
                INSERT INTO garage.service_jobs
                (status, total_amount, created_at)
                VALUES (
                    'PENDING',
                    ?,
                    TIMESTAMP '2025-01-01 10:30:00'
                )
                RETURNING id
                """, Long.class,
                    BigDecimal.valueOf(i * 1000L));

            legacyIds.add(id);
        }

        // Capture original legacy records.
        var before = sql.queryForList("""
            SELECT id, customer_id, vehicle_id,
                   status, total_amount, created_at
            FROM garage.service_jobs
            ORDER BY id
            """);

        var historyBefore = sql.queryForList("""
            SELECT *
            FROM public.flyway_schema_history
            ORDER BY installed_rank
            """);

        // Apply the unversioned draft to disposable PostgreSQL only.
        try (var connection = dataSource.getConnection()) {

            org.springframework.jdbc.datasource.init.ScriptUtils
                    .executeSqlScript(connection, resource);
        }

        // Verify original data was preserved.
        var after = sql.queryForList("""
            SELECT id, customer_id, vehicle_id,
                   status, total_amount, created_at
            FROM garage.service_jobs
            ORDER BY id
            """);

        assertEquals(
                before,
                after,
                "Migration changed original legacy records"
        );

        // Verify backfilled job numbers and timestamps.
        for (Long id : legacyIds) {

            String jobNo = sql.queryForObject("""
                SELECT job_no
                FROM garage.service_jobs
                WHERE id = ?
                """, String.class, id);

            assertEquals(
                    String.format("JOB-%04d", id),
                    jobNo
            );

            assertEquals(
                    Boolean.TRUE,
                    sql.queryForObject("""
                        SELECT job_date = created_at
                        FROM garage.service_jobs
                        WHERE id = ?
                        """, Boolean.class, id)
            );
        }

        // Verify all seven required columns.
        assertEquals(
                7,
                sql.queryForObject("""
                    SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = 'garage'
                      AND table_name = 'service_jobs'
                      AND column_name IN (
                          'job_no',
                          'assigned_employee_id',
                          'job_date',
                          'expected_completion_date',
                          'actual_completion_date',
                          'complaint_description',
                          'notes'
                      )
                    """, Integer.class)
        );

        // Verify job_no NOT NULL.
        assertEquals(
                "NO",
                sql.queryForObject("""
                    SELECT is_nullable
                    FROM information_schema.columns
                    WHERE table_schema = 'garage'
                      AND table_name = 'service_jobs'
                      AND column_name = 'job_no'
                    """, String.class)
        );

        // Verify UNIQUE constraint exists.
        assertEquals(
                1,
                sql.queryForObject("""
                    SELECT COUNT(*)
                    FROM pg_constraint
                    WHERE conrelid =
                        'garage.service_jobs'::regclass
                      AND conname = 'uk_service_jobs_job_no'
                      AND contype = 'u'
                    """, Integer.class)
        );

        // Verify duplicate job numbers are rejected.
        String existingJobNo = sql.queryForObject("""
            SELECT job_no
            FROM garage.service_jobs
            WHERE id = ?
            """, String.class, legacyIds.getFirst());

        assertThrows(
                DataIntegrityViolationException.class,
                () -> sql.update("""
                    INSERT INTO garage.service_jobs
                    (job_no, status)
                    VALUES (?, 'PENDING')
                    """, existingJobNo)
        );

        // Verify NULL job numbers are rejected.
        assertThrows(
                DataIntegrityViolationException.class,
                () -> sql.update("""
                    INSERT INTO garage.service_jobs
                    (job_no, status)
                    VALUES (NULL, 'PENDING')
                    """)
        );

        // Verify Flyway migration history was not modified.
        var historyAfter = sql.queryForList("""
            SELECT *
            FROM public.flyway_schema_history
            ORDER BY installed_rank
            """);

        assertEquals(
                historyBefore,
                historyAfter,
                "Flyway migration history changed"
        );

        System.out.println(
                "PASS: populated legacy job migration validation"
        );
    }

    @BeforeEach
    void setup() throws SQLException {

        assertIsolatedDatabase();

        String suffix = UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 16);

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> {

                    Long categoryId = sql.queryForObject("""
                            INSERT INTO garage.stock_categories
                            (name, active)
                            VALUES (?, true)
                            RETURNING id
                            """, Long.class, "IT-CAT-" + suffix);

                    storeId = sql.queryForObject("""
                                    INSERT INTO garage.store_locations
                                    (store_code, store_name, active)
                                    VALUES (?, ?, true)
                                    RETURNING id
                                    """, Long.class,
                            "IT-STORE-" + suffix,
                            "Synthetic inventory store");

                    stockItemId = sql.queryForObject("""
                                    INSERT INTO garage.stock_items
                                    (
                                        item_code,
                                        item_name,
                                        category_id,
                                        current_quantity,
                                        reorder_level,
                                        unit_cost,
                                        selling_price,
                                        active,
                                        version,
                                        unit
                                    )
                                    VALUES (?, ?, ?, 10, 2, 1000, 1500, true, 0, 'L')
                                    RETURNING id
                                    """, Long.class,
                            "IT-OIL-" + suffix,
                            "Synthetic engine oil",
                            categoryId);

                    sql.update("""
                            INSERT INTO garage.store_stock_balances
                            (store_location_id, stock_item_id, quantity)
                            VALUES (?, ?, 10)
                            """, storeId, stockItemId);

                    firstJobId = createJob(
                            "IT-A-" + suffix,
                            "IN_PROGRESS"
                    );

                    secondJobId = createJob(
                            "IT-B-" + suffix,
                            "PENDING"
                    );
                });

        assertStock("10.000");
    }

    private Long createJob(String jobNo, String status) {

        return sql.queryForObject("""
                        INSERT INTO garage.service_jobs
                        (
                            job_no,
                            status,
                            job_date,
                            complaint_description,
                            notes
                        )
                        VALUES (?, ?, CURRENT_TIMESTAMP, ?, ?)
                        RETURNING id
                        """, Long.class,
                jobNo,
                status,
                "Synthetic inventory integration test",
                "Disposable PostgreSQL fixture");
    }

    private ServiceJobPartDTO request(Long jobId, double quantity) {

        ServiceJobPartDTO dto = new ServiceJobPartDTO();

        dto.setServiceJobId(jobId);
        dto.setPartId(stockItemId);
        dto.setStoreLocationId(storeId);
        dto.setQuantity(quantity);
        dto.setUnitPrice(new BigDecimal("1500.00"));
        dto.setTotalAmount(
                BigDecimal.valueOf(quantity)
                        .multiply(new BigDecimal("1500.00"))
        );

        return dto;
    }

    // =====================================================
    // DATABASE ASSERTIONS
    // =====================================================

    private void assertStock(String expected) {

        BigDecimal global = sql.queryForObject("""
                SELECT current_quantity
                FROM garage.stock_items
                WHERE id = ?
                """, BigDecimal.class, stockItemId);

        BigDecimal store = sql.queryForObject("""
                SELECT quantity
                FROM garage.store_stock_balances
                WHERE stock_item_id = ?
                  AND store_location_id = ?
                """, BigDecimal.class, stockItemId, storeId);

        BigDecimal target = new BigDecimal(expected);

        assertNotNull(global);
        assertNotNull(store);

        assertEquals(0, target.compareTo(global));
        assertEquals(0, target.compareTo(store));
    }

    private int partCount() {

        return sql.queryForObject("""
                SELECT COUNT(*)
                FROM garage.service_job_parts
                WHERE part_id = ?
                """, Integer.class, stockItemId);
    }

    private int transactionCount(String type) {

        return sql.queryForObject("""
                SELECT COUNT(*)
                FROM garage.stock_transactions
                WHERE stock_item_id = ?
                  AND reference_type = 'JOB_PART'
                  AND transaction_type = ?
                """, Integer.class, stockItemId, type);
    }

    // =====================================================
    // TEST 1 - STOCK DEDUCTION
    // =====================================================

    @Test
    void addingPartDeductsGlobalAndStoreStock() {

        var result = jobPartService.addJobPart(
                request(firstJobId, 2.5)
        );

        assertNotNull(result.getId());

        assertStock("7.500");

        assertEquals(1, partCount());
        assertEquals(1, transactionCount("STOCK_OUT"));
        assertEquals(0, transactionCount("STOCK_IN"));
    }

    // =====================================================
    // TEST 2 - STOCK RESTORATION
    // =====================================================

    @Test
    void removingPartRestoresGlobalAndStoreStock() {

        var part = jobPartService.addJobPart(
                request(firstJobId, 2.5)
        );

        jobPartService.removeJobPart(part.getId());

        assertStock("10.000");

        assertEquals(0, partCount());
        assertEquals(1, transactionCount("STOCK_OUT"));
        assertEquals(1, transactionCount("STOCK_IN"));
    }

    // =====================================================
    // TEST 3 - INSUFFICIENT STOCK
    // =====================================================

    @Test
    void insufficientStockDoesNotChangeDatabase() {

        var error = assertThrows(
                ResponseStatusException.class,
                () -> jobPartService.addJobPart(
                        request(firstJobId, 11)
                )
        );

        assertEquals(400, error.getStatusCode().value());

        assertStock("10.000");

        assertEquals(0, partCount());
        assertEquals(0, transactionCount("STOCK_OUT"));
    }

    // =====================================================
    // TEST 4 - SAME JOB CONCURRENCY
    // =====================================================

    @Test
    void sameJobConcurrentRequestsCannotOversell() throws Exception {

        assertConcurrentIssuing(firstJobId, firstJobId);
    }

    // =====================================================
    // TEST 5 - CROSS JOB CONCURRENCY
    // =====================================================

    @Test
    void differentJobsCannotOversellSharedStock() throws Exception {

        assertConcurrentIssuing(firstJobId, secondJobId);
    }

    private void assertConcurrentIssuing(
            Long jobA,
            Long jobB
    ) throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CyclicBarrier start = new CyclicBarrier(2);

        try {

            Future<String> first = executor.submit(
                    () -> issueConcurrently(start, jobA)
            );

            Future<String> second = executor.submit(
                    () -> issueConcurrently(start, jobB)
            );

            List<String> results = List.of(
                    first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS)
            );

            assertEquals(
                    1L,
                    results.stream()
                            .filter("SUCCESS"::equals)
                            .count()
            );

            assertEquals(
                    1L,
                    results.stream()
                            .filter("REJECTED"::equals)
                            .count()
            );

            assertStock("4.000");

            assertEquals(1, partCount());
            assertEquals(1, transactionCount("STOCK_OUT"));

        } finally {

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            10, TimeUnit.SECONDS
                    )
            );
        }
    }

    private String issueConcurrently(
            CyclicBarrier start,
            Long jobId
    ) throws Exception {

        start.await(10, TimeUnit.SECONDS);

        try {

            jobPartService.addJobPart(
                    request(jobId, 6)
            );

            return "SUCCESS";

        } catch (ResponseStatusException error) {

            if (error.getStatusCode().value() != 400) {
                throw error;
            }

            assertNotNull(error.getReason());
            assertTrue(
                    error.getReason().contains("Insufficient stock")
            );

            return "REJECTED";
        }
    }

    // =====================================================
    // FORCED DATABASE FAILURE
    // =====================================================

    private void installFailureConstraint() {

        sql.execute("""
                ALTER TABLE garage.stock_transactions
                ADD CONSTRAINT inventory_it_force_failure
                CHECK (
                    NOT (
                        stock_item_id = %d
                        AND reference_type = 'JOB_PART'
                    )
                ) NOT VALID
                """.formatted(stockItemId));
    }

    private void removeFailureConstraint() {

        sql.execute("""
                ALTER TABLE garage.stock_transactions
                DROP CONSTRAINT IF EXISTS inventory_it_force_failure
                """);
    }

    private void assertConstraintFailure(Throwable error) {

        Throwable current = error;

        while (current != null) {

            if (current instanceof SQLException sqlError
                    && "23514".equals(sqlError.getSQLState())
                    && sqlError.getMessage().contains(
                    "inventory_it_force_failure"
            )) {
                return;
            }

            current = current.getCause();
        }

        fail("Expected PostgreSQL test constraint violation", error);
    }

    // =====================================================
    // TEST 6 - ADD ROLLBACK
    // =====================================================

    @Test
    void addPartFailureRollsBackAllDatabaseChanges() {

        installFailureConstraint();

        try {

            var error = assertThrows(
                    DataIntegrityViolationException.class,
                    () -> jobPartService.addJobPart(
                            request(firstJobId, 2)
                    )
            );

            assertConstraintFailure(error);

            assertStock("10.000");

            assertEquals(0, partCount());
            assertEquals(0, transactionCount("STOCK_OUT"));

        } finally {

            removeFailureConstraint();
        }
    }

    // =====================================================
    // TEST 7 - REMOVE ROLLBACK
    // =====================================================

    @Test
    void removePartFailureRollsBackStockRestoration() {

        var part = jobPartService.addJobPart(
                request(firstJobId, 2)
        );

        assertStock("8.000");

        installFailureConstraint();

        try {

            var error = assertThrows(
                    DataIntegrityViolationException.class,
                    () -> jobPartService.removeJobPart(
                            part.getId()
                    )
            );

            assertConstraintFailure(error);

            assertStock("8.000");

            assertEquals(1, partCount());
            assertEquals(1, transactionCount("STOCK_OUT"));
            assertEquals(0, transactionCount("STOCK_IN"));

            assertEquals(
                    1,
                    sql.queryForObject("""
                            SELECT COUNT(*)
                            FROM garage.service_job_parts
                            WHERE id = ?
                            """, Integer.class, part.getId())
            );

        } finally {

            removeFailureConstraint();
        }
    }

    // =====================================================
    // TEST 8 - COMPLETED JOB PROTECTION
    // =====================================================

    @Test
    void completedJobRejectsPartAdditionAndRemoval() {

        var part = jobPartService.addJobPart(
                request(firstJobId, 2)
        );

        // Synthetic status fixture, not real job completion.
        sql.update("""
                UPDATE garage.service_jobs
                SET status = 'COMPLETED'
                WHERE id = ?
                """, firstJobId);

        var addError = assertThrows(
                ResponseStatusException.class,
                () -> jobPartService.addJobPart(
                        request(firstJobId, 1)
                )
        );

        assertEquals(409, addError.getStatusCode().value());

        var removeError = assertThrows(
                ResponseStatusException.class,
                () -> jobPartService.removeJobPart(
                        part.getId()
                )
        );

        assertEquals(409, removeError.getStatusCode().value());

        assertStock("8.000");

        assertEquals(1, partCount());
        assertEquals(1, transactionCount("STOCK_OUT"));
        assertEquals(0, transactionCount("STOCK_IN"));
    }

    // =====================================================
    // TEST 9 - STOCK FINALIZATION
    // =====================================================

    @Test
    void stockFinalizationDoesNotDeductStockAgain() {

        jobPartService.addJobPart(
                request(firstJobId, 2.5)
        );

        assertDoesNotThrow(
                () -> jobPartService.validateStockFinalization(
                        firstJobId
                )
        );

        assertDoesNotThrow(
                () -> jobPartService.validateStockFinalization(
                        firstJobId
                )
        );

        assertStock("7.500");

        assertEquals(1, partCount());
        assertEquals(1, transactionCount("STOCK_OUT"));
        assertEquals(0, transactionCount("STOCK_IN"));
    }

    // =====================================================
    // TEST 10 - INVALID STOCK FINALIZATION
    // =====================================================

    @Test
    void missingStockOutRecordBlocksFinalization() {

        var part = jobPartService.addJobPart(
                request(firstJobId, 2)
        );

        // Deliberate inconsistency in disposable test fixture.
        sql.update("""
                DELETE FROM garage.stock_transactions
                WHERE stock_item_id = ?
                  AND reference_type = 'JOB_PART'
                  AND reference_id = ?
                  AND transaction_type = 'STOCK_OUT'
                """, stockItemId, part.getId());

        var error = assertThrows(
                ResponseStatusException.class,
                () -> jobPartService.validateStockFinalization(
                        firstJobId
                )
        );

        assertEquals(409, error.getStatusCode().value());

        assertStock("8.000");

        assertEquals(1, partCount());
        assertEquals(0, transactionCount("STOCK_OUT"));
    }
    // TEST 11 - REAL POSTGRESQL PARENT ROW LOCK
    // Dedicated JDBC connections avoid starving the application pool.
    private Connection openLockTestConnection() throws SQLException {
        return connectVerified(environment);
    }

    @Test
    void jobPartAdditionWaitsForParentJobLock() throws Exception {
        assertIsolatedDatabase();
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<ServiceJobPartDTO> worker;
            try (var blocker = openLockTestConnection();
                 var observer = openLockTestConnection()) {
                blocker.setAutoCommit(false);
                observer.setAutoCommit(true);
                int blockerPid;
                try (var statement = blocker.createStatement();
                     var rs = statement.executeQuery("SELECT pg_backend_pid()")) {
                    assertTrue(rs.next());
                    blockerPid = rs.getInt(1);
                }

                try {
                    try (var statement = blocker.prepareStatement("""
                            SELECT id FROM garage.service_jobs
                            WHERE id = ? FOR UPDATE
                            """)) {
                        statement.setQueryTimeout(5);
                        statement.setLong(1, firstJobId);
                        try (var rs = statement.executeQuery()) {
                            assertTrue(rs.next());
                        }
                    }

                    worker = executor.submit(() ->
                            new TransactionTemplate(transactionManager).execute(status -> {
                                sql.execute("SET LOCAL lock_timeout = '25s'");
                                return jobPartService.addJobPart(request(firstJobId, 2));
                            }));

                    boolean blocked = false;
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
                    try (var statement = observer.prepareStatement("""
                            SELECT EXISTS (
                                SELECT 1 FROM pg_stat_activity a
                                WHERE a.datname = current_database()
                                  AND a.wait_event_type = 'Lock'
                                  AND ? = ANY(pg_blocking_pids(a.pid))
                            )
                            """)) {
                        statement.setQueryTimeout(3);
                        statement.setInt(1, blockerPid);
                        while (System.nanoTime() < deadline) {
                            try (var rs = statement.executeQuery()) {
                                assertTrue(rs.next());
                                blocked = rs.getBoolean(1);
                            }
                            if (blocked || worker.isDone()) break;
                            Thread.sleep(100);
                        }
                    }
                    if (worker.isDone()) {
                        // Surface the actual worker error rather than hiding it.
                        worker.get();
                        fail("Worker finished before the parent row lock was released");
                    }
                    assertTrue(blocked, "Expected worker blocked by parent job lock");
                } finally {
                    blocker.rollback();
                }
            }

            var result = worker.get(30, TimeUnit.SECONDS);
            assertNotNull(result);
            assertNotNull(result.getId());
            assertStock("8.000");
            assertEquals(1, partCount());
            assertEquals(1, transactionCount("STOCK_OUT"));
            assertEquals(0, transactionCount("STOCK_IN"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    private void assertConflict(Runnable action) {
        assertEquals(409, assertThrows(ResponseStatusException.class, action::run)
                .getStatusCode().value());
    }

    private void assertRejectedRestoration(Long partId, int outs, int ins) {
        assertConflict(() -> jobPartService.removeJobPart(partId));
        assertStock("8.000");
        assertEquals(1, partCount());
        assertEquals(outs, transactionCount("STOCK_OUT"));
        assertEquals(ins, transactionCount("STOCK_IN"));
    }

    @Test
    void missingOriginalStockOutRejectsRestoration() {
        var part = jobPartService.addJobPart(request(firstJobId, 2));
        assertEquals(1, sql.update("""
                DELETE FROM garage.stock_transactions
                WHERE stock_item_id = ? AND reference_type = 'JOB_PART'
                  AND reference_id = ? AND transaction_type = 'STOCK_OUT'
                """, stockItemId, part.getId()));
        assertRejectedRestoration(part.getId(), 0, 0);
    }

    @Test
    void inconsistentOriginalQuantityRejectsRestorationAndFinalization() {
        var part = jobPartService.addJobPart(request(firstJobId, 2));
        assertEquals(1, sql.update("""
                UPDATE garage.stock_transactions SET quantity = 1
                WHERE stock_item_id = ? AND reference_type = 'JOB_PART'
                  AND reference_id = ? AND transaction_type = 'STOCK_OUT'
                """, stockItemId, part.getId()));
        assertRejectedRestoration(part.getId(), 1, 0);
        assertConflict(() -> jobPartService.validateStockFinalization(firstJobId));
    }

    @Test
    void priorRestorationLedgerRejectsRepeatedRestoration() {
        var part = jobPartService.addJobPart(request(firstJobId, 2));
        assertEquals(1, sql.update("""
                INSERT INTO garage.stock_transactions
                (stock_item_id, store_location_id, transaction_type, quantity,
                 quantity_before, quantity_after, reference_type, reference_id)
                VALUES (?, ?, 'STOCK_IN', 2, 8, 10, 'JOB_PART', ?)
                """, stockItemId, storeId, part.getId()));
        assertRejectedRestoration(part.getId(), 1, 1);
        assertConflict(() -> jobPartService.validateStockFinalization(firstJobId));
    }

    @Test
    void repeatedRemovalCannotRestoreTwice() {
        var part = jobPartService.addJobPart(request(firstJobId, 2));
        jobPartService.removeJobPart(part.getId());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> jobPartService.removeJobPart(part.getId())).getStatusCode().value());
        assertStock("10.000");
        assertEquals(0, partCount());
        assertEquals(1, transactionCount("STOCK_OUT"));
        assertEquals(1, transactionCount("STOCK_IN"));
    }

    private void assertMismatchUnchanged(String global, String store) {
        assertEquals(0, new BigDecimal(global).compareTo(sql.queryForObject("""
                SELECT current_quantity FROM garage.stock_items WHERE id = ?
                """, BigDecimal.class, stockItemId)));
        assertEquals(0, new BigDecimal(store).compareTo(sql.queryForObject("""
                SELECT quantity FROM garage.store_stock_balances
                WHERE stock_item_id = ? AND store_location_id = ?
                """, BigDecimal.class, stockItemId, storeId)));
    }

    @Test
    void inconsistentStoreBalanceRejectsAddition() {
        assertEquals(1, sql.update("""
                UPDATE garage.store_stock_balances SET quantity = 9
                WHERE stock_item_id = ? AND store_location_id = ?
                """, stockItemId, storeId));
        assertConflict(() -> jobPartService.addJobPart(request(firstJobId, 2)));
        assertMismatchUnchanged("10", "9");
        assertEquals(0, partCount());
        assertEquals(0, transactionCount("STOCK_OUT"));
    }

    @Test
    void inconsistentStoreBalanceRejectsRestoration() {
        var part = jobPartService.addJobPart(request(firstJobId, 2));
        assertEquals(1, sql.update("""
                UPDATE garage.store_stock_balances SET quantity = 7
                WHERE stock_item_id = ? AND store_location_id = ?
                """, stockItemId, storeId));
        assertConflict(() -> jobPartService.removeJobPart(part.getId()));
        assertMismatchUnchanged("8", "7");
        assertEquals(1, partCount());
        assertEquals(1, transactionCount("STOCK_OUT"));
        assertEquals(0, transactionCount("STOCK_IN"));
    }

    // Synthetic completion writer tests the parent-lock contract, not Member03's
    // complete Job Card lifecycle, history or audit transaction.
    @Test
    void partAdditionRejectsAfterSyntheticCompletionWinsParentLock() throws Exception {
        assertIsolatedDatabase();
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<ServiceJobPartDTO> worker;
            try (var blocker = openLockTestConnection();
                 var observer = openLockTestConnection()) {
                blocker.setAutoCommit(false);
                observer.setAutoCommit(true);
                int blockerPid;
                try (var statement = blocker.createStatement();
                     var rs = statement.executeQuery("SELECT pg_backend_pid()")) {
                    assertTrue(rs.next());
                    blockerPid = rs.getInt(1);
                }

                try {
                    try (var statement = blocker.prepareStatement("""
                            SELECT id FROM garage.service_jobs
                            WHERE id = ? FOR UPDATE
                            """)) {
                        statement.setQueryTimeout(5);
                        statement.setLong(1, firstJobId);
                        try (var rs = statement.executeQuery()) {
                            assertTrue(rs.next());
                        }
                    }

                    worker = executor.submit(() ->
                            new TransactionTemplate(transactionManager).execute(status -> {
                                sql.execute("SET LOCAL lock_timeout = '25s'");
                                return jobPartService.addJobPart(request(firstJobId, 2));
                            }));

                    boolean blocked = false;
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
                    try (var statement = observer.prepareStatement("""
                            SELECT EXISTS (
                                SELECT 1 FROM pg_stat_activity a
                                WHERE a.datname = current_database()
                                  AND a.wait_event_type = 'Lock'
                                  AND ? = ANY(pg_blocking_pids(a.pid))
                            )
                            """)) {
                        statement.setQueryTimeout(3);
                        statement.setInt(1, blockerPid);
                        while (System.nanoTime() < deadline) {
                            try (var rs = statement.executeQuery()) {
                                assertTrue(rs.next());
                                blocked = rs.getBoolean(1);
                            }
                            if (blocked || worker.isDone()) break;
                            Thread.sleep(100);
                        }
                    }
                    if (worker.isDone()) {
                        // Surface the actual worker error rather than hiding it.
                        worker.get();
                        fail("Worker finished before the parent row lock was released");
                    }
                    assertTrue(blocked, "Expected worker blocked by parent job lock");
                } finally {
                    try (var update = blocker.prepareStatement("UPDATE garage.service_jobs SET status = 'COMPLETED' WHERE id = ?")) {
                        update.setLong(1, firstJobId);
                        assertEquals(1, update.executeUpdate());
                    }
                    blocker.commit();
                }
            }

            var failure = assertThrows(ExecutionException.class,
                    () -> worker.get(30, TimeUnit.SECONDS));
            var error = assertInstanceOf(ResponseStatusException.class, failure.getCause());
            assertEquals(409, error.getStatusCode().value());
            assertStock("10.000");
            assertEquals(0, partCount());
            assertEquals(0, transactionCount("STOCK_OUT"));
            assertEquals(0, transactionCount("STOCK_IN"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    private void assertPriceSnapshot(Long id, String name, String price, String total) {
        sql.queryForObject("""
                SELECT part_description_snapshot, unit_price, total_amount
                FROM garage.service_job_parts WHERE id = ?
                """, (rs, row) -> {
            assertEquals(name, rs.getString(1));
            assertEquals(new BigDecimal(price), rs.getBigDecimal(2));
            assertEquals(new BigDecimal(total), rs.getBigDecimal(3));
            return Boolean.TRUE;
        }, id);
    }

    @Test
    void manipulatedClientPricesAndDescriptionAreIgnored() {
        var dto = request(firstJobId, 2);
        dto.setUnitPrice(new BigDecimal("0.01"));
        dto.setTotalAmount(new BigDecimal("-99.00"));
        dto.setPartDescriptionSnapshot("Client supplied name");
        var result = jobPartService.addJobPart(dto);
        assertPriceSnapshot(result.getId(), "Synthetic engine oil", "1500.00", "3000.00");
        assertEquals("Synthetic engine oil", result.getPartDescriptionSnapshot());
        assertEquals(new BigDecimal("1500.00"), result.getUnitPrice());
        assertEquals(new BigDecimal("3000.00"), result.getTotalAmount());
        assertStock("8.000");
        assertEquals(1, transactionCount("STOCK_OUT"));
    }

    @Test
    void catalogueChangesDoNotRepriceExistingParts() {
        var first = jobPartService.addJobPart(request(firstJobId, 2));
        assertEquals(1, sql.update("""
                UPDATE garage.stock_items SET item_name = 'Renamed oil', selling_price = 2000
                WHERE id = ?
                """, stockItemId));
        var second = jobPartService.addJobPart(request(secondJobId, 1));
        assertPriceSnapshot(first.getId(), "Synthetic engine oil", "1500.00", "3000.00");
        assertPriceSnapshot(second.getId(), "Renamed oil", "2000.00", "2000.00");
        var read = jobPartService.getPartsByJobId(firstJobId).getFirst();
        assertEquals("Synthetic engine oil", read.getPartDescriptionSnapshot());
        assertEquals(new BigDecimal("1500.00"), read.getUnitPrice());
        assertEquals(new BigDecimal("3000.00"), read.getTotalAmount());
        assertStock("7.000");
        assertEquals(2, transactionCount("STOCK_OUT"));
    }

    @Test
    void fractionalQuantityRoundsHalfUpInDatabase() {
        assertEquals(1, sql.update("UPDATE garage.stock_items SET selling_price = 1 WHERE id = ?", stockItemId));
        var result = jobPartService.addJobPart(request(firstJobId, 1.005));
        assertPriceSnapshot(result.getId(), "Synthetic engine oil", "1.00", "1.01");
        assertStock("8.995");
        assertEquals(1, transactionCount("STOCK_OUT"));
    }

    @Test
    void zeroSellingPriceRejectsWithoutWrites() {
        assertEquals(1, sql.update("UPDATE garage.stock_items SET selling_price = 0 WHERE id = ?", stockItemId));
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> jobPartService.addJobPart(request(firstJobId, 2))).getStatusCode().value());
        assertStock("10.000");
        assertEquals(0, partCount());
        assertEquals(0, transactionCount("STOCK_OUT"));
    }

    @Test
    void monetaryOverflowRejectsWithoutWrites() {
        sql.update("""
                UPDATE garage.stock_items SET current_quantity = 100000000,
                    selling_price = 9999999999.99 WHERE id = ?
                """, stockItemId);
        sql.update("""
                UPDATE garage.store_stock_balances SET quantity = 100000000
                WHERE stock_item_id = ? AND store_location_id = ?
                """, stockItemId, storeId);
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> jobPartService.addJobPart(request(firstJobId, 100000000))).getStatusCode().value());
        assertStock("100000000.000");
        assertEquals(0, partCount());
        assertEquals(0, transactionCount("STOCK_OUT"));
    }

    @Test
    void snapshotAndStockRollbackWhenMovementFails() {
        var existing = jobPartService.addJobPart(request(firstJobId, 1));
        installFailureConstraint();
        try {
            var error = assertThrows(DataIntegrityViolationException.class,
                    () -> jobPartService.addJobPart(request(secondJobId, 2)));
            assertConstraintFailure(error);
            assertStock("9.000");
            assertEquals(1, partCount());
            assertEquals(1, transactionCount("STOCK_OUT"));
            assertPriceSnapshot(existing.getId(), "Synthetic engine oil", "1500.00", "1500.00");
        } finally {
            removeFailureConstraint();
        }
    }

    @Test
    void issueUsesCatalogueValuesCommittedByConcurrentWriter() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ServiceJobPartDTO> worker;
            try (var blocker = openLockTestConnection();
                 var observer = openLockTestConnection()) {
                blocker.setAutoCommit(false);
                int blockerPid;
                try (var statement = blocker.createStatement();
                     var rs = statement.executeQuery("SELECT pg_backend_pid()")) {
                    assertTrue(rs.next());
                    blockerPid = rs.getInt(1);
                }
                try {
                    try (var update = blocker.prepareStatement("""
                            UPDATE garage.stock_items SET selling_price = 1750.25,
                                item_name = 'Concurrent catalogue name', version = version + 1
                            WHERE id = ?
                            """)) {
                        update.setQueryTimeout(5);
                        update.setLong(1, stockItemId);
                        assertEquals(1, update.executeUpdate());
                    }
                    worker = executor.submit(() ->
                            new TransactionTemplate(transactionManager).execute(status -> {
                                sql.execute("SET LOCAL lock_timeout = '25s'");
                                return jobPartService.addJobPart(request(firstJobId, 2));
                            }));
                    boolean blocked = false;
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
                    try (var statement = observer.prepareStatement("""
                            SELECT EXISTS (
                                SELECT 1 FROM pg_stat_activity a
                                WHERE a.datname = current_database()
                                  AND a.wait_event_type = 'Lock'
                                  AND ? = ANY(pg_blocking_pids(a.pid))
                            )
                            """)) {
                        statement.setQueryTimeout(3);
                        statement.setInt(1, blockerPid);
                        while (System.nanoTime() < deadline) {
                            try (var rs = statement.executeQuery()) {
                                assertTrue(rs.next());
                                blocked = rs.getBoolean(1);
                            }
                            if (blocked || worker.isDone()) break;
                            Thread.sleep(100);
                        }
                    }
                    if (worker.isDone()) {
                        worker.get();
                        fail("Issue finished before catalogue writer released its lock");
                    }
                    assertTrue(blocked, "Expected issue to wait for catalogue writer");
                    blocker.commit();
                } finally {
                    blocker.rollback();
                }
            }
            var result = worker.get(30, TimeUnit.SECONDS);
            assertPriceSnapshot(result.getId(), "Concurrent catalogue name", "1750.25", "3500.50");
            assertStock("8.000");
            assertEquals(1, partCount());
            assertEquals(1, transactionCount("STOCK_OUT"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }
    @Test
    void partDescriptionSnapshotColumnSupports255Characters() {

        Integer length = sql.queryForObject("""
            SELECT character_maximum_length
            FROM information_schema.columns
            WHERE table_schema = 'garage'
              AND table_name = 'service_job_parts'
              AND column_name = 'part_description_snapshot'
            """, Integer.class);

        assertEquals(255, length);

        String nullable = sql.queryForObject("""
            SELECT is_nullable
            FROM information_schema.columns
            WHERE table_schema = 'garage'
              AND table_name = 'service_job_parts'
              AND column_name = 'part_description_snapshot'
            """, String.class);

        assertEquals("YES", nullable);
    }
    @Autowired
    private WebApplicationContext demoWebContext;

    @Test
    void demoEngineOilIssuanceThroughHttpApi() throws Exception {

        verifyDemoIssuance(
                "Engine Oil",
                "L",
                "20.000",
                4,
                "16.000",
                "1500.00",
                "6000.00"
        );
    }

    @Test
    void demoOilFilterIssuanceThroughHttpApi() throws Exception {

        verifyDemoIssuance(
                "Oil Filter",
                "PCS",
                "10.000",
                1,
                "9.000",
                "1250.00",
                "1250.00"
        );
    }

    private void verifyDemoIssuance(
            String name,
            String unit,
            String initial,
            int issued,
            String remaining,
            String price,
            String expectedTotal
    ) throws Exception {

        assertIsolatedDatabase();

        // Prepare synthetic stock in disposable PostgreSQL.
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> {

                    assertEquals(1, sql.update("""
                        UPDATE garage.stock_items
                        SET item_name = ?,
                            unit = ?,
                            current_quantity = ?,
                            selling_price = ?
                        WHERE id = ?
                        """,
                            name,
                            unit,
                            new BigDecimal(initial),
                            new BigDecimal(price),
                            stockItemId));

                    assertEquals(1, sql.update("""
                        UPDATE garage.store_stock_balances
                        SET quantity = ?
                        WHERE stock_item_id = ?
                          AND store_location_id = ?
                        """,
                            new BigDecimal(initial),
                            stockItemId,
                            storeId));
                });

        MockMvc mvc = MockMvcBuilders
                .webAppContextSetup(demoWebContext)
                .apply(springSecurity())
                .build();

        var staff = user("synthetic-demo-staff")
                .authorities(
                        new SimpleGrantedAuthority("inventory:read"),
                        new SimpleGrantedAuthority("service:create"),
                        new SimpleGrantedAuthority("service:read")
                );

        String itemUrl = "/api/inventory/items/" + stockItemId;

        String storeUrl =
                "/api/inventory/stores/" + storeId + "/stock";

        String requestBody = """
            {
                "serviceJobId": %d,
                "partId": %d,
                "storeLocationId": %d,
                "quantity": %d,
                "unitPrice": 1,
                "totalAmount": 1,
                "partDescriptionSnapshot": "Client supplied value"
            }
            """.formatted(
                firstJobId,
                stockItemId,
                storeId,
                issued
        );

        assertStock(initial);
        assertEquals(0, partCount());
        assertEquals(0, transactionCount("STOCK_OUT"));

        // Reject requests without authentication.
        mvc.perform(post("/api/service-job-parts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isUnauthorized());

        // Reject staff without service:create permission.
        mvc.perform(post("/api/service-job-parts")
                        .with(user("synthetic-read-only")
                                .authorities(new SimpleGrantedAuthority(
                                        "inventory:read")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        assertStock(initial);
        assertEquals(0, partCount());

        // Read actual initial stock through the API.
        String beforeGlobal = mvc.perform(
                        get(itemUrl).with(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentQuantity")
                        .value(Double.parseDouble(initial)))
                .andReturn().getResponse().getContentAsString();

        String beforeStore = mvc.perform(
                        get(storeUrl).with(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].availableQuantity")
                        .value(Double.parseDouble(initial)))
                .andReturn().getResponse().getContentAsString();

        // Issue the requested part through the real controller.
        String issueResponse = mvc.perform(
                        post("/api/service-job-parts")
                                .with(staff)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partDescriptionSnapshot")
                        .value(name))
                .andExpect(jsonPath("$.quantity")
                        .value((double) issued))
                .andExpect(jsonPath("$.unitPrice")
                        .value(Double.parseDouble(price)))
                .andExpect(jsonPath("$.totalAmount")
                        .value(Double.parseDouble(expectedTotal)))
                .andReturn().getResponse().getContentAsString();

        // Confirm persisted stock and pricing.
        assertStock(remaining);
        assertEquals(1, partCount());
        assertEquals(1, transactionCount("STOCK_OUT"));
        assertEquals(0, transactionCount("STOCK_IN"));

        Long partRecordId = sql.queryForObject("""
            SELECT id
            FROM garage.service_job_parts
            WHERE part_id = ?
            """, Long.class, stockItemId);

        assertNotNull(partRecordId);

        assertPriceSnapshot(
                partRecordId,
                name,
                price,
                expectedTotal
        );

        assertEquals(1, sql.queryForObject("""
            SELECT COUNT(*)
            FROM garage.stock_transactions
            WHERE stock_item_id = ?
              AND store_location_id = ?
              AND reference_type = 'JOB_PART'
              AND reference_id = ?
              AND transaction_type = 'STOCK_OUT'
              AND quantity = ?
              AND quantity_before = ?
              AND quantity_after = ?
            """,
                Integer.class,
                stockItemId,
                storeId,
                partRecordId,
                BigDecimal.valueOf(issued),
                new BigDecimal(initial),
                new BigDecimal(remaining)));

        // Retrieve updated balances through real APIs.
        String afterGlobal = mvc.perform(
                        get(itemUrl).with(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentQuantity")
                        .value(Double.parseDouble(remaining)))
                .andReturn().getResponse().getContentAsString();

        String afterStore = mvc.perform(
                        get(storeUrl).with(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].availableQuantity")
                        .value(Double.parseDouble(remaining)))
                .andReturn().getResponse().getContentAsString();

        String movements = mvc.perform(get(
                        "/api/inventory/stock-transactions/item/"
                                + stockItemId
                                + "/store/" + storeId)
                        .with(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].transactionType")
                        .value("STOCK_OUT"))
                .andReturn().getResponse().getContentAsString();

        String persistedParts = mvc.perform(get(
                        "/api/service-job-parts/job/" + firstJobId)
                        .with(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].partDescriptionSnapshot")
                        .value(name))
                .andReturn().getResponse().getContentAsString();

        // Capture actual synthetic API evidence.
        System.out.println("=== DEMO EVIDENCE: " + name + " ===");
        System.out.println("BEFORE_GLOBAL: " + beforeGlobal);
        System.out.println("BEFORE_STORE: " + beforeStore);
        System.out.println("ISSUE_REQUEST: " + requestBody);
        System.out.println("ISSUE_RESPONSE: " + issueResponse);
        System.out.println("AFTER_GLOBAL: " + afterGlobal);
        System.out.println("AFTER_STORE: " + afterStore);
        System.out.println("STOCK_MOVEMENTS: " + movements);
        System.out.println("PERSISTED_PARTS: " + persistedParts);
        System.out.println("=== DEMO VERIFICATION PASSED ===");
    }
}
