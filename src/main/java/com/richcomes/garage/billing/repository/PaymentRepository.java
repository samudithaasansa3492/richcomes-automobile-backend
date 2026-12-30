package com.richcomes.garage.billing.repository;

import com.richcomes.garage.billing.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long>,
        JpaSpecificationExecutor<Payment> {

    List<Payment> findByInvoice_IdOrderByPaymentDateAscIdAsc(
            Long invoiceId
    );

    @Query("""
            SELECT COALESCE(SUM(payment.amount), 0)
            FROM Payment payment
            WHERE payment.invoice.id = :invoiceId
            """)
    BigDecimal sumAmountByInvoiceId(
            @Param("invoiceId") Long invoiceId
    );

    @Query("""
            SELECT COALESCE(SUM(payment.amount), 0)
            FROM Payment payment
            WHERE payment.invoice.id = :invoiceId
              AND (payment.paymentDate < :paymentDate
                   OR (payment.paymentDate = :paymentDate AND payment.id <= :paymentId))
            """)
    BigDecimal sumPaymentsThrough(@Param("invoiceId") Long invoiceId,
                                  @Param("paymentDate") LocalDateTime paymentDate,
                                  @Param("paymentId") Long paymentId);

    boolean existsByInvoice_IdAndReferenceNo(
            Long invoiceId,
            String referenceNo
    );

    @Query("""
            SELECT COALESCE(SUM(payment.amount), 0)
            FROM Payment payment
            WHERE payment.paymentDate >= :startInclusive
              AND payment.paymentDate < :endExclusive
            """)
    BigDecimal sumPaymentsForPeriod(
            @Param("startInclusive")
            LocalDateTime startInclusive,

            @Param("endExclusive")
            LocalDateTime endExclusive
    );

    @Query("""
            SELECT payment.paymentMethod,
                   COUNT(payment),
                   SUM(payment.amount)
            FROM Payment payment
            WHERE payment.paymentDate >= :startInclusive
              AND payment.paymentDate < :endExclusive
            GROUP BY payment.paymentMethod
            """)
    List<Object[]> summarizePaymentsByMethod(
            @Param("startInclusive")
            LocalDateTime startInclusive,

            @Param("endExclusive")
            LocalDateTime endExclusive
    );
}
