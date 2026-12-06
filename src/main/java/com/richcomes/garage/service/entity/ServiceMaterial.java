package com.richcomes.garage.service.entity;

import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(
        name = "service_materials",
        schema = "garage",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_service_material",
                        columnNames = {
                                "service_item_id",
                                "stock_item_id"
                        }
                )
        }
)
public class ServiceMaterial {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_item_id", nullable = false)
    private ServiceItem serviceItem;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_item_id", nullable = false)
    private StockItem stockItem;

    @Column(
            name = "required_quantity",
            nullable = false,
            precision = 14,
            scale = 3
    )
    private BigDecimal requiredQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_type", nullable = false, length = 30)
    private BillingType billingType;

    public enum BillingType {
        INCLUDED,
        SEPARATE
    }

    public ServiceMaterial() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public ServiceItem getServiceItem() {
        return serviceItem;
    }

    public void setServiceItem(ServiceItem serviceItem) {
        this.serviceItem = serviceItem;
    }

    public StockItem getStockItem() {
        return stockItem;
    }

    public void setStockItem(StockItem stockItem) {
        this.stockItem = stockItem;
    }

    public BigDecimal getRequiredQuantity() {
        return requiredQuantity;
    }

    public void setRequiredQuantity(BigDecimal requiredQuantity) {
        this.requiredQuantity = requiredQuantity;
    }

    public BillingType getBillingType() {
        return billingType;
    }

    public void setBillingType(BillingType billingType) {
        this.billingType = billingType;
    }
}