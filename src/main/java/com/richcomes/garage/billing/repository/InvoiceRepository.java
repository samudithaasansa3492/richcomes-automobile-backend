package com.richcomes.garage.billing.repository;

import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.enums.InvoiceStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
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

    // =====================================================
    // EXISTING MEMBER 05 - SERVICE JOB INVOICE RETRIEVAL
    // =====================================================

    Optional<Invoice> findFirstByServiceJobIdAndStatusNotOrderByIdDesc(
            Integer serviceJobId,
            InvoiceStatus status
    );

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

    List<Invoice> findByStatusIn(
            Collection<InvoiceStatus> statuses
    );
}
