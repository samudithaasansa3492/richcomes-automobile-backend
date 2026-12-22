package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.PaymentCreateRequest;
import com.richcomes.garage.billing.dto.PaymentResponse;
import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.entity.Payment;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.repository.PaymentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import com.richcomes.garage.billing.dto.PaymentSummaryResponse;

@Service
public class PaymentService {

    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.richcomes.garage.audit.service.AuditLogService auditLog;

    /**
     * Independent financial HTTP contract. Existing internal payment calculation
     * and locking rules remain intact. One database transaction owns the request
     * claim, payment, invoice status, ledger entry and audit.
     */
    @Transactional
    public PaymentResponse recordAuthenticatedPayment(Long invoiceId, PaymentCreateRequest request, String key) {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (!com.richcomes.garage.auth.security.BillingOwnerAuthorization.permits(authentication, "payment:create")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Owner payment permission required");
        }
        var principal = (com.richcomes.garage.auth.security.AccountPrincipal) authentication.getPrincipal();
        if (invoiceId == null || invoiceId <= 0 || request == null || request.getAmount() == null
                || request.getAmount().signum() <= 0 || request.getPaymentMethod() == null
                || key == null || !key.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid payment, invoice and UUID Idempotency-Key required");
        }
        key = java.util.UUID.fromString(key).toString();
        BigDecimal normalized = request.getAmount().stripTrailingZeros();
        if (normalized.scale() > 2 || (long) normalized.precision() - normalized.scale() > 17) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment amount exceeds supported precision");
        }
        request.setAmount(request.getAmount().setScale(2));
        String reference = request.getReferenceNo() == null ? null : request.getReferenceNo().strip().toUpperCase(java.util.Locale.ROOT);
        if (reference != null && reference.isBlank()) reference = null;
        String notes = request.getNotes() == null ? null : request.getNotes().strip();
        if (notes != null && notes.isBlank()) notes = null;
        if ((reference != null && reference.codePointCount(0, reference.length()) > 100)
                || (notes != null && notes.codePointCount(0, notes.length()) > 500)
                || (request.getPaymentMethod() != com.richcomes.garage.billing.enums.PaymentMethod.CASH && reference == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid external reference required for non-cash payments");
        }
        request.setReferenceNo(reference);
        request.setNotes(notes);
        String fingerprint = fingerprint(invoiceId.toString(), request.getAmount().toPlainString(),
                request.getPaymentMethod().name(), reference, notes);
        // Same invoice lock as the established payment implementation. This also
        // serializes the final payment retry and close-vs-pay boundary.
        invoiceRepository.findByIdForUpdate(invoiceId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
        int inserted = jdbc.update("""
                INSERT INTO garage.independent_payment_requests(request_key, actor_user_id, invoice_id, fingerprint)
                VALUES (?,?,?,?) ON CONFLICT (request_key) DO NOTHING
                """, key, principal.accountId(), invoiceId, fingerprint);
        if (inserted == 0) {
            var prior = jdbc.queryForMap("""
                    SELECT actor_user_id, invoice_id, fingerprint, payment_id
                    FROM garage.independent_payment_requests WHERE request_key=?
                    """, key);
            if (((Number) prior.get("actor_user_id")).longValue() != principal.accountId()
                    || ((Number) prior.get("invoice_id")).longValue() != invoiceId
                    || !fingerprint.equals(prior.get("fingerprint")) || prior.get("payment_id") == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency key belongs to a different payment request");
            }
            long id = ((Number) prior.get("payment_id")).longValue();
            return toResponse(paymentRepository.findById(id).orElseThrow(
                    () -> new IllegalStateException("Recorded payment request has no payment")));
        }

        try {
            PaymentResponse result = recordPayment(invoiceId, request);
            paymentRepository.flush();
            jdbc.update("""
                    INSERT INTO garage.cash_ledger_entries(payment_id,invoice_id,entry_type,amount,payment_method,created_by)
                    VALUES (?,?,'RECEIPT',?,?,?)
                    """, result.getId(), invoiceId, result.getAmount(), request.getPaymentMethod().name(), principal.accountId());
            if (jdbc.update("UPDATE garage.independent_payment_requests SET payment_id=? WHERE request_key=?",
                    result.getId(), key) != 1) throw new IllegalStateException("Payment request update failed");
            auditLog.logEvent(principal.accountId(), "CREATE", "PAYMENT", result.getId(), null,
                    "invoiceId=" + invoiceId + ",amount=" + result.getAmount().toPlainString(),
                    "Invoice payment recorded", null);
            return result;
        } catch (org.springframework.dao.DataIntegrityViolationException conflict) {
            // Never continue using an aborted PostgreSQL transaction.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment conflicts with an existing financial record", conflict);
        }
    }

    private String fingerprint(String... fields) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            for (String field : fields) {
                byte[] bytes = field == null ? new byte[0] : field.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(field == null ? -1 : bytes.length).array());
                digest.update(bytes);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public PaymentService(
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository
    ) {
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public PaymentResponse recordPayment(
            Long invoiceId,
            PaymentCreateRequest request
    ) {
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
                LocalDateTime.now(),
                amount,
                request.getPaymentMethod(),
                request.getReferenceNo(),
                request.getNotes()
        ));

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

    private PaymentResponse toResponse(Payment payment) {
        PaymentResponse response = new PaymentResponse();
        response.setId(payment.getId());
        response.setInvoiceId(payment.getInvoice().getId());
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
