package com.richcomes.garage.history.service;

import com.richcomes.garage.vehicle.repository.VehicleRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production integration between:
 *
 * Member 02 - Vehicle and Customer Management
 * Member 06 - Service History and Reminders
 */
@Service
@Profile("!test")
@Transactional(readOnly = true)
public class VehicleCustomerResolverImpl
        implements VehicleCustomerResolver {

    private static final Logger log =
            LoggerFactory.getLogger(
                    VehicleCustomerResolverImpl.class
            );

    private final VehicleRepository vehicleRepository;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public VehicleCustomerResolverImpl(
            VehicleRepository vehicleRepository) {

        this.vehicleRepository =
                vehicleRepository;
    }

    // =====================================================
    // RESOLVE VEHICLE CUSTOMER
    // =====================================================

    @Override
    public Long resolveCustomerId(Long vehicleId) {

        validateVehicleId(vehicleId);

        return vehicleRepository.findById(vehicleId)

                .map(vehicle -> {

                    if (vehicle.getCustomer() == null) {

                        log.warn(
                                "Vehicle {} has no associated customer",
                                vehicleId
                        );

                        return null;
                    }

                    Long customerId =
                            vehicle.getCustomer().getId();

                    if (customerId == null ||
                            customerId <= 0) {

                        log.warn(
                                "Vehicle {} has an invalid customer ID",
                                vehicleId
                        );

                        return null;
                    }

                    return customerId;
                })

                .orElseGet(() -> {

                    log.debug(
                            "Customer could not be resolved for vehicle {}",
                            vehicleId
                    );

                    return null;
                });
    }

    // =====================================================
    // VEHICLE ID VALIDATION
    // =====================================================

    private void validateVehicleId(Long vehicleId) {

        if (vehicleId == null || vehicleId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid vehicle ID"
            );
        }
    }
}
