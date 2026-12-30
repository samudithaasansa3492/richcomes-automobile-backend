package com.richcomes.garage.billing.entity;

import com.richcomes.garage.billing.enums.PaymentMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Append-only receipt entry created in the same transaction as its payment. */
@Entity
@Table(name = "cash_ledger_entries", schema = "garage")
public class CashLedgerEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false, unique = true)
    private Payment payment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @Column(name = "entry_type", nullable = false, length = 20)
    private String entryType = "RECEIPT";

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20)
    private PaymentMethod paymentMethod;

    @Column(name = "reference_no", length = 100)
    private String referenceNo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversal_of_entry_id")
    private CashLedgerEntry reversalOfEntry;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by", nullable = false, length = 150)
    private String createdBy;

    @Column(length = 500)
    private String notes;

    protected CashLedgerEntry() {}

    public CashLedgerEntry(Payment payment, String createdBy) {
        this.payment = payment;
        this.invoice = payment.getInvoice();
        this.amount = payment.getAmount();
        this.paymentMethod = payment.getPaymentMethod();
        this.referenceNo = payment.getReferenceNo();
        this.createdAt = payment.getPaymentDate();
        this.createdBy = createdBy;
        this.notes = payment.getNotes();
    }

    public Long getId() { return id; }
    public Payment getPayment() { return payment; }
    public Invoice getInvoice() { return invoice; }
    public String getEntryType() { return entryType; }
    public BigDecimal getAmount() { return amount; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public String getReferenceNo() { return referenceNo; }
    public CashLedgerEntry getReversalOfEntry() { return reversalOfEntry; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public String getCreatedBy() { return createdBy; }
    public String getNotes() { return notes; }
}
