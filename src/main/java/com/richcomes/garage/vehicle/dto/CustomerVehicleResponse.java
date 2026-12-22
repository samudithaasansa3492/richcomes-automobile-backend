package com.richcomes.garage.vehicle.dto;

import com.richcomes.garage.vehicle.enums.VehicleStatus;

public record CustomerVehicleResponse(
        Long id,
        String vehicleNumber,
        String vehicleType,
        String brand,
        String model,
        String colour,
        VehicleStatus status) {
}
