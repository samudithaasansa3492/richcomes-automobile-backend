
package com.richcomes.garage.appointment.repository;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface AppointmentRepository
        extends JpaRepository<Appointment, Long>, JpaSpecificationExecutor<Appointment> {

    List<Appointment> findByStatus(
            AppointmentStatus status
    );

    List<Appointment> findByRequestedDate(
            LocalDate requestedDate
    );

    List<Appointment> findByCustomerMobile(
            String customerMobile
    );

    List<Appointment> findByVehicleNumber(
            String vehicleNumber
    );

    List<Appointment> findByCustomer_Id(Long customerId, Sort sort);

    Optional<Appointment> findByIdAndCustomer_Id(Long id, Long customerId);

    boolean existsByVehicleNumberAndStatusIn(String vehicleNumber, Collection<AppointmentStatus> statuses);

    List<Appointment> findByVehicle_Id(
            Long vehicleId
    );

    @Query("""
            select case when count(a) > 0 then true else false end
            from Appointment a where a.status in :statuses
            and (a.vehicle.id = :id or (a.vehicle is null and a.vehicleNumber = :number))
            """)
    boolean hasOngoingForVehicle(@Param("id") Long vehicleId, @Param("number") String vehicleNumber,
                                 @Param("statuses") Collection<AppointmentStatus> statuses);

    List<Appointment>
    findByConfirmedDateAndStatusOrderByAppointmentTimeAscIdAsc(
            LocalDate confirmedDate,
            AppointmentStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a WHERE a.id = :id")
    Optional<Appointment> findByIdForUpdate(
            @Param("id") Long id
    );

}
