package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceQuotation;
import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ServiceQuotationRepository
        extends JpaRepository<ServiceQuotation, Long>,
        JpaSpecificationExecutor<ServiceQuotation> {

    Optional<ServiceQuotation> findByQuotationNo(
            String quotationNo
    );

    boolean existsByQuotationNo(
            String quotationNo
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT q
            FROM ServiceQuotation q
            WHERE q.id = :id
            """)
    Optional<ServiceQuotation> findLockedById(
            @Param("id") Long id
    );
}