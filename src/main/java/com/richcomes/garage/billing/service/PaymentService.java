package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.PaymentCreateRequest;
import com.richcomes.garage.billing.dto.PaymentResponse;
import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.entity.Payment;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.repository.PaymentRepository;
import com.richcomes.garage.billing.repository.CashLedgerEntryRepository;
import com.richcomes.garage.billing.entity.CashLedgerEntry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.ArrayList;
import java.util.Locale;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import java.time.LocalDate;
import java.time.ZoneId;

import com.richcomes.garage.billing.dto.PaymentSummaryResponse;

@Service
public class PaymentService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Colombo");

    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final CashLedgerEntryRepository cashLedgerRepository;

    @Autowired
    public PaymentService(
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository,
            CashLedgerEntryRepository cashLedgerRepository
    ) {
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.cashLedgerRepository = cashLedgerRepository;
    }

    /** Compatibility constructor used by existing unit tests and integrations. */
    public PaymentService(InvoiceRepository invoiceRepository, PaymentRepository paymentRepository) {
        this(invoiceRepository, paymentRepository, null);
    }

    @Transactional
    public PaymentResponse recordPayment(
            Long invoiceId,
            PaymentCreateRequest request
    ) {
        return recordPayment(invoiceId, request, "SYSTEM");
    }

    @Transactional
    public PaymentResponse recordPayment(Long invoiceId, PaymentCreateRequest request, String recordedBy) {
        if (invoiceId == null || invoiceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invoice ID must be positive"
            );
        }
        if (request == null || request.getAmount() == null
                || request.getAmount().signum() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Payment amount must be greater than zero"
            );
        }
        BigDecimal amount = request.getAmount();
        BigDecimal normalizedAmount = amount.stripTrailingZeros();
        if (normalizedAmount.scale() > 2
                || (long) normalizedAmount.precision() - normalizedAmount.scale() > 17) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Payment amount must fit 17 whole digits and 2 decimal places"
            );
        }
        if (request.getPaymentMethod() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Payment method is required"
            );
        }

        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Invoice not found"
                ));

        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cancelled invoices cannot receive payments"
            );
        }
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only issued invoices can receive payments"
            );
        }

        if (request.getReferenceNo() != null
                && !request.getReferenceNo().isBlank()
                && paymentRepository.existsByInvoice_IdAndReferenceNo(
                invoiceId,
                request.getReferenceNo()
        )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A payment with this reference already exists"
            );
        }

        BigDecimal paid = paymentRepository.sumAmountByInvoiceId(invoiceId);
        if (paid == null) {
            paid = BigDecimal.ZERO;
        }

        BigDecimal outstanding = invoice.getTotalAmount().subtract(paid);
        if (amount.compareTo(outstanding) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment exceeds the outstanding invoice balance"
            );
        }

        Payment payment = paymentRepository.save(new Payment(
                invoice,
                LocalDateTime.now(BUSINESS_ZONE),
                amount,
                request.getPaymentMethod(),
                request.getReferenceNo(),
                request.getNotes()
        ));

        if (cashLedgerRepository != null) {
            if (recordedBy == null || recordedBy.isBlank()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated cashier is required");
            }
            cashLedgerRepository.save(new CashLedgerEntry(payment, recordedBy));
        }

        if (amount.compareTo(outstanding) == 0) {
            invoice.markPaid();
        }

        return toResponse(payment);
    }

    // Job Card closure must hold the parent Job Card write lock before calling this method.
    // The invoice lock below then follows the shared Job Card -> Invoice lock order.
    @Transactional
    public boolean hasFullyPaidInvoiceForJob(Long serviceJobId) {
        if (serviceJobId == null || serviceJobId <= 0
                || serviceJobId > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Service job ID must be a positive 32-bit integer");
        }

        List<Object[]> associations = invoiceRepository.findJobAssociations(
                serviceJobId.intValue());
        if (associations.size() != 1 || associations.get(0)[0] == null
                || associations.get(0)[1] == null) {
            return false;
        }

        Long customerId = ((Number) associations.get(0)[0]).longValue();
        Long vehicleId = ((Number) associations.get(0)[1]).longValue();

        List<Invoice> active = invoiceRepository.findActiveByJobForUpdate(
                serviceJobId.intValue(), InvoiceStatus.CANCELLED);
        if (active.size() != 1) {
            return false;
        }

        Invoice invoice = active.get(0);
        BigDecimal total = invoice.getTotalAmount();
        if (!Objects.equals(invoice.getServiceJobId(), serviceJobId.intValue())
                || !Objects.equals(invoice.getCustomerId(), customerId)
                || !Objects.equals(invoice.getVehicleId(), vehicleId)
                || invoice.getStatus() != InvoiceStatus.PAID
                || invoice.getInvoiceNo() == null || invoice.getInvoiceNo().isBlank()
                || total == null || total.signum() <= 0) {
            return false;
        }

        BigDecimal paid = paymentRepository.sumAmountByInvoiceId(invoice.getId());
        return paid != null && paid.compareTo(total) == 0;
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getPayments(Long invoiceId) {
        if (invoiceId == null || invoiceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invoice ID must be positive"
            );
        }
        if (!invoiceRepository.existsById(invoiceId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Invoice not found"
            );
        }
        return paymentRepository.findByInvoice_IdOrderByPaymentDateAscIdAsc(
                        invoiceId
                ).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<PaymentResponse> searchPayments(String search, Long customerId, Long invoiceId,
            LocalDate from, LocalDate to, int page, int size) {
        validateSearch(customerId, invoiceId, from, to, page, size);
        Specification<com.richcomes.garage.billing.entity.Payment> spec = (root, query, cb) -> {
            var filters = new ArrayList<Predicate>();
            var invoice = root.join("invoice");
            if (customerId != null) filters.add(cb.equal(invoice.get("customerId"), customerId));
            if (invoiceId != null) filters.add(cb.equal(invoice.get("id"), invoiceId));
            if (from != null) filters.add(cb.greaterThanOrEqualTo(root.get("paymentDate"), from.atStartOfDay()));
            if (to != null) filters.add(cb.lessThan(root.get("paymentDate"), to.plusDays(1).atStartOfDay()));
            if (search != null && !search.isBlank()) {
                String term = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                filters.add(cb.or(
                        cb.like(cb.lower(invoice.get("invoiceNo")), term),
                        cb.like(cb.lower(invoice.get("customerName")), term),
                        cb.like(cb.lower(root.get("referenceNo")), term)));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
        return paymentRepository.findAll(spec, PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "paymentDate").and(Sort.by(Sort.Direction.DESC, "id"))))
                .map(this::toResponseWithBalance);
    }

    @Transactional(readOnly = true)
    public Page<com.richcomes.garage.billing.dto.SettlementInvoiceResponse> searchOutstandingInvoices(
            String search, Long customerId, LocalDate from, LocalDate to, int page, int size) {
        validateSearch(customerId, null, from, to, page, size);
        Specification<Invoice> spec = (root, query, cb) -> {
            var filters = new ArrayList<Predicate>();
            filters.add(cb.equal(root.get("status"), InvoiceStatus.ISSUED));
            if (customerId != null) filters.add(cb.equal(root.get("customerId"), customerId));
            if (from != null) filters.add(cb.greaterThanOrEqualTo(root.get("invoiceDate"), from.atStartOfDay()));
            if (to != null) filters.add(cb.lessThan(root.get("invoiceDate"), to.plusDays(1).atStartOfDay()));
            if (search != null && !search.isBlank()) {
                String term = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                filters.add(cb.or(cb.like(cb.lower(root.get("invoiceNo")), term),
                        cb.like(cb.lower(root.get("customerName")), term)));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
        return invoiceRepository.findAll(spec, PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "invoiceDate").and(Sort.by(Sort.Direction.DESC, "id"))))
                .map(invoice -> {
                    BigDecimal paid = paymentRepository.sumAmountByInvoiceId(invoice.getId());
                    if (paid == null) paid = BigDecimal.ZERO;
                    return new com.richcomes.garage.billing.dto.SettlementInvoiceResponse(
                            invoice.getId(), invoice.getInvoiceNo(), invoice.getInvoiceType(),
                            invoice.getCustomerId(), invoice.getCustomerName(), invoice.getInvoiceDate(),
                            invoice.getTotalAmount(), paid, invoice.getTotalAmount().subtract(paid));
                });
    }

    private void validateSearch(Long customerId, Long invoiceId, LocalDate from,
            LocalDate to, int page, int size) {
        if ((customerId != null && customerId <= 0) || (invoiceId != null && invoiceId <= 0)
                || page < 0 || size < 1 || size > 100 || (from != null && to != null && from.isAfter(to))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment search filters");
        }
    }

    private PaymentResponse toResponseWithBalance(Payment payment) {
        PaymentResponse response = toResponse(payment);
        BigDecimal paidThrough = paymentRepository.sumPaymentsThrough(payment.getInvoice().getId(),
                payment.getPaymentDate(), payment.getId());
        response.setBalanceAfterPayment(payment.getInvoice().getTotalAmount().subtract(paidThrough));
        return response;
    }

    private PaymentResponse toResponse(Payment payment) {
        PaymentResponse response = new PaymentResponse();
        response.setId(payment.getId());
        response.setInvoiceId(payment.getInvoice().getId());
        response.setInvoiceNo(payment.getInvoice().getInvoiceNo());
        response.setCustomerId(payment.getInvoice().getCustomerId());
        response.setCustomerName(payment.getInvoice().getCustomerName());
        response.setPaymentDate(payment.getPaymentDate());
        response.setAmount(payment.getAmount());
        response.setPaymentMethod(payment.getPaymentMethod());
        response.setReferenceNo(payment.getReferenceNo());
        response.setNotes(payment.getNotes());
        return response;
    }

    @Transactional
    public PaymentSummaryResponse getPaymentSummary(Long invoiceId) {
        if (invoiceId == null || invoiceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invoice ID must be positive"
            );
        }

        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Invoice not found"
                ));

        BigDecimal paidAmount =
                paymentRepository.sumAmountByInvoiceId(invoiceId);

        if (paidAmount == null) {
            paidAmount = BigDecimal.ZERO;
        }

        BigDecimal outstandingBalance =
                invoice.getTotalAmount().subtract(paidAmount);

        PaymentSummaryResponse response =
                new PaymentSummaryResponse();

        response.setInvoiceId(invoice.getId());
        response.setInvoiceTotal(invoice.getTotalAmount());
        response.setPaidAmount(paidAmount);
        response.setOutstandingBalance(outstandingBalance);
        response.setInvoiceStatus(invoice.getStatus());

        return response;
    }
}
