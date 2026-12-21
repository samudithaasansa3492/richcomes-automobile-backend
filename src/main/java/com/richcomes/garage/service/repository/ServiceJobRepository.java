package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceJob;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ServiceJobRepository
        extends JpaRepository<ServiceJob, Long> {

    // =====================================================
    // FIND JOB BY JOB NUMBER
    // =====================================================

    Optional<ServiceJob> findByJobNo(String jobNo);

    boolean existsByAppointmentId(Long appointmentId);

    @Query(value = "SELECT nextval('garage.service_job_number_seq')", nativeQuery = true)
    Long allocateJobNumber();

    // =====================================================
    // FIND LATEST JOB
    // =====================================================

    ServiceJob findTopByOrderByIdDesc();

    // =====================================================
    // F1 - CONCURRENT JOB COMPLETION PROTECTION
    // =====================================================

    /**
     * Locks an existing service job for transactional
     * modification.
     *
     * Must be called inside an active transaction.
     *
     * Prevents simultaneous completion requests from
     * modifying the same job at the same time.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT job
            FROM ServiceJob job
            WHERE job.id = :id
            """)
    Optional<ServiceJob> findLockedById(
            @Param("id") Long id
    );
}
