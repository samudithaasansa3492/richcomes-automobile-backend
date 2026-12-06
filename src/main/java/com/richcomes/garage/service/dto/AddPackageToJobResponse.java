package com.richcomes.garage.service.dto;

import java.math.BigDecimal;
import java.util.List;

public class AddPackageToJobResponse {

    private Long serviceJobId;
    private Long servicePackageId;
    private String packageCode;
    private String packageName;
    private Integer addedItemCount;
    private BigDecimal totalAmount;
    private List<ServiceJobItemDTO> jobItems;

    public AddPackageToJobResponse() {
    }

    public Long getServiceJobId() {
        return serviceJobId;
    }

    public void setServiceJobId(Long serviceJobId) {
        this.serviceJobId = serviceJobId;
    }

    public Long getServicePackageId() {
        return servicePackageId;
    }

    public void setServicePackageId(Long servicePackageId) {
        this.servicePackageId = servicePackageId;
    }

    public String getPackageCode() {
        return packageCode;
    }

    public void setPackageCode(String packageCode) {
        this.packageCode = packageCode;
    }

    public String getPackageName() {
        return packageName;
    }

    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    public Integer getAddedItemCount() {
        return addedItemCount;
    }

    public void setAddedItemCount(Integer addedItemCount) {
        this.addedItemCount = addedItemCount;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public List<ServiceJobItemDTO> getJobItems() {
        return jobItems;
    }

    public void setJobItems(List<ServiceJobItemDTO> jobItems) {
        this.jobItems = jobItems;
    }
}