package com.richcomes.garage.service.controller;

import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;
import com.richcomes.garage.service.service.ServiceVehiclePricingService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/service-vehicle-pricing")
public class ServiceVehiclePricingController {

    private final ServiceVehiclePricingService service;

    @Autowired
    public ServiceVehiclePricingController(
            ServiceVehiclePricingService service) {

        this.service = service;
    }

    // CREATE VEHICLE PRICING
    @PostMapping
    public ResponseEntity<ServiceVehiclePricingDTO> createPricing(
            @RequestBody ServiceVehiclePricingDTO pricingDTO) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.createPricing(pricingDTO));
    }

    // GET PRICING BY SERVICE ITEM
    @GetMapping("/service-item/{serviceItemId}")
    public ResponseEntity<List<ServiceVehiclePricingDTO>>
    getPricingByServiceItemId(
            @PathVariable Long serviceItemId) {

        return ResponseEntity.ok(
                service.getPricingByServiceItemId(serviceItemId)
        );
    }

    // GET PRICING BY ID
    @GetMapping("/{id}")
    public ResponseEntity<ServiceVehiclePricingDTO> getPricingById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.getPricingById(id)
        );
    }

    // UPDATE VEHICLE PRICING
    @PutMapping("/{id}")
    public ResponseEntity<ServiceVehiclePricingDTO> updatePricing(
            @PathVariable Long id,
            @RequestBody ServiceVehiclePricingDTO pricingDTO) {

        return ResponseEntity.ok(
                service.updatePricing(id, pricingDTO)
        );
    }

    // DEACTIVATE VEHICLE PRICING
    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<Void> deactivatePricing(
            @PathVariable Long id) {

        service.deactivatePricing(id);

        return ResponseEntity.noContent().build();
    }

    // RESOLVE FINAL SERVICE PRICING
    @GetMapping("/resolve")
    public ResponseEntity<ServiceVehiclePricingDTO> resolvePricing(
            @RequestParam Long serviceItemId,
            @RequestParam String vehicleType) {

        return ResponseEntity.ok(
                service.resolvePricing(
                        serviceItemId,
                        vehicleType
                )
        );
    }
}