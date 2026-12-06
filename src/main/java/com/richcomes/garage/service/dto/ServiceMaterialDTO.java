package com.richcomes.garage.service.dto;

import com.richcomes.garage.service.entity.ServiceMaterial.BillingType;

import java.math.BigDecimal;

public class ServiceMaterialDTO {

    private Long id;
    private Long serviceItemId;
    private String serviceName;
    private Long stockItemId;
    private String stockItemName;
    private String unit;
    private BigDecimal requiredQuantity;
    private BillingType billingType;

    public ServiceMaterialDTO() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getServiceItemId() {
        return serviceItemId;
    }

    public void setServiceItemId(Long serviceItemId) {
        this.serviceItemId = serviceItemId;
    }

    public String getServiceName() {
        return serviceName;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }

    public Long getStockItemId() {
        return stockItemId;
    }

    public void setStockItemId(Long stockItemId) {
        this.stockItemId = stockItemId;
    }

    public String getStockItemName() {
        return stockItemName;
    }

    public void setStockItemName(String stockItemName) {
        this.stockItemName = stockItemName;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public BigDecimal getRequiredQuantity() {
        return requiredQuantity;
    }

    public void setRequiredQuantity(
            BigDecimal requiredQuantity) {
        this.requiredQuantity = requiredQuantity;
    }

    public BillingType getBillingType() {
        return billingType;
    }

    public void setBillingType(BillingType billingType) {
        this.billingType = billingType;
    }
}