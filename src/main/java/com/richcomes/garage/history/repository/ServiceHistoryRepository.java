package com.richcomes.garage.history.repository;

import com.richcomes.garage.history.entity.ServiceHistory;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.UUID;
import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceHistoryRepository
        extends JpaRepository<ServiceHistory, Long> {

    // =====================================================
    // GET SERVICE HISTORY BY VEHICLE
    // =====================================================

    List<ServiceHistory> findByVehicleIdOrderByServiceDateDesc(
            Long vehicleId
    );

    // =====================================================
    // F1 - GET EXISTING SERVICE HISTORY BY JOB
    // =====================================================

    Optional<ServiceHistory> findByJobId(
            Long jobId
    );

    // =====================================================
    // GET SERVICE HISTORY BY TECHNICIAN
    // =====================================================

    List<ServiceHistory> findByTechnicianIdOrderByServiceDateDesc(
            UUID technicianId
    );

    // =====================================================
    // DATE RANGE FILTERING AND PAGINATION
    // =====================================================

    Page<ServiceHistory> findByServiceDateBetween(
            LocalDate startDate,
            LocalDate endDate,
            Pageable pageable
    );

    // =====================================================
    // F1 - DUPLICATE HISTORY CHECK
    // =====================================================

    boolean existsByJobId(
            Long jobId
    );

    // =====================================================
    // STABLE PAGINATION
    // =====================================================

    Page<ServiceHistory> findAllByOrderByServiceDateDescIdDesc(
            Pageable pageable
    );

    Page<ServiceHistory>
    findByServiceDateBetweenOrderByServiceDateDescIdDesc(
            LocalDate startDate,
            LocalDate endDate,
            Pageable pageable
    );

    // =====================================================
    // LOCK EXISTING SERVICE HISTORY BY ID
    // =====================================================

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT history
            FROM ServiceHistory history
            WHERE history.id = :id
            """)
    Optional<ServiceHistory> findLockedById(
            @Param("id") Long id
    );
}
