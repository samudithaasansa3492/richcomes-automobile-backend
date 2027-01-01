
package com.richcomes.garage.vehicle.repository;

import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.service.entity.ServiceJob.JobStatus;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface VehicleRepository
        extends JpaRepository<Vehicle, Long> {

    Optional<Vehicle> findByVehicleNumber(String vehicleNumber);

    boolean existsByVehicleNumber(String vehicleNumber);

    List<Vehicle> findByCustomer_Id(Long customerId);

    Optional<Vehicle> findByIdAndCustomer_Id(Long id, Long customerId);

    @EntityGraph(attributePaths = "customer")
    List<Vehicle> findByVehicleNumberContainingIgnoreCaseOrderByVehicleNumberAsc(String number, Pageable page);

    @EntityGraph(attributePaths = "customer")
    List<Vehicle> findByVehicleNumberContainingIgnoreCaseAndStatusAndCustomer_StatusOrderByVehicleNumberAsc(
            String number, VehicleStatus status, CustomerStatus customerStatus, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vehicle v where v.id = :id")
    Optional<Vehicle> lockById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vehicle v where v.vehicleNumber = :number")
    Optional<Vehicle> lockByNumber(@Param("number") String number);

    @Query("""
            select case when count(j) > 0 then true else false end
            from ServiceJob j where j.vehicleId = :id and j.status in :statuses
            """)
    boolean hasOngoingJob(@Param("id") Long id, @Param("statuses") Collection<JobStatus> statuses);
}
