
package com.richcomes.garage.inventory.grn.entity;

import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "grn_items", schema = "garage")
public class GRNItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grn_id", nullable = false)
    private GRN grn;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_item_id", nullable = false)
    private StockItem stockItem;

    @Column(
            name = "received_quantity",
            nullable = false,
            precision = 14,
            scale = 3
    )
    private BigDecimal receivedQuantity;

    @Column(
            name = "unit_cost",
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal unitCost;

    // One GRN item can be allocated to multiple stores.
    @OneToMany(
            mappedBy = "grnItem",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<GRNItemAllocation> allocations =
            new ArrayList<>();

    public GRNItem() {
    }

    public void addAllocation(GRNItemAllocation allocation) {

        if (allocation == null) {
            throw new IllegalArgumentException(
                    "GRN allocation cannot be null"
            );
        }

        allocations.add(allocation);
        allocation.setGrnItem(this);
    }

    public Long getId() {
        return id;
    }

    public GRN getGrn() {
        return grn;
    }

    public void setGrn(GRN grn) {
        this.grn = grn;
    }

    public StockItem getStockItem() {
        return stockItem;
    }

    public void setStockItem(StockItem stockItem) {
        this.stockItem = stockItem;
    }

    public BigDecimal getReceivedQuantity() {
        return receivedQuantity;
    }

    public void setReceivedQuantity(BigDecimal receivedQuantity) {
        this.receivedQuantity = receivedQuantity;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public void setUnitCost(BigDecimal unitCost) {
        this.unitCost = unitCost;
    }

    public List<GRNItemAllocation> getAllocations() {
        return allocations;
    }

    private java.math.BigDecimal packSize;
    public java.math.BigDecimal getPackSize() { return packSize; }
    public void setPackSize(java.math.BigDecimal value) { this.packSize = value; }

    private Integer packCount;
    public Integer getPackCount() { return packCount; }
    public void setPackCount(Integer value) { this.packCount = value; }

    private java.math.BigDecimal inputCost;
    public java.math.BigDecimal getInputCost() { return inputCost; }
    public void setInputCost(java.math.BigDecimal value) { this.inputCost = value; }

    private java.math.BigDecimal previousCost;
    public java.math.BigDecimal getPreviousCost() { return previousCost; }
    public void setPreviousCost(java.math.BigDecimal value) { this.previousCost = value; }

    private String receiptUnit;
    public String getReceiptUnit() { return receiptUnit; }
    public void setReceiptUnit(String value) { this.receiptUnit = value; }
}
