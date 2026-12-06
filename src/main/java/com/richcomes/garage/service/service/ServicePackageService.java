package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServicePackageDTO;

import java.util.List;

public interface ServicePackageService {

    ServicePackageDTO createPackage(
            ServicePackageDTO packageDTO
    );

    List<ServicePackageDTO> getAllPackages();

    List<ServicePackageDTO> getActivePackages();

    ServicePackageDTO getPackageById(Long id);

    ServicePackageDTO getPackageByCode(String packageCode);

    ServicePackageDTO updatePackage(
            Long id,
            ServicePackageDTO packageDTO
    );

    void deactivatePackage(Long id);

    ServicePackageDTO customizePackage(
            Long packageId,
            List<Long> excludedServiceItemIds
    );
}