
package com.richcomes.garage.inventory.stockitem.dto.responce;

import java.math.BigDecimal;

public class StockItemResponse {

    private Long id;
    private String itemCode;
    private String itemName;
    private String barcode;
    private String description;

    private Long categoryId;
    private String categoryName;

    private String imageUrl;

    // Measurement unit: PCS, L, ML
    private String unit;

    // Decimal stock quantity support
    private BigDecimal currentQuantity;

    // Decimal reorder level support
    private BigDecimal reorderLevel;

    private BigDecimal unitCost;
    private BigDecimal sellingPrice;

    private boolean active;
    private boolean lowStock;

    public StockItemResponse() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getItemCode() {
        return itemCode;
    }

    public void setItemCode(String itemCode) {
        this.itemCode = itemCode;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public String getBarcode() {
        return barcode;
    }

    public void setBarcode(String barcode) {
        this.barcode = barcode;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public BigDecimal getCurrentQuantity() {
        return currentQuantity;
    }

    public void setCurrentQuantity(BigDecimal currentQuantity) {
        this.currentQuantity = currentQuantity;
    }

    public BigDecimal getReorderLevel() {
        return reorderLevel;
    }

    public void setReorderLevel(BigDecimal reorderLevel) {
        this.reorderLevel = reorderLevel;
    }

    // Purchase costs are returned by the ticket-protected GRN endpoint.
    @com.fasterxml.jackson.annotation.JsonIgnore
    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public void setUnitCost(BigDecimal unitCost) {
        this.unitCost = unitCost;
    }

    public BigDecimal getSellingPrice() {
        return sellingPrice;
    }

    public void setSellingPrice(BigDecimal sellingPrice) {
        this.sellingPrice = sellingPrice;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isLowStock() {
        return lowStock;
    }

    public void setLowStock(boolean lowStock) {
        this.lowStock = lowStock;
    }

    private String binLocation;

    public String getBinLocation() { return binLocation; }
    public void setBinLocation(String value) { this.binLocation = value; }

    private String vehicleType;

    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String value) { this.vehicleType = value; }

    private java.util.Set<Long> supplierIds;

    public java.util.Set<Long> getSupplierIds() { return supplierIds; }
    public void setSupplierIds(java.util.Set<Long> value) { this.supplierIds = value; }

    private java.util.Set<String> vehicleModels;

    public java.util.Set<String> getVehicleModels() { return vehicleModels; }
    public void setVehicleModels(java.util.Set<String> value) { this.vehicleModels = value; }
}
