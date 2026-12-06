package com.richcomes.garage.service.controller;

import com.richcomes.garage.service.dto.AddPackageToJobRequest;
import com.richcomes.garage.service.dto.AddPackageToJobResponse;
import com.richcomes.garage.service.dto.ServicePackageDTO;
import com.richcomes.garage.service.service.ServicePackageService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/service-packages")
public class ServicePackageController {

    private final ServicePackageService service;

    @Autowired
    public ServicePackageController(
            ServicePackageService service) {

        this.service = service;
    }

    // CREATE PACKAGE
    @PostMapping
    public ResponseEntity<ServicePackageDTO> createPackage(
            @RequestBody ServicePackageDTO packageDTO) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.createPackage(packageDTO));
    }

    // GET ALL PACKAGES
    @GetMapping
    public ResponseEntity<List<ServicePackageDTO>> getAllPackages() {

        return ResponseEntity.ok(
                service.getAllPackages()
        );
    }

    // GET ACTIVE PACKAGES
    @GetMapping("/active")
    public ResponseEntity<List<ServicePackageDTO>> getActivePackages() {

        return ResponseEntity.ok(
                service.getActivePackages()
        );
    }

    // GET PACKAGE BY ID
    @GetMapping("/{id}")
    public ResponseEntity<ServicePackageDTO> getPackageById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.getPackageById(id)
        );
    }

    // GET PACKAGE BY CODE
    @GetMapping("/code/{packageCode}")
    public ResponseEntity<ServicePackageDTO> getPackageByCode(
            @PathVariable String packageCode) {

        return ResponseEntity.ok(
                service.getPackageByCode(packageCode)
        );
    }

    // UPDATE PACKAGE
    @PutMapping("/{id}")
    public ResponseEntity<ServicePackageDTO> updatePackage(
            @PathVariable Long id,
            @RequestBody ServicePackageDTO packageDTO) {

        return ResponseEntity.ok(
                service.updatePackage(id, packageDTO)
        );
    }

    // DEACTIVATE PACKAGE
    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<Void> deactivatePackage(
            @PathVariable Long id) {

        service.deactivatePackage(id);

        return ResponseEntity.noContent().build();
    }

    // CUSTOMIZE PACKAGE
    @PostMapping("/{id}/customize")
    public ResponseEntity<ServicePackageDTO> customizePackage(
            @PathVariable Long id,
            @RequestBody List<Long> excludedServiceItemIds) {

        return ResponseEntity.ok(
                service.customizePackage(
                        id,
                        excludedServiceItemIds
                )
        );
    }

    // ADD PACKAGE TO JOB CARD
    @PostMapping("/add-to-job")
    public ResponseEntity<AddPackageToJobResponse> addPackageToJob(
            @RequestBody AddPackageToJobRequest request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.addPackageToJob(request));
    }

    // VEHICLE-SPECIFIC PACKAGE ESTIMATE
    @GetMapping("/{id}/estimate")
    public ResponseEntity<ServicePackageDTO> estimatePackageForVehicle(
            @PathVariable Long id,
            @RequestParam Long vehicleId,
            @RequestParam(required = false)
            List<Long> excludedServiceItemIds) {

        return ResponseEntity.ok(
                service.estimatePackageForVehicle(
                        id,
                        vehicleId,
                        excludedServiceItemIds
                )
        );
    }
}