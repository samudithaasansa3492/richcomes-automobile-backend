package com.richcomes.garage.service.dto;

import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import java.math.BigDecimal;

public class ServiceItemDTO {

    private Long id;
    private String serviceCode;
    private Long categoryId;
    private String categoryName;
    private String name;
    private String description;
    private PricingType pricingType;
    private BigDecimal fixedPrice;
    private Double standardLabourHours;
    private BigDecimal defaultLabourRate;
    private Boolean isActive;

    public ServiceItemDTO() {
    }

    // Getters and Setters

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getServiceCode() {
        return serviceCode;
    }

    public void setServiceCode(String serviceCode) {
        this.serviceCode = serviceCode;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public PricingType getPricingType() {
        return pricingType;
    }

    public void setPricingType(PricingType pricingType) {
        this.pricingType = pricingType;
    }

    public BigDecimal getFixedPrice() {
        return fixedPrice;
    }

    public void setFixedPrice(BigDecimal fixedPrice) {
        this.fixedPrice = fixedPrice;
    }

    public Double getStandardLabourHours() {
        return standardLabourHours;
    }

    public void setStandardLabourHours(Double standardLabourHours) {
        this.standardLabourHours = standardLabourHours;
    }

    public BigDecimal getDefaultLabourRate() {
        return defaultLabourRate;
    }

    public void setDefaultLabourRate(BigDecimal defaultLabourRate) {
        this.defaultLabourRate = defaultLabourRate;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean isActive) {
        this.isActive = isActive;
    }
}