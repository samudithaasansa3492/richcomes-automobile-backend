
package com.richcomes.garage.inventory.grn.entity;

import com.richcomes.garage.inventory.grn.enums.GRNStatus;
import com.richcomes.garage.inventory.supplier.entity.Supplier;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "grns", schema = "garage")
public class GRN {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "grn_number", nullable = false, unique = true, length = 50)
    private String grnNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GRNStatus status = GRNStatus.DRAFT;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @Column(length = 500)
    private String notes;

    @OneToMany(
            mappedBy = "grn",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<GRNItem> items = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public GRN() {
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public void addItem(GRNItem item) {
        items.add(item);
        item.setGrn(this);
    }

    public Long getId() {
        return id;
    }

    public String getGrnNumber() {
        return grnNumber;
    }

    public void setGrnNumber(String grnNumber) {
        this.grnNumber = grnNumber;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public void setSupplier(Supplier supplier) {
        this.supplier = supplier;
    }

    public GRNStatus getStatus() {
        return status;
    }

    public void setStatus(GRNStatus status) {
        this.status = status;
    }

    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(LocalDateTime receivedAt) {
        this.receivedAt = receivedAt;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public List<GRNItem> getItems() {
        return items;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    private String invoiceNumber;
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String value) { this.invoiceNumber = value; }

    private java.time.LocalDate purchaseDate;
    public java.time.LocalDate getPurchaseDate() { return purchaseDate; }
    public void setPurchaseDate(java.time.LocalDate value) { this.purchaseDate = value; }

    private String recordedBy;
    public String getRecordedBy() { return recordedBy; }
    public void setRecordedBy(String value) { this.recordedBy = value; }

    private String reversalReason;
    public String getReversalReason() { return reversalReason; }
    public void setReversalReason(String value) { this.reversalReason = value; }

    private java.time.LocalDate reversalDate;
    public java.time.LocalDate getReversalDate() { return reversalDate; }
    public void setReversalDate(java.time.LocalDate value) { this.reversalDate = value; }

    private Long reversedBy;
    public Long getReversedBy() { return reversedBy; }
    public void setReversedBy(Long value) { this.reversedBy = value; }
}
