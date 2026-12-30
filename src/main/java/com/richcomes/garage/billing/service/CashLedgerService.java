package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.CashLedgerEntryResponse;
import com.richcomes.garage.billing.dto.CashLedgerSummaryResponse;
import com.richcomes.garage.billing.entity.CashLedgerEntry;
import com.richcomes.garage.billing.repository.CashLedgerEntryRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Locale;

@Service
public class CashLedgerService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Colombo");
    private final CashLedgerEntryRepository repository;

    public CashLedgerService(CashLedgerEntryRepository repository) { this.repository = repository; }

    @Transactional(readOnly = true)
    public CashLedgerSummaryResponse summary() {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        var start = today.atStartOfDay();
        var end = today.plusDays(1).atStartOfDay();
        var todayTotal = repository.sumEntriesForPeriod(start, end);
        var total = repository.sumAllEntries();
        return new CashLedgerSummaryResponse(
                todayTotal == null ? java.math.BigDecimal.ZERO : todayTotal,
                total == null ? java.math.BigDecimal.ZERO : total);
    }

    @Transactional(readOnly = true)
    public Page<CashLedgerEntryResponse> search(String search, Long customerId,
            LocalDate from, LocalDate to, int page, int size) {
        if ((customerId != null && customerId <= 0) || page < 0 || size < 1 || size > 100
                || (from != null && to != null && from.isAfter(to))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cash ledger filters");
        }
        Specification<CashLedgerEntry> spec = (root, query, cb) -> {
            var filters = new ArrayList<Predicate>();
            var invoice = root.join("invoice");
            if (customerId != null) filters.add(cb.equal(invoice.get("customerId"), customerId));
            if (from != null) filters.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from.atStartOfDay()));
            if (to != null) filters.add(cb.lessThan(root.get("createdAt"), to.plusDays(1).atStartOfDay()));
            if (search != null && !search.isBlank()) {
                String term = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                filters.add(cb.or(cb.like(cb.lower(invoice.get("invoiceNo")), term),
                        cb.like(cb.lower(invoice.get("customerName")), term),
                        cb.like(cb.lower(root.get("referenceNo")), term),
                        cb.like(cb.lower(root.get("createdBy")), term)));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
        return repository.findAll(spec, PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"))))
                .map(this::toResponse);
    }

    private CashLedgerEntryResponse toResponse(CashLedgerEntry entry) {
        var invoice = entry.getInvoice();
        return new CashLedgerEntryResponse(entry.getId(), entry.getPayment().getId(), invoice.getId(),
                invoice.getInvoiceNo(), invoice.getCustomerId(), invoice.getCustomerName(),
                entry.getEntryType(), entry.getAmount(), entry.getPaymentMethod(), entry.getReferenceNo(),
                entry.getCreatedAt(), entry.getCreatedBy(), entry.getNotes());
    }
}
