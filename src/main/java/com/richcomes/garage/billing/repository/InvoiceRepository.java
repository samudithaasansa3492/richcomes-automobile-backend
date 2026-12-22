package com.richcomes.garage.billing.repository;

import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends
        JpaRepository<Invoice, Long>,
        JpaSpecificationExecutor<Invoice> {

    Optional<Invoice> findFirstByServiceJobIdAndStatusNotOrderByIdDesc(
            Integer serviceJobId,
            InvoiceStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT invoice FROM Invoice invoice
            WHERE invoice.serviceJobId = :jobId
              AND invoice.status <> :cancelled
            ORDER BY invoice.id
            """)
    List<Invoice> findActiveByJobForUpdate(
            @Param("jobId") Integer jobId,
            @Param("cancelled") InvoiceStatus cancelled
    );

    @Query(value = """
            SELECT customer_id, vehicle_id
            FROM garage.service_jobs
            WHERE id = :jobId
            """, nativeQuery = true)
    List<Object[]> findJobAssociations(@Param("jobId") Integer jobId);

    // =====================================================
    // F1 - AUTHORITATIVE INVOICE FOR SERVICE HISTORY
    // =====================================================

    Optional<Invoice> findFirstByServiceJobIdAndStatusInOrderByIdDesc(
            Integer serviceJobId,
            Collection<InvoiceStatus> statuses
    );

    // =====================================================
    // F3 - TOTAL INVOICED AMOUNT BY DATE RANGE
    // =====================================================

    @Query("""
            SELECT COALESCE(SUM(invoice.totalAmount), 0)
            FROM Invoice invoice
            WHERE invoice.invoiceDate >= :startInclusive
              AND invoice.invoiceDate < :endExclusive
              AND invoice.status IN :statuses
            """)
    BigDecimal sumInvoicesForPeriod(
            @Param("startInclusive")
            LocalDateTime startInclusive,

            @Param("endExclusive")
            LocalDateTime endExclusive,

            @Param("statuses")
            Collection<InvoiceStatus> statuses
    );

    // =====================================================
    // F3 - INVOICE COUNT BY DATE RANGE
    // =====================================================

    @Query("""
            SELECT COUNT(invoice)
            FROM Invoice invoice
            WHERE invoice.invoiceDate >= :startInclusive
              AND invoice.invoiceDate < :endExclusive
              AND invoice.status IN :statuses
            """)
    long countInvoicesForPeriod(
            @Param("startInclusive")
            LocalDateTime startInclusive,

            @Param("endExclusive")
            LocalDateTime endExclusive,

            @Param("statuses")
            Collection<InvoiceStatus> statuses
    );

    // =====================================================
    // F3 - INVOICE STATUS BREAKDOWN
    // =====================================================

    @Query("""
            SELECT invoice.status,
                   COUNT(invoice),
                   SUM(invoice.totalAmount)
            FROM Invoice invoice
            WHERE invoice.invoiceDate >= :startInclusive
              AND invoice.invoiceDate < :endExclusive
            GROUP BY invoice.status
            """)
    List<Object[]> summarizeInvoicesByStatus(
            @Param("startInclusive")
            LocalDateTime startInclusive,

            @Param("endExclusive")
            LocalDateTime endExclusive
    );

    // =====================================================
    // F3 - INVOICES FOR CURRENT BALANCE RECONCILIATION
    // =====================================================

    @Query(value = """
            SELECT COALESCE(SUM(i.total_amount - COALESCE(p.paid,0)),0)
            FROM garage.sales_invoices i
            LEFT JOIN (SELECT invoice_id,SUM(amount) paid FROM garage.payments GROUP BY invoice_id) p
              ON p.invoice_id=i.id
            WHERE i.status IN ('ISSUED','PAID')
            """, nativeQuery = true)
    BigDecimal sumCurrentOutstanding();

    List<Invoice> findByStatusIn(
            Collection<InvoiceStatus> statuses
    );

    @Query(value = """
            SELECT id FROM garage.service_jobs WHERE id = :jobId FOR UPDATE
            """, nativeQuery = true)
    Optional<Integer> lockServiceJobForDraftCreation(@Param("jobId") Integer jobId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT invoice
            FROM Invoice invoice
            WHERE invoice.id = :invoiceId
            """)
    Optional<Invoice> findByIdForUpdate(
            @Param("invoiceId") Long invoiceId
    );
}
