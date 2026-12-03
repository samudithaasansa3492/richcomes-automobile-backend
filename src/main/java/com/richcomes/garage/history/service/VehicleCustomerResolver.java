package com.richcomes.garage.history.service;

/**
 * Resolves the customer associated with a vehicle.
 *
 * Integration between:
 * Member 02 - Vehicle and Customer Management
 * Member 06 - Service History and Reminders
 */
public interface VehicleCustomerResolver {

    /**
     * Resolves the customer ID associated with a vehicle.
     *
     * @param vehicleId the vehicle identifier
     * @return the associated customer ID
     */
    Long resolveCustomerId(Long vehicleId);
}