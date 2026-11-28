package com.richcomes.garage.vehicle.controller;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.vehicle.dto.CustomerVehicleResponse;
import com.richcomes.garage.vehicle.service.CustomerVehicleService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class CustomerVehicleController {
    private final CustomerVehicleService service;

    public CustomerVehicleController(CustomerVehicleService service) {
        this.service = service;
    }

    @GetMapping("/api/customer/vehicles")
    public ResponseEntity<List<CustomerVehicleResponse>> listVehicles(
            @AuthenticationPrincipal AccountPrincipal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.listVehicles(principal));
    }

    @GetMapping("/api/customer/vehicles/{id}")
    public ResponseEntity<CustomerVehicleResponse> getVehicle(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getVehicle(id, principal));
    }
}
