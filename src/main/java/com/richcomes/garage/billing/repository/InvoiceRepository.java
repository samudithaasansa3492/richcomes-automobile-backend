package com.richcomes.garage.billing.repository;

import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
            SELECT invoice
            FROM Invoice invoice
            WHERE invoice.id = :invoiceId
            """)
    Optional<Invoice> findByIdForUpdate(
            @Param("invoiceId") Long invoiceId
    );
}