package com.richcomes.garage.billing.integration;

import com.richcomes.garage.billing.dto.PaymentCreateRequest;
import com.richcomes.garage.billing.dto.InvoiceItemRequest;
import com.richcomes.garage.billing.dto.JobBillingDetails;
import com.richcomes.garage.billing.enums.InvoiceItemType;
import com.richcomes.garage.billing.service.JobBillingAdapter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.richcomes.garage.billing.enums.PaymentMethod;
import com.richcomes.garage.billing.service.InvoiceService;
import com.richcomes.garage.billing.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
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

import static org.junit.jupiter.api.Assertions.assertNull;

import com.richcomes.garage.billing.dto.PaymentSummaryResponse;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeoutException;

import com.richcomes.garage.report.integration.BillingReportAdapter;
import com.richcomes.garage.report.service.ReportDateRangeResolver;
import java.time.LocalDate;

@SpringBootTest
@ActiveProfiles("isolated-pg")
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnabledIfEnvironmentVariable(
        named = "RICHCOMES_LOCAL_PG_TESTS",
        matches = "YES"
)
class BillingConcurrencyPostgresIT {

    private static final AtomicInteger VEHICLE_SEQUENCE = new AtomicInteger();

    @Autowired
    DataSource dataSource;

    @Autowired JdbcTemplate sql;
    @Autowired PaymentService payments;
    @Autowired InvoiceService invoices;
    @Autowired PlatformTransactionManager transactions;
    @MockitoBean JobBillingAdapter jobBillingAdapter;

    @Autowired BillingReportAdapter billingReports;

    @Test
    void concurrentDraftCreationPersistsOnlyOneActiveInvoice() throws Exception {
        var fixture = createCompletedJob();
        var item = new InvoiceItemRequest();
        item.setItemType(InvoiceItemType.LABOUR);
        item.setDescription("Synthetic workshop labour");
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(new BigDecimal("100.00"));

        var job = new JobBillingDetails();
        job.setServiceJobId(fixture.jobId());
        job.setCustomerId(fixture.customerId());
        job.setVehicleId(fixture.vehicleId());
        job.setJobStatus("COMPLETED");
        job.setItems(List.of(item));
        when(jobBillingAdapter.getBillingDetails(fixture.jobId())).thenReturn(job);

        var firstId = new AtomicReference<Long>();
        var secondId = new AtomicReference<Long>();
        assertEquals(List.of(200, 200), race(
                () -> firstId.set(invoices.createDraft(fixture.jobId()).getId()),
                () -> secondId.set(invoices.createDraft(fixture.jobId()).getId())));
        assertEquals(1L, sql.queryForObject("""
                SELECT count(*) FROM garage.sales_invoices
                WHERE service_job_id = ? AND status <> 'CANCELLED'
                """, Long.class, fixture.jobId()));
        Long persistedId = sql.queryForObject("""
                SELECT id FROM garage.sales_invoices
                WHERE service_job_id = ? AND status <> 'CANCELLED'
                """, Long.class, fixture.jobId());
        assertEquals(persistedId, firstId.get());
        assertEquals(persistedId, secondId.get());
    }

    @BeforeEach
    void requireDisposableDatabase() throws SQLException {
        assertIsolatedPostgres();
    }

    @Test
    void concurrentPaymentsCannotOverpay() throws Exception {
        long id = createInvoice("ISSUED");
        assertEquals(List.of(200, 409), race(
                () -> pay(id, "60.00", "A"), () -> pay(id, "60.00", "B")));
        assertPaymentState(id, "60.00", "ISSUED");
    }

    @Test
    void concurrentPaymentsCannotReuseReference() throws Exception {
        long id = createInvoice("ISSUED");
        assertEquals(List.of(200, 409), race(
                () -> pay(id, "25.00", "SAME"), () -> pay(id, "25.00", "SAME")));
        assertPaymentState(id, "25.00", "ISSUED");
    }

    @Test
    void onlyOneOfIssuanceAndDraftCancellationSucceeds() throws Exception {
        long id = createInvoice("DRAFT");
        assertEquals(List.of(200, 409), race(
                () -> invoices.issueInvoice(id), () -> invoices.cancelInvoice(id)));
        String status = sql.queryForObject(
                "SELECT status FROM garage.sales_invoices WHERE id = ?", String.class, id);
        assertTrue(List.of("ISSUED", "CANCELLED").contains(status));
    }

    @Test
    void concurrentIssuanceAllocatesDistinctInvoiceNumbers() throws Exception {
        long first = createInvoice("DRAFT");
        long second = createInvoice("DRAFT");
        assertEquals(List.of(200, 200), race(
                () -> invoices.issueInvoice(first), () -> invoices.issueInvoice(second)));
        assertEquals(List.of("INV-" + first, "INV-" + second), sql.queryForList("""
                SELECT invoice_no FROM garage.sales_invoices
                WHERE id IN (?, ?) AND status = 'ISSUED' ORDER BY id
                """, String.class, first, second));
    }

    private record CompletedJob(long jobId, long customerId, long vehicleId) {}

