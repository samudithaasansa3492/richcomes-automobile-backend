package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceVehiclePricing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceVehiclePricingRepository
        extends JpaRepository<ServiceVehiclePricing, Long> {

    List<ServiceVehiclePricing> findByServiceItemId(
            Long serviceItemId
    );

    Optional<ServiceVehiclePricing>
    findByServiceItemIdAndVehicleType(
            Long serviceItemId,
            String vehicleType
    );

    Optional<ServiceVehiclePricing>
    findByServiceItemIdAndVehicleTypeAndIsActiveTrue(
            Long serviceItemId,
            String vehicleType
    );

    boolean existsByServiceItemIdAndVehicleType(
            Long serviceItemId,
            String vehicleType
    );

    boolean existsByServiceItemIdAndVehicleTypeAndIdNot(
            Long serviceItemId,
            String vehicleType,
            Long id
    );
}