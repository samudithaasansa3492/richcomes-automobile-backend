package com.richcomes.garage.vehicle.controller;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.vehicle.dto.VehicleResponse;
import com.richcomes.garage.vehicle.service.VehicleService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/customer/vehicles")
public class CustomerVehicleController {
    private final VehicleService vehicles;

    public CustomerVehicleController(VehicleService vehicles) {
        this.vehicles = vehicles;
    }

    @GetMapping
    public List<VehicleResponse> list(@AuthenticationPrincipal AccountPrincipal principal) {
        return vehicles.getOwnVehicles(principal);
    }

    @GetMapping("/{id}")
    public VehicleResponse get(@PathVariable Long id, @AuthenticationPrincipal AccountPrincipal principal) {
        return vehicles.getOwnVehicle(id, principal);
    }
}