    private CompletedJob createCompletedJob() {
        Long customerId = sql.queryForObject("""
                INSERT INTO garage.customers (customer_type, name, address, mobile, city)
                VALUES ('COMPANY', 'Synthetic Billing Test', 'Test address', '0700000000', 'Test city')
                RETURNING id
                """, Long.class);
        Long vehicleId = sql.queryForObject("""
                INSERT INTO garage.vehicles (customer_id, vehicle_number, vehicle_type)
                VALUES (?, ?, 'CAR') RETURNING id
                """, Long.class, customerId,
                String.format("BT-%04d", VEHICLE_SEQUENCE.incrementAndGet()));
        Integer jobId = sql.queryForObject("""
                INSERT INTO garage.service_jobs (job_no, customer_id, vehicle_id, status)
                VALUES ('BILL-' || nextval('garage.service_job_number_seq'), ?, ?, 'COMPLETED') RETURNING id
                """, Integer.class, customerId, vehicleId);
        return new CompletedJob(jobId, customerId, vehicleId);
    }

    @Test
    void verifiesJobSettlementOnlyAfterFullPaymentCommits() {
        var fixture = createCompletedJob();
        assertEquals(false, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));

        long invoiceId = createInvoice(fixture, "DRAFT");
        invoices.issueInvoice(invoiceId);
        pay(invoiceId, "40.00", "PARTIAL");
        assertEquals(false, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            pay(invoiceId, "60.00", "FINAL");
            status.setRollbackOnly();
        });
        assertEquals(false, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));
        assertPaymentState(invoiceId, "40.00", "ISSUED");

        pay(invoiceId, "60.00", "FINAL");
        assertEquals(true, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));
        assertEquals("PAID", sql.queryForObject(
                "SELECT status FROM garage.sales_invoices WHERE id = ?",
                String.class, invoiceId));
    }

    @Test
    void rejectsDuplicateActiveInvoicesForJobClosure() {
        var fixture = createCompletedJob();
        long paidInvoice = createInvoice(fixture, "DRAFT");
        invoices.issueInvoice(paidInvoice);
        pay(paidInvoice, "100.00", "PAID-" + paidInvoice);
        assertEquals(true, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));

        assertThrows(org.springframework.dao.DuplicateKeyException.class,
                () -> createInvoice(fixture, "DRAFT"));
        assertEquals(true, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));
    }

    @Test
    void rejectsInvoiceWithDifferentJobAssociations() {
        var fixture = createCompletedJob();
        long invoiceId = createInvoice(fixture, "DRAFT");
        invoices.issueInvoice(invoiceId);
        pay(invoiceId, "100.00", "PAID-" + invoiceId);
        assertEquals(true, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));

        var other = createCompletedJob();
        sql.update("UPDATE garage.sales_invoices SET customer_id = ? WHERE id = ?",
                other.customerId(), invoiceId);
        assertEquals(false, payments.hasFullyPaidInvoiceForJob(fixture.jobId()));
    }

    private long createInvoice(String status) {
        return createInvoice(createCompletedJob(), status);
    }

    private long createInvoice(CompletedJob fixture, String status) {
        return sql.queryForObject("""
                INSERT INTO garage.sales_invoices
                    (service_job_id, customer_id, vehicle_id, status, subtotal, total_amount)
                VALUES (?, ?, ?, ?, 100.00, 100.00) RETURNING id
                """, Long.class, fixture.jobId(), fixture.customerId(),
                fixture.vehicleId(), status);
    }

    @Test
    void rejectsAmountsThatWouldBeRoundedOrOverflow() {
        long id = createInvoice("ISSUED");
        for (String amount : List.of("99.999", "100000000000000000.00")) {
            var failure = assertThrows(ResponseStatusException.class,
                    () -> pay(id, amount, "INVALID"));
            assertEquals(400, failure.getStatusCode().value());
        }
        assertNoPaymentsAndInvoiceStillIssued(id);
    }

    @Test
    void rollsBackFullPaymentAndPaidStatusIfTransactionFails() {
        long id = createInvoice("ISSUED");
        var transaction = new TransactionTemplate(transactions);
        var forcedFailure = new IllegalStateException("Synthetic transaction failure");

        var failure = assertThrows(IllegalStateException.class, () ->
                transaction.executeWithoutResult(status -> {
                    pay(id, "100.000", "ROLLBACK");
                    throw forcedFailure;
                }));
        assertEquals(forcedFailure, failure);
        assertNoPaymentsAndInvoiceStillIssued(id);

        pay(id, "100.000", "ROLLBACK");
        assertPaymentState(id, "100.00", "PAID");
    }

    private void assertNoPaymentsAndInvoiceStillIssued(long id) {
        assertEquals(0L, sql.queryForObject(
                "SELECT count(*) FROM garage.payments WHERE invoice_id = ?", Long.class, id));
        assertEquals("ISSUED", sql.queryForObject(
                "SELECT status FROM garage.sales_invoices WHERE id = ?", String.class, id));
    }

    private void pay(long id, String amount, String reference) {
        var request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal(amount));
        request.setPaymentMethod(PaymentMethod.CASH);
        request.setReferenceNo(reference);
        payments.recordPayment(id, request);
    }

    private void assertPaymentState(long id, String paid, String status) {
        assertEquals(1L, sql.queryForObject(
                "SELECT count(*) FROM garage.payments WHERE invoice_id = ?", Long.class, id));
        assertEquals(0, new BigDecimal(paid).compareTo(sql.queryForObject(
                "SELECT sum(amount) FROM garage.payments WHERE invoice_id = ?", BigDecimal.class, id)));
        assertEquals(status, sql.queryForObject(
                "SELECT status FROM garage.sales_invoices WHERE id = ?", String.class, id));
    }

    private List<Integer> race(Runnable first, Runnable second) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);
        try {
            var a = executor.submit(() -> invoke(start, first));
            var b = executor.submit(() -> invoke(start, second));
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS))
                    .stream().sorted().toList();
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private int invoke(CyclicBarrier start, Runnable operation) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            operation.run();
            return 200;
        } catch (ResponseStatusException failure) {
            return failure.getStatusCode().value();
        }
    }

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

    @Test
    void blocksZeroTotalInvoiceIssuanceInPostgres() {
        long id = createInvoice("DRAFT");
        sql.update("""
            UPDATE garage.sales_invoices
            SET subtotal = 0, total_amount = 0
            WHERE id = ?
            """, id);

        var failure = assertThrows(ResponseStatusException.class,
                () -> invoices.issueInvoice(id));

        assertEquals(409, failure.getStatusCode().value());
        assertEquals("DRAFT", sql.queryForObject(
                "SELECT status FROM garage.sales_invoices WHERE id = ?",
                String.class, id));
        assertNull(sql.queryForObject(
                "SELECT invoice_no FROM garage.sales_invoices WHERE id = ?",
                String.class, id));
        assertEquals(0L, sql.queryForObject(
                "SELECT count(*) FROM garage.payments WHERE invoice_id = ?",
                Long.class, id));
    }

    @Test
    void paymentSummaryWaitsForPaymentAndReturnsConsistentState() throws Exception {
        long invoiceId = createInvoice("ISSUED");
        var paymentWritten = new CountDownLatch(1);
        var releasePayment = new CountDownLatch(1);
        var readerStarted = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);

        try {
            var writer = executor.submit(() -> {
                new TransactionTemplate(transactions).executeWithoutResult(status -> {
                    pay(invoiceId, "100.00", "SUMMARY-RACE");
                    paymentWritten.countDown();

                    try {
                        assertTrue(releasePayment.await(10, TimeUnit.SECONDS));
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(exception);
                    }
                });
            });

            assertTrue(paymentWritten.await(10, TimeUnit.SECONDS));

            var reader = executor.submit(() -> {
                readerStarted.countDown();
                return payments.getPaymentSummary(invoiceId);
            });

            assertTrue(readerStarted.await(10, TimeUnit.SECONDS));
            assertThrows(
                    TimeoutException.class,
                    () -> reader.get(300, TimeUnit.MILLISECONDS)
            );

            releasePayment.countDown();
            writer.get(10, TimeUnit.SECONDS);

            PaymentSummaryResponse summary = reader.get(10, TimeUnit.SECONDS);
            assertEquals(0, new BigDecimal("100.00")
                    .compareTo(summary.getInvoiceTotal()));
            assertEquals(0, new BigDecimal("100.00")
                    .compareTo(summary.getPaidAmount()));
            assertEquals(0, BigDecimal.ZERO
                    .compareTo(summary.getOutstandingBalance()));
            assertEquals(
                    com.richcomes.garage.billing.enums.InvoiceStatus.PAID,
                    summary.getInvoiceStatus()
            );
        } finally {
            releasePayment.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void issuedInvoiceAndPaymentsAppearInFinancialReportTotals() {
        var window = new ReportDateRangeResolver.DateWindow(
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(1)
        );

        BigDecimal invoicedBefore = billingReports.getTotalInvoicedAmount(window);
        BigDecimal paymentsBefore = billingReports.getPaymentsReceived(window);
        long countBefore = billingReports.getInvoiceCount(window);

        long invoiceId = createInvoice("DRAFT");
        assertEquals(countBefore, billingReports.getInvoiceCount(window));

        invoices.issueInvoice(invoiceId);
        assertEquals(countBefore + 1, billingReports.getInvoiceCount(window));
        assertEquals(0, invoicedBefore.add(new BigDecimal("100.00"))
                .compareTo(billingReports.getTotalInvoicedAmount(window)));

        pay(invoiceId, "40.00", "REPORT-PARTIAL-" + invoiceId);
        assertEquals(0, paymentsBefore.add(new BigDecimal("40.00"))
                .compareTo(billingReports.getPaymentsReceived(window)));

        pay(invoiceId, "60.00", "REPORT-FINAL-" + invoiceId);
        assertEquals(0, paymentsBefore.add(new BigDecimal("100.00"))
                .compareTo(billingReports.getPaymentsReceived(window)));
        assertEquals(0, invoicedBefore.add(new BigDecimal("100.00"))
                .compareTo(billingReports.getTotalInvoicedAmount(window)));
    }
}
