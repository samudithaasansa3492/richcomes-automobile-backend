package com.richcomes.garage.vehicle.dto;

import com.richcomes.garage.vehicle.enums.VehicleStatus;

public record VehicleSearchResponse(Long id, String vehicleNumber, VehicleStatus status,
                                    Long customerId, String customerName) {
    public enum Context {
        MANAGEMENT,
        SUGGESTIONS
    }
}
