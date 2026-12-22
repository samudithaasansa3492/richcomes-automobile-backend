
package com.richcomes.garage.inventory.stockitem.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public class StockItemRequest {

    @NotBlank(message = "Item code is required")
    @Size(max = 50)
    private String itemCode;

    @NotBlank(message = "Item name is required")
    @Size(max = 150)
    private String itemName;

    @Size(max = 100)
    private String barcode;

    @Size(max = 500)
    private String description;

    @NotNull(message = "Category is required")
    private Long categoryId;

    @Size(max = 500)
    private String imageUrl;

    // Measurement unit: PCS, L, ML
    // Defaults to PCS for existing clients.
    @NotNull(message = "Unit is required")
    @Pattern(
            regexp = "PCS|L|ML",
            message = "Unit must be PCS, L or ML"
    )
    private String unit = "PCS";

    // Decimal reorder level support
    @NotNull(message = "Reorder level is required")
    @DecimalMin(
            value = "0.000",
            message = "Reorder level cannot be negative"
    )
    @Digits(
            integer = 11,
            fraction = 3,
            message = "Reorder level supports up to 3 decimal places"
    )
    private BigDecimal reorderLevel;

    @NotNull(message = "Unit cost is required")
    @DecimalMin(value = "0.00")
    @Digits(integer = 10, fraction = 2)
    private BigDecimal unitCost;

    @NotNull(message = "Selling price is required")
    @DecimalMin(value = "0.00")
    @Digits(integer = 10, fraction = 2)
    private BigDecimal sellingPrice;

    public StockItemRequest() {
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

    public BigDecimal getReorderLevel() {
        return reorderLevel;
    }

    public void setReorderLevel(BigDecimal reorderLevel) {
        this.reorderLevel = reorderLevel;
    }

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

    @jakarta.validation.constraints.Size(max=100)
    private String binLocation;
    public String getBinLocation() { return binLocation; }
    public void setBinLocation(String value) { binLocation=value; }
    @jakarta.validation.constraints.Size(max=100)
    private String vehicleType;
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String value) { vehicleType=value; }
    @jakarta.validation.constraints.Size(max=4096)
    private String vehicleModels;
    public String getVehicleModels() { return vehicleModels; }
    public void setVehicleModels(String value) { vehicleModels=value; }
    @jakarta.validation.constraints.Size(max=4096)
    private String supplierIds;
    public String getSupplierIds() { return supplierIds; }
    public void setSupplierIds(String value) { supplierIds=value; }

}
