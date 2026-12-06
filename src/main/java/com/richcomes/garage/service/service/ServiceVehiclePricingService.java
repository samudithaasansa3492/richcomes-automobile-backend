package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;

import java.util.List;

public interface ServiceVehiclePricingService {

    ServiceVehiclePricingDTO createPricing(
            ServiceVehiclePricingDTO pricingDTO
    );

    List<ServiceVehiclePricingDTO> getPricingByServiceItemId(
            Long serviceItemId
    );

    ServiceVehiclePricingDTO getPricingById(Long id);

    ServiceVehiclePricingDTO updatePricing(
            Long id,
            ServiceVehiclePricingDTO pricingDTO
    );

    void deactivatePricing(Long id);

    ServiceVehiclePricingDTO resolvePricing(
            Long serviceItemId,
            String vehicleType
    );
}