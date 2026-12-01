package com.richcomes.garage.notification.repository;

import com.richcomes.garage.notification.entity.Notification;
import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface NotificationRepository
        extends JpaRepository<Notification, Long> {

    // =====================================================
    // CUSTOMER NOTIFICATIONS
    // =====================================================

    List<Notification>
    findByCustomerIdOrderByCreatedAtDesc(
            Long customerId
    );

    // =====================================================
    // VEHICLE NOTIFICATIONS
    // =====================================================

    List<Notification>
    findByVehicleIdOrderByCreatedAtDesc(
            Long vehicleId
    );

    // =====================================================
    // STATUS FILTERING
    // =====================================================

    List<Notification>
    findByStatusOrderByCreatedAtDesc(
            NotificationStatus status
    );

    // =====================================================
    // CHANNEL FILTERING
    // =====================================================

    List<Notification>
    findByChannelOrderByCreatedAtDesc(
            NotificationChannel channel
    );

    // =====================================================
    // APPOINTMENT NOTIFICATIONS
    // =====================================================

    List<Notification>
    findByAppointmentId(
            Long appointmentId
    );

    // =====================================================
    // PESSIMISTIC WRITE LOCK
    // =====================================================

    /**
     * Locks an individual notification during processing.
     *
     * Must be called inside an active transaction.
     *
     * Used by:
     * - NotificationDeliveryWorker
     * - NotificationCallbackService
     * - NotificationService
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT n
            FROM Notification n
            WHERE n.id = :id
            """)
    Optional<Notification> findByIdForUpdate(
            @Param("id") Long id
    );

    // =====================================================
    // PAGINATION
    // =====================================================

    Page<Notification>
    findAllByOrderByCreatedAtDescIdDesc(
            Pageable pageable
    );

    Page<Notification>
    findByStatusOrderByCreatedAtDescIdDesc(
            NotificationStatus status,
            Pageable pageable
    );

    Page<Notification>
    findByChannelOrderByCreatedAtDescIdDesc(
            NotificationChannel channel,
            Pageable pageable
    );

    Page<Notification>
    findByStatusAndChannelOrderByCreatedAtDescIdDesc(

            NotificationStatus status,

            NotificationChannel channel,

            Pageable pageable
    );

    // =====================================================
    // DELIVERY WORKER - PENDING NOTIFICATIONS
    // =====================================================

    /**
     * Finds eligible notification candidates.
     *
     * Conditions:
     * - Application status is PENDING
     * - Channel belongs to an enabled provider
     * - Retry time is null or already due
     *
     * Candidates are locked individually and revalidated
     * by the delivery worker before submission.
     */
    @Query("""
            SELECT n
            FROM Notification n
            WHERE n.status =
                com.richcomes.garage.notification.enums.NotificationStatus.PENDING

              AND n.channel IN :channels

              AND (
                   n.nextRetryAt IS NULL
                   OR n.nextRetryAt <= :now
              )

            ORDER BY n.createdAt ASC, n.id ASC
            """)
    List<Notification> findPendingForProcessing(

            @Param("channels")
            List<NotificationChannel> channels,

            @Param("now")
            Instant now,

            Pageable pageable
    );
}
