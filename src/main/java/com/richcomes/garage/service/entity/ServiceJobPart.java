package com.richcomes.garage.service.entity;

import com.richcomes.garage.inventory.store.entity.StoreLocation;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "service_job_parts", schema = "garage")
public class ServiceJobPart {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_job_id", nullable = false)
    private ServiceJob serviceJob;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    // Store from which this part was issued.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_location_id")
    private StoreLocation storeLocation;

    // Keep Double for compatibility with Member 3's code.
    private Double quantity;

    // Nullable for legacy rows; never invent historical descriptions.
    @Column(name = "part_description_snapshot", length = 255, updatable = false)
    private String partDescriptionSnapshot;

    @Column(name = "unit_price", updatable = false)
    private BigDecimal unitPrice;

    @Column(name = "total_amount", updatable = false)
    private BigDecimal totalAmount;

    public ServiceJobPart() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public ServiceJob getServiceJob() {
        return serviceJob;
    }

    public void setServiceJob(ServiceJob serviceJob) {
        this.serviceJob = serviceJob;
    }

    public Long getPartId() {
        return partId;
    }

    public void setPartId(Long partId) {
        this.partId = partId;
    }

    public StoreLocation getStoreLocation() {
        return storeLocation;
    }

    public void setStoreLocation(StoreLocation storeLocation) {
        this.storeLocation = storeLocation;
    }

    public Double getQuantity() {
        return quantity;
    }

    public void setQuantity(Double quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(BigDecimal unitPrice) {
        this.unitPrice = unitPrice;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }
    public String getPartDescriptionSnapshot() {
        return partDescriptionSnapshot;
    }

    public void setPartDescriptionSnapshot(String partDescriptionSnapshot) {
        this.partDescriptionSnapshot = partDescriptionSnapshot;
    }
}
