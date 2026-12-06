package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceMaterialDTO;

import java.util.List;

public interface ServiceMaterialService {

    ServiceMaterialDTO addMaterial(
            ServiceMaterialDTO materialDTO
    );

    List<ServiceMaterialDTO> getMaterialsByServiceItemId(
            Long serviceItemId
    );

    ServiceMaterialDTO getMaterialById(Long id);

    ServiceMaterialDTO updateMaterial(
            Long id,
            ServiceMaterialDTO materialDTO
    );

    void removeMaterial(Long id);
}