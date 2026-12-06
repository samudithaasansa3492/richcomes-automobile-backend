package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServicePackage;
import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ServicePackageRepository
        extends JpaRepository<ServicePackage, Long> {

    Optional<ServicePackage> findByPackageCode(
            String packageCode
    );

    boolean existsByPackageCode(
            String packageCode
    );

    boolean existsByPackageCodeAndIdNot(
            String packageCode,
            Long id
    );

    List<ServicePackage> findByIsActiveTrue();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p
            FROM ServicePackage p
            WHERE p.id = :id
            """)
    Optional<ServicePackage> findLockedById(
            @Param("id") Long id
    );
}