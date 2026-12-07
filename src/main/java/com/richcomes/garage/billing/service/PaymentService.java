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

    @Transactional(readOnly = true)
    public PaymentSummaryResponse getPaymentSummary(Long invoiceId) {
        if (invoiceId == null || invoiceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invoice ID must be positive"
            );
        }

        Invoice invoice = invoiceRepository.findById(invoiceId)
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
