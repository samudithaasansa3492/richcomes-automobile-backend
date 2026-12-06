package com.richcomes.garage.service.controller;

import com.richcomes.garage.service.dto.ServiceMaterialDTO;
import com.richcomes.garage.service.service.ServiceMaterialService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/service-materials")
public class ServiceMaterialController {

    private final ServiceMaterialService service;

    @Autowired
    public ServiceMaterialController(
            ServiceMaterialService service) {

        this.service = service;
    }

    // ADD MATERIAL TO SERVICE
    @PostMapping
    public ResponseEntity<ServiceMaterialDTO> addMaterial(
            @RequestBody ServiceMaterialDTO materialDTO) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.addMaterial(materialDTO));
    }

    // GET MATERIALS BY SERVICE ITEM
    @GetMapping("/service-item/{serviceItemId}")
    public ResponseEntity<List<ServiceMaterialDTO>>
    getMaterialsByServiceItemId(
            @PathVariable Long serviceItemId) {

        return ResponseEntity.ok(
                service.getMaterialsByServiceItemId(serviceItemId)
        );
    }

    // GET MATERIAL BY ID
    @GetMapping("/{id}")
    public ResponseEntity<ServiceMaterialDTO> getMaterialById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.getMaterialById(id)
        );
    }

    // UPDATE MATERIAL
    @PutMapping("/{id}")
    public ResponseEntity<ServiceMaterialDTO> updateMaterial(
            @PathVariable Long id,
            @RequestBody ServiceMaterialDTO materialDTO) {

        return ResponseEntity.ok(
                service.updateMaterial(id, materialDTO)
        );
    }

    // REMOVE MATERIAL
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> removeMaterial(
            @PathVariable Long id) {

        service.removeMaterial(id);

        return ResponseEntity.noContent().build();
    }
}