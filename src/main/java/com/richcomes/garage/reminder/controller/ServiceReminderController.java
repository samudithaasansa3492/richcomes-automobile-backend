package com.richcomes.garage.reminder.controller;

import com.richcomes.garage.reminder.dto.GenerateReminderRequest;
import com.richcomes.garage.reminder.dto.ServiceReminderCreateRequest;
import com.richcomes.garage.reminder.dto.ServiceReminderResponse;
import com.richcomes.garage.reminder.dto.ServiceReminderUpdateRequest;

import com.richcomes.garage.reminder.enums.ServiceReminderStatus;
import com.richcomes.garage.reminder.service.ServiceReminderService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/reminders")
public class ServiceReminderController {

    private final ServiceReminderService reminderService;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ServiceReminderController(
            ServiceReminderService reminderService) {

        this.reminderService = reminderService;
    }

    // =====================================================
    // CREATE REMINDER
    // =====================================================

    @PostMapping
    public ResponseEntity<ServiceReminderResponse> createReminder(

            @Valid @RequestBody
            ServiceReminderCreateRequest request) {

        ServiceReminderResponse response =
                reminderService.createReminder(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // =====================================================
    // GENERATE REMINDER FROM SERVICE HISTORY
    // =====================================================

    @PostMapping("/generate-from-history")
    public ResponseEntity<ServiceReminderResponse> generateFromHistory(

            @Valid @RequestBody
            GenerateReminderRequest request) {

        ServiceReminderResponse response =
                reminderService.generateFromServiceHistory(
                        request
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // =====================================================
    // GET ALL REMINDERS
    // =====================================================

    @GetMapping
    public ResponseEntity<List<ServiceReminderResponse>>
    getAllReminders(

            @RequestParam(required = false)
            ServiceReminderStatus status) {

        return ResponseEntity.ok(
                reminderService.getAllReminders(status)
        );
    }

    // =====================================================
    // GET DUE REMINDERS
    // =====================================================

    @GetMapping("/due")
    public ResponseEntity<List<ServiceReminderResponse>>
    getDueReminders() {

        return ResponseEntity.ok(
                reminderService.getDueReminders()
        );
    }

    // =====================================================
    // GET REMINDER BY ID
    // =====================================================

    @GetMapping("/{id}")
    public ResponseEntity<ServiceReminderResponse>
    getReminderById(

            @PathVariable Long id) {

        validateId(id, "Reminder");

        return ResponseEntity.ok(
                reminderService.getReminderById(id)
        );
    }

    // =====================================================
    // GET REMINDERS BY VEHICLE
    // =====================================================

    @GetMapping("/vehicle/{vehicleId}")
    public ResponseEntity<List<ServiceReminderResponse>>
    getRemindersByVehicle(

            @PathVariable Long vehicleId) {

        validateId(vehicleId, "Vehicle");

        return ResponseEntity.ok(
                reminderService.getRemindersByVehicle(
                        vehicleId
                )
        );
    }

    // =====================================================
    // GET REMINDERS BY CUSTOMER
    // =====================================================

    @GetMapping("/customer/{customerId}")
    public ResponseEntity<List<ServiceReminderResponse>>
    getRemindersByCustomer(

            @PathVariable Long customerId) {

        validateId(customerId, "Customer");

        return ResponseEntity.ok(
                reminderService.getRemindersByCustomer(
                        customerId
                )
        );
    }

    // =====================================================
    // QUEUE REMINDER NOTIFICATION
    // =====================================================

    @PatchMapping("/{id}/send")
    public ResponseEntity<ServiceReminderResponse> sendReminder(

            @PathVariable Long id,

            @RequestParam String recipient) {

        validateId(id, "Reminder");

        if (recipient == null || recipient.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer phone number is required"
            );
        }

        return ResponseEntity.ok(
                reminderService.sendReminder(
                        id,
                        recipient.trim()
                )
        );
    }

    // =====================================================
    // CANCEL REMINDER - F4 AUDIT INTEGRATION
    // =====================================================

    @PatchMapping("/{id}/cancel")
    public ResponseEntity<ServiceReminderResponse>
    cancelReminder(

            @PathVariable Long id,

            HttpServletRequest httpRequest) {

        validateId(id, "Reminder");

        Long actorUserId =
                getAuthenticatedUserId();

        String ipAddress =
                httpRequest.getRemoteAddr();

        return ResponseEntity.ok(
                reminderService.cancelReminder(
                        id,
                        actorUserId,
                        ipAddress
                )
        );
    }

    // =====================================================
    // UPDATE REMINDER - F4 AUDIT INTEGRATION
    // =====================================================

    @PatchMapping("/{id}")
    public ResponseEntity<ServiceReminderResponse>
    updateReminder(

            @PathVariable Long id,

            @Valid @RequestBody
            ServiceReminderUpdateRequest request,

            HttpServletRequest httpRequest) {

        validateId(id, "Reminder");

        Long actorUserId =
                getAuthenticatedUserId();

        String ipAddress =
                httpRequest.getRemoteAddr();

        return ResponseEntity.ok(
                reminderService.updateReminder(
                        id,
                        request,
                        actorUserId,
                        ipAddress
                )
        );
    }

    // =====================================================
    // DELETE REMINDER - PROTECTED BY SERVICE
    // =====================================================

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteReminder(

            @PathVariable Long id) {

        validateId(id, "Reminder");

        reminderService.deleteReminder(id);

        return ResponseEntity.noContent().build();
    }

    // =====================================================
    // AUTHENTICATED USER ID
    // =====================================================

    private Long getAuthenticatedUserId() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof
                        AnonymousAuthenticationToken) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required"
            );
        }

        String principalName =
                authentication.getName();

        if (principalName == null
                || principalName.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authenticated user identity is missing"
            );
        }

        try {

            Long userId =
                    Long.parseLong(principalName);

            if (userId <= 0) {

                throw new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Invalid authenticated user ID"
                );
            }

            return userId;

        } catch (NumberFormatException exception) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid authenticated user identity"
            );
        }
    }

    // =====================================================
    // POSITIVE ID VALIDATION
    // =====================================================

    private void validateId(
            Long id,
            String fieldName) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    fieldName + " ID must be positive"
            );
        }
    }
}
