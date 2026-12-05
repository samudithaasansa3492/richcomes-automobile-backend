package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceJob;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ServiceJobRepository
        extends JpaRepository<ServiceJob, Long>,
        JpaSpecificationExecutor<ServiceJob> {

    Optional<ServiceJob> findByJobNo(String jobNo);

    boolean existsByAppointmentId(Long appointmentId);

    ServiceJob findTopByOrderByIdDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT job FROM ServiceJob job WHERE job.id = :id")
    Optional<ServiceJob> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT job
            FROM ServiceJob job
            WHERE job.id = :id
            """)
    Optional<ServiceJob> findLockedById(@Param("id") Long id);
}