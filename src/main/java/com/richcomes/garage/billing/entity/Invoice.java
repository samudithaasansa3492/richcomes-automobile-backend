package com.richcomes.garage.billing.entity;

import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.enums.InvoiceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "sales_invoices", schema = "garage")
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "service_job_id")
    private Integer serviceJobId;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_type", nullable = false, length = 10)
    private InvoiceType invoiceType = InvoiceType.NORMAL;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "vehicle_id")
    private Long vehicleId;

    @Column(name = "customer_name", length = 150)
    private String customerName;
    @Column(name = "customer_type", length = 20)
    private String customerType;
    @Column(name = "customer_address", length = 255)
    private String customerAddress;
    @Column(name = "customer_mobile", length = 10)
    private String customerMobile;
    @Column(name = "customer_city", length = 100)
    private String customerCity;
    @Column(name = "vehicle_number", length = 8)
    private String vehicleNumber;
    @Column(name = "vehicle_model", length = 80)
    private String vehicleModel;
    @Column(name = "engine_number", length = 80)
    private String engineNumber;
    @Column(name = "chassis_number", length = 80)
    private String chassisNumber;

    @Column(name = "invoice_no", length = 50, unique = true)
    private String invoiceNo;

    @Column(name = "invoice_date", nullable = false)
    private LocalDateTime invoiceDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvoiceStatus status = InvoiceStatus.DRAFT;

    @Column(nullable = false)
    private BigDecimal subtotal;

    @Column(name = "discount_amount", nullable = false)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false)
    private BigDecimal totalAmount;

    @Column(name = "vat_rate", nullable = false, precision = 6, scale = 4)
    private BigDecimal vatRate = BigDecimal.ZERO;

    @Column(name = "vat_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal vatAmount = BigDecimal.ZERO;

    protected Invoice() {
        // Required by JPA.
    }

    public Invoice(
            Integer serviceJobId,
            Long customerId,
            Long vehicleId,
            LocalDateTime invoiceDate,
            BigDecimal subtotal
    ) {
        this.serviceJobId = serviceJobId;
        this.customerId = customerId;
        this.vehicleId = vehicleId;
        this.invoiceDate = invoiceDate;
        this.subtotal = subtotal;
        this.totalAmount = subtotal;
    }

    public Invoice(
            Integer serviceJobId,
            InvoiceType invoiceType,
            Long customerId,
            Long vehicleId,
            LocalDateTime invoiceDate,
            BigDecimal subtotal,
            BigDecimal discountAmount,
            BigDecimal vatRate,
            BigDecimal vatAmount,
            BigDecimal totalAmount
    ) {
        this.serviceJobId = serviceJobId;
        this.invoiceType = invoiceType == null ? InvoiceType.NORMAL : invoiceType;
        this.customerId = customerId;
        this.vehicleId = vehicleId;
        this.invoiceDate = invoiceDate;
        this.subtotal = subtotal;
        this.discountAmount = discountAmount;
        this.vatRate = vatRate;
        this.vatAmount = vatAmount;
        this.totalAmount = totalAmount;
    }

    public Invoice(
            Integer serviceJobId, InvoiceType invoiceType, Long customerId, Long vehicleId,
            LocalDateTime invoiceDate, BigDecimal subtotal, BigDecimal discountAmount,
            BigDecimal vatRate, BigDecimal vatAmount, BigDecimal totalAmount,
            String customerName, String customerType, String customerAddress,
            String customerMobile, String customerCity, String vehicleNumber,
            String vehicleModel, String engineNumber, String chassisNumber
    ) {
        this(serviceJobId, invoiceType, customerId, vehicleId, invoiceDate, subtotal,
                discountAmount, vatRate, vatAmount, totalAmount);
        this.customerName = customerName;
        this.customerType = customerType;
        this.customerAddress = customerAddress;
        this.customerMobile = customerMobile;
        this.customerCity = customerCity;
        this.vehicleNumber = vehicleNumber;
        this.vehicleModel = vehicleModel;
        this.engineNumber = engineNumber;
        this.chassisNumber = chassisNumber;
    }

    public Long getId() {
        return id;
    }

    public Integer getServiceJobId() {
        return serviceJobId;
    }

    public InvoiceType getInvoiceType() { return invoiceType; }

    public Long getCustomerId() {
        return customerId;
    }

    public Long getVehicleId() {
        return vehicleId;
    }

    public String getCustomerName() { return customerName; }
    public String getCustomerType() { return customerType; }
    public String getCustomerAddress() { return customerAddress; }
    public String getCustomerMobile() { return customerMobile; }
    public String getCustomerCity() { return customerCity; }
    public String getVehicleNumber() { return vehicleNumber; }
    public String getVehicleModel() { return vehicleModel; }
    public String getEngineNumber() { return engineNumber; }
    public String getChassisNumber() { return chassisNumber; }

    public String getInvoiceNo() {
        return invoiceNo;
    }

    public LocalDateTime getInvoiceDate() {
        return invoiceDate;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public void markPaid() {
        if (status != InvoiceStatus.ISSUED) {
            throw new IllegalStateException(
                    "Only issued invoices can be marked as paid"
            );
        }
        status = InvoiceStatus.PAID;
    }

    public void issue(String allocatedNumber) {
        if (status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException(
                    "Only draft invoices can be issued"
            );
        }

        if (invoiceNo == null || invoiceNo.isBlank()) {
            if (allocatedNumber == null || allocatedNumber.isBlank()) {
                throw new IllegalStateException("An invoice number is required for issuance");
            }
            invoiceNo = allocatedNumber;
        }
        status = InvoiceStatus.ISSUED;
    }

    public void cancel() {
        if (status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException(
                    "Only draft invoices can be cancelled"
            );
        }

        status = InvoiceStatus.CANCELLED;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public BigDecimal getVatRate() { return vatRate; }
    public BigDecimal getVatAmount() { return vatAmount; }

    public void reviseBillingDetails(InvoiceType type, Long customerId, Long vehicleId,
            LocalDateTime invoiceDate, BigDecimal subtotal, BigDecimal discountAmount,
            BigDecimal vatRate, BigDecimal vatAmount, BigDecimal totalAmount,
            String customerName, String customerType, String customerAddress,
            String customerMobile, String customerCity, String vehicleNumber,
            String vehicleModel, String engineNumber, String chassisNumber) {
        if (status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException("Only draft invoices can be edited");
        }
        this.invoiceType = type;
        this.customerId = customerId;
        this.vehicleId = vehicleId;
        this.invoiceDate = invoiceDate;
        this.subtotal = subtotal;
        this.discountAmount = discountAmount;
        this.vatRate = vatRate;
        this.vatAmount = vatAmount;
        this.totalAmount = totalAmount;
        this.customerName = customerName;
        this.customerType = customerType;
        this.customerAddress = customerAddress;
        this.customerMobile = customerMobile;
        this.customerCity = customerCity;
        this.vehicleNumber = vehicleNumber;
        this.vehicleModel = vehicleModel;
        this.engineNumber = engineNumber;
        this.chassisNumber = chassisNumber;
    }
}
