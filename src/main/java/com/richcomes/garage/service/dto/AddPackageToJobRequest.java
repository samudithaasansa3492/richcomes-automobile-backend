package com.richcomes.garage.service.dto;

import java.util.ArrayList;
import java.util.List;

public class AddPackageToJobRequest {

    private Long serviceJobId;
    private Long servicePackageId;

    private List<Long> excludedServiceItemIds =
            new ArrayList<>();

    public AddPackageToJobRequest() {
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

    public List<Long> getExcludedServiceItemIds() {
        return excludedServiceItemIds;
    }

    public void setExcludedServiceItemIds(
            List<Long> excludedServiceItemIds) {
        this.excludedServiceItemIds = excludedServiceItemIds;
    }
}