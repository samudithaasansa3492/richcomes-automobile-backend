package com.richcomes.garage.history.service;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Simulated vehicle-to-customer resolver.
 * Available only when the test profile is active.
 */
@Service
@Profile("test")
public class LocalVehicleCustomerResolver
        implements VehicleCustomerResolver {

    @Override
    public Long resolveCustomerId(Long vehicleId) {

        if (vehicleId == null || vehicleId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid vehicle ID"
            );
        }

        // Simulated customer ID for testing only.
        return 1L;
    }
}