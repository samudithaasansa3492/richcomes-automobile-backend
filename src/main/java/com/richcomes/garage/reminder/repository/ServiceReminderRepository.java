package com.richcomes.garage.reminder.repository;

import com.richcomes.garage.reminder.entity.ServiceReminder;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceReminderRepository
        extends JpaRepository<ServiceReminder, Long> {

    // =====================================================
    // GET REMINDERS BY VEHICLE
    // =====================================================

    List<ServiceReminder>
    findByVehicleIdOrderByNextServiceDateAsc(
            Long vehicleId
    );

    // =====================================================
    // GET REMINDERS BY CUSTOMER
    // =====================================================

    List<ServiceReminder>
    findByCustomerIdOrderByReminderDateAsc(
            Long customerId
    );

    // =====================================================
    // GET REMINDERS BY STATUS
    // =====================================================

    List<ServiceReminder>
    findByStatusOrderByReminderDateAsc(
            ServiceReminderStatus status
    );

    // =====================================================
    // SCHEDULER - FIND DUE AND UNQUEUED REMINDERS
    // =====================================================

    List<ServiceReminder>
    findByStatusAndNotificationIdIsNullAndReminderDateLessThanEqual(
            ServiceReminderStatus status,
            LocalDate date
    );

    // =====================================================
    // CONCURRENT MODIFICATION PROTECTION
    // =====================================================

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM ServiceReminder r
            WHERE r.id = :id
            """)
    Optional<ServiceReminder> findLockedById(
            @Param("id") Long id
    );

    // =====================================================
    // F1 - FIND REMINDERS BY SERVICE HISTORY
    // =====================================================

    List<ServiceReminder> findByServiceHistoryId(
            Long serviceHistoryId
    );

    // =====================================================
    // CHECK HISTORY REMINDER STATUS
    // =====================================================

    boolean existsByServiceHistoryIdAndStatus(
            Long serviceHistoryId,
            ServiceReminderStatus status
    );

    // =====================================================
    // FIND REMINDERS BY LINKED NOTIFICATION
    // =====================================================

    List<ServiceReminder> findByNotificationId(
            Long notificationId
    );

    // =====================================================
    // LOCK REMINDERS FOR DELIVERY RECONCILIATION
    // =====================================================

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM ServiceReminder r
            WHERE r.notificationId = :notificationId
            ORDER BY r.id ASC
            """)
    List<ServiceReminder> findLockedByNotificationId(
            @Param("notificationId") Long notificationId
    );

    // =====================================================
    // FIND PENDING REMINDERS WITH QUEUED NOTIFICATIONS
    // =====================================================

    List<ServiceReminder>
    findByStatusAndNotificationIdIsNotNull(
            ServiceReminderStatus status
    );
}
