package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceMaterial;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceMaterialRepository
        extends JpaRepository<ServiceMaterial, Long> {

    List<ServiceMaterial> findByServiceItemId(
            Long serviceItemId
    );

    Optional<ServiceMaterial> findByServiceItemIdAndStockItemId(
            Long serviceItemId,
            Long stockItemId
    );

    boolean existsByServiceItemIdAndStockItemId(
            Long serviceItemId,
            Long stockItemId
    );

    boolean existsByServiceItemIdAndStockItemIdAndIdNot(
            Long serviceItemId,
            Long stockItemId,
            Long id
    );
}