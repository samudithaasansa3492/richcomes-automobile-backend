package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServicePackageItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ServicePackageItemRepository
        extends JpaRepository<ServicePackageItem, Long> {

    List<ServicePackageItem> findByServicePackageId(
            Long packageId
    );

    Optional<ServicePackageItem>
    findByServicePackageIdAndServiceItemId(
            Long packageId,
            Long serviceItemId
    );

    boolean existsByServicePackageIdAndServiceItemId(
            Long packageId,
            Long serviceItemId
    );

    void deleteByServicePackageId(
            Long packageId
    );
}