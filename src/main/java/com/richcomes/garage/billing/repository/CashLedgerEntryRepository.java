package com.richcomes.garage.billing.repository;

import com.richcomes.garage.billing.entity.CashLedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface CashLedgerEntryRepository extends JpaRepository<CashLedgerEntry, Long>,
        JpaSpecificationExecutor<CashLedgerEntry> {

    @Query("""
            SELECT COALESCE(SUM(entry.amount), 0)
            FROM CashLedgerEntry entry
            WHERE entry.createdAt >= :startInclusive AND entry.createdAt < :endExclusive
            """)
    BigDecimal sumEntriesForPeriod(@Param("startInclusive") LocalDateTime startInclusive,
                                   @Param("endExclusive") LocalDateTime endExclusive);

    @Query("SELECT COALESCE(SUM(entry.amount), 0) FROM CashLedgerEntry entry")
    BigDecimal sumAllEntries();
}
