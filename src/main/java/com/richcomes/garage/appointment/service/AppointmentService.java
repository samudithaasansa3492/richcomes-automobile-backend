
package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.dto.AppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.AppointmentResponse;
import com.richcomes.garage.appointment.dto.CustomerAppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.CustomerAppointmentResponse;
import com.richcomes.garage.appointment.dto.GuestAppointmentCreateRequest;
import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.service.VehicleService;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Transactional
public class AppointmentService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Colombo");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");
    private static final Set<AppointmentStatus> ACTIVE_STATUSES =
            Set.of(AppointmentStatus.PENDING, AppointmentStatus.APPROVED);
    private static final String ACTIVE_VEHICLE_NUMBER_INDEX = "uq_appointments_active_vehicle_number";

    private static final Pattern MOBILE_PATTERN =
            Pattern.compile("^07[0-9]{8}$");

    private static final Pattern VEHICLE_PATTERN =
            Pattern.compile(
                    "^(?:[A-Z]{2,3}|[0-9]{2,3})-[0-9]{4}$"
            );

    private final AppointmentRepository appointmentRepository;
    private final VehicleService vehicleService;
    private final AuditLogService auditLogService;
    private final Clock businessClock;

    public AppointmentService(
            AppointmentRepository appointmentRepository,
            VehicleService vehicleService,
            AuditLogService auditLogService,
            Clock clock) {

        this.appointmentRepository = appointmentRepository;
        this.vehicleService = vehicleService;
        this.auditLogService = auditLogService;
        this.businessClock = clock.withZone(BUSINESS_ZONE);
    }

    public AppointmentResponse createAppointment(
            AppointmentCreateRequest request,
            AccountPrincipal principal) {
        requireStaffPermission(principal, "appointment:create", "Appointment creation permission is required");

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Appointment details are required"
            );
        }

        Long customerId = request.getCustomerId();
        Long vehicleId = request.getVehicleId();

        if ((customerId == null) != (vehicleId == null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer ID and Vehicle ID must be provided together"
            );
        }

        if (customerId != null && (customerId <= 0 || vehicleId <= 0)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer ID and Vehicle ID must be positive"
            );
        }

        String customerName = request.getCustomerName();

        if (customerName == null
                || customerName.isBlank()
                || customerName.trim().length() > 150) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid customer name is required"
            );
        }

        String mobile = request.getCustomerMobile();

        if (mobile == null
                || !MOBILE_PATTERN.matcher(mobile).matches()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid customer mobile number"
            );
        }

        String vehicleNumber =
                normalizeVehicleNumber(request.getVehicleNumber());

        if (request.getRequestedDate() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Requested date is required"
            );
        }

        if (request.getRequestedDate().isBefore(LocalDate.now(businessClock))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Requested date cannot be in the past"
            );
        }

        Appointment appointment = new Appointment();

        if (customerId != null) {
            Vehicle vehicle = vehicleService.requireActiveVehicleForWork(vehicleId, customerId);
            Customer customer = vehicle.getCustomer();

            if (!customer.getName().trim().equalsIgnoreCase(customerName.trim())
                    || !customer.getMobile().equals(mobile)
                    || !normalizeVehicleNumber(vehicle.getVehicleNumber())
                    .equals(vehicleNumber)) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Booking details do not match registered records"
                );
            }

            appointment.setCustomer(customer);
            appointment.setVehicle(vehicle);
            appointment.setCustomerName(customer.getName().trim());
            appointment.setCustomerMobile(customer.getMobile());
            appointment.setVehicleNumber(
                    normalizeVehicleNumber(vehicle.getVehicleNumber())
            );
        } else {

            appointment.setCustomerName(customerName.trim());
            appointment.setCustomerMobile(mobile);
            appointment.setVehicleNumber(vehicleNumber);
        }

        appointment.setRequestedDate(request.getRequestedDate());
        appointment.setServiceDescription(
                normalizeOptional(request.getServiceDescription())
        );
        return saveNewAppointment(appointment, principal.accountId());
    }

    public AppointmentResponse createCustomerAppointment(
            CustomerAppointmentCreateRequest request,
            AccountPrincipal principal) {

        Long customerId = requireCustomer(principal);

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Appointment details are required"
            );
        }

        if (request.getVehicleId() == null || request.getVehicleId() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid vehicle ID is required"
            );
        }

        LocalDate requestedDate = request.getRequestedDate();

        if (requestedDate == null || requestedDate.isBefore(LocalDate.now(businessClock))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Requested date must be today or a future date"
            );
        }

        String serviceDescription = request.getServiceDescription();

        if (serviceDescription != null && serviceDescription.length() > 1000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Service description cannot exceed 1000 characters"
            );
        }

        Vehicle vehicle = vehicleService.requireActiveVehicleForWork(request.getVehicleId(), customerId);
        Customer customer = vehicle.getCustomer();

        Appointment appointment = new Appointment();
        appointment.setCustomer(customer);
        appointment.setVehicle(vehicle);
        appointment.setCustomerName(customer.getName().trim());
        appointment.setCustomerMobile(customer.getMobile());
        appointment.setVehicleNumber(
                normalizeVehicleNumber(vehicle.getVehicleNumber())
        );
        appointment.setRequestedDate(requestedDate);
        appointment.setServiceDescription(normalizeOptional(serviceDescription));
        return saveNewAppointment(appointment, principal.accountId());
    }

    public void createGuestAppointment(GuestAppointmentCreateRequest request) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Online appointments require customer authentication");
    }

    public AppointmentResponse cancelCustomerAppointment(
            Long id,
            String cancellationReason,
            AccountPrincipal principal) {

        Long customerId = requireCustomer(principal);

        String reason = validateCancellationReason(cancellationReason);
        Appointment appointment = findAppointmentByIdForUpdate(id);

        if (appointment.getCustomer() == null
                || !customerId.equals(
                appointment.getCustomer().getId())) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Appointment not found"
            );
        }

        requireStatus(appointment, AppointmentStatus.PENDING);

        applyCancellation(
                appointment,
                reason,
                principal.accountId(),
                "CUSTOMER"
        );

        return saveStatusChange(appointment, AppointmentStatus.CANCELLED, principal.accountId());
    }

    public AppointmentResponse cancelStaffAppointment(
            Long id,
            String cancellationReason,
            String staffNotes,
            AccountPrincipal principal) {

        requireAppointmentManager(principal);

        String reason = validateCancellationReason(cancellationReason);
        Appointment appointment = findAppointmentByIdForUpdate(id);

        if (appointment.getStatus() != AppointmentStatus.PENDING
                && appointment.getStatus() != AppointmentStatus.APPROVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only pending or approved appointments can be cancelled"
            );
        }

        applyCancellation(
                appointment,
                reason,
                principal.accountId(),
                "STAFF"
        );

        String notes = normalizeOptional(staffNotes);
        if (notes != null) {
            appointment.setStaffNotes(notes);
        }
        return saveStatusChange(appointment, AppointmentStatus.CANCELLED, principal.accountId());
    }

    @Transactional(readOnly = true)
    public List<CustomerAppointmentResponse> getCustomerAppointments(AccountPrincipal principal) {
        return appointmentRepository.findByCustomer_Id(requireCustomer(principal), NEWEST_FIRST)
                .stream()
                .map(this::mapToCustomerResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerAppointmentResponse getCustomerAppointment(Long id, AccountPrincipal principal) {
        Long customerId = requireCustomer(principal);
        validateAppointmentId(id);
        return appointmentRepository.findByIdAndCustomer_Id(id, customerId)
                .map(this::mapToCustomerResponse)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found"));
    }

    @Transactional(readOnly = true)
    public Page<AppointmentResponse> searchAppointments(
            String customerName, String mobile, String vehicleNumber, AppointmentStatus status,
            LocalDate requestedDate, LocalDate confirmedDate, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page must be >= 0 and size between 1 and 100");
        }

        String name = normalizeOptional(customerName);
        String phone = normalizeOptional(mobile);
        String plate = normalizeOptional(vehicleNumber);
        Specification<Appointment> filters = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (name != null) {
                predicates.add(contains(builder, builder.lower(root.get("customerName")), name.toLowerCase(Locale.ROOT)));
            }
            if (phone != null) {
                predicates.add(contains(builder, root.get("customerMobile"), phone));
            }
            if (plate != null) {
                predicates.add(contains(builder, root.get("vehicleNumber"), normalizePlateText(plate)));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (requestedDate != null) {
                predicates.add(builder.equal(root.get("requestedDate"), requestedDate));
            }
            if (confirmedDate != null) {
                predicates.add(builder.equal(root.get("confirmedDate"), confirmedDate));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return appointmentRepository.findAll(filters, PageRequest.of(page, size, NEWEST_FIRST))
                .map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getAllAppointments() {

        return appointmentRepository.findAll()
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getTodayApprovedAppointments() {

        LocalDate today = LocalDate.now(businessClock);

        return appointmentRepository
                .findByConfirmedDateAndStatusOrderByAppointmentTimeAscIdAsc(
                        today,
                        AppointmentStatus.APPROVED
                )
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getApprovedAppointmentsByConfirmedDate(
            LocalDate confirmedDate) {

        if (confirmedDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Confirmed date is required"
            );
        }

        return appointmentRepository
                .findByConfirmedDateAndStatusOrderByAppointmentTimeAscIdAsc(
                        confirmedDate,
                        AppointmentStatus.APPROVED
                )
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getAppointmentById(Long id) {

        return mapToResponse(findAppointmentById(id));
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getAppointmentsByStatus(
            AppointmentStatus status) {

        if (status == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Appointment status is required"
            );
        }

        return appointmentRepository.findByStatus(status)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getAppointmentsByDate(
            LocalDate requestedDate) {

        if (requestedDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Requested date is required"
            );
        }

        return appointmentRepository
                .findByRequestedDate(requestedDate)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getAppointmentsByMobile(
            String mobile) {

        if (mobile == null
                || !MOBILE_PATTERN.matcher(mobile).matches()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid mobile number"
            );
        }

        return appointmentRepository
                .findByCustomerMobile(mobile)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getAppointmentsByVehicleNumber(
            String vehicleNumber) {

        String normalizedNumber =
                normalizeVehicleNumber(vehicleNumber);

        return appointmentRepository
                .findByVehicleNumber(normalizedNumber)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }


    public AppointmentResponse approveAppointment(
            Long id,
            LocalDate confirmedDate,
            LocalTime appointmentTime,
            String staffNotes,
            AccountPrincipal principal) {
        requireAppointmentManager(principal);

        Appointment appointment = findAppointmentByIdForUpdate(id);

        requireStatus(appointment, AppointmentStatus.PENDING);

        Customer customer = appointment.getCustomer();
        Vehicle vehicle = appointment.getVehicle();

        if (customer != null || vehicle != null) {

            if (customer == null || vehicle == null) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Registered appointment must have both customer and vehicle"
                );
            }

            vehicleService.requireActiveVehicleForWork(vehicle.getId(), customer.getId());
        }

        if (confirmedDate == null || appointmentTime == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Confirmed date and appointment time are required"
            );
        }

        LocalDateTime schedule =
                LocalDateTime.of(confirmedDate, appointmentTime);

        LocalDateTime now = LocalDateTime.now(businessClock);

        if (schedule.isBefore(now)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Confirmed appointment schedule cannot be in the past"
            );
        }

        appointment.setConfirmedDate(confirmedDate);
        appointment.setAppointmentTime(appointmentTime);
        appointment.setStaffNotes(normalizeOptional(staffNotes));
        appointment.setContactedAt(now);
        return saveStatusChange(appointment, AppointmentStatus.APPROVED, principal.accountId());
    }


    public AppointmentResponse rejectAppointment(
            Long id,
            String rejectionReason,
            String staffNotes,
            AccountPrincipal principal) {
        requireAppointmentManager(principal);

        Appointment appointment = findAppointmentByIdForUpdate(id);

        requireStatus(appointment, AppointmentStatus.PENDING);

        if (rejectionReason == null || rejectionReason.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Rejection reason is required"
            );
        }

        appointment.setRejectionReason(rejectionReason.trim());
        appointment.setStaffNotes(normalizeOptional(staffNotes));
        appointment.setContactedAt(LocalDateTime.now());
        return saveStatusChange(appointment, AppointmentStatus.REJECTED, principal.accountId());
    }

    public AppointmentResponse completeAppointment(
            Long id,
            String staffNotes,
            AccountPrincipal principal) {
        requireAppointmentManager(principal);

        Appointment appointment = findAppointmentByIdForUpdate(id);

        requireStatus(appointment, AppointmentStatus.APPROVED);

        appointment.setStaffNotes(normalizeOptional(staffNotes));
        return saveStatusChange(appointment, AppointmentStatus.DONE, principal.accountId());
    }

    public AppointmentResponse markNotCompleted(
            Long id,
            String reason,
            String staffNotes,
            AccountPrincipal principal) {
        requireAppointmentManager(principal);

        Appointment appointment = findAppointmentByIdForUpdate(id);

        requireStatus(appointment, AppointmentStatus.APPROVED);

        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Not completed reason is required"
            );
        }

        appointment.setNotCompletedReason(reason.trim());
        appointment.setStaffNotes(normalizeOptional(staffNotes));
        return saveStatusChange(appointment, AppointmentStatus.NOT_COMPLETED, principal.accountId());
    }

    private AppointmentResponse saveNewAppointment(Appointment appointment, Long actorAccountId) {
        if (appointmentRepository.existsByVehicleNumberAndStatusIn(appointment.getVehicleNumber(), ACTIVE_STATUSES)) {
            throw duplicateActiveAppointment();
        }

        Appointment saved;
        try {
            saved = appointmentRepository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException exception) {
            // The partial unique index arbitrates inserts from all application instances.
            for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException violation
                        && ACTIVE_VEHICLE_NUMBER_INDEX.equalsIgnoreCase(violation.getConstraintName())) {
                    throw duplicateActiveAppointment();
                }
            }
            throw exception;
        }

        auditLogService.logEvent(actorAccountId, "CREATE", "APPOINTMENT", saved.getId(),
                null, saved.getStatus().name(), "Appointment created", null);
        return mapToResponse(saved);
    }

    private ResponseStatusException duplicateActiveAppointment() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "An active appointment already exists for this vehicle");
    }

    private AppointmentResponse saveStatusChange(Appointment appointment, AppointmentStatus status, Long actorAccountId) {
        AppointmentStatus previousStatus = appointment.getStatus();
        appointment.setStatus(status);
        Appointment saved = appointmentRepository.save(appointment);
        auditLogService.logEvent(actorAccountId, "STATUS_CHANGE", "APPOINTMENT", saved.getId(),
                previousStatus.name(), status.name(), "Appointment status changed", null);
        return mapToResponse(saved);
    }

    private Long requireCustomer(AccountPrincipal principal) {
        if (!hasAccount(principal) || principal.customerId() == null || principal.customerId() <= 0
                || !principal.roles().equals(Set.of("CUSTOMER"))
                || !principal.permissions().contains("customer:self")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Customer authentication is required");
        }
        return principal.customerId();
    }

    private void requireAppointmentManager(AccountPrincipal principal) {
        requireStaffPermission(principal, "appointment:manage", "Appointment management permission is required");
    }

    private void requireStaffPermission(AccountPrincipal principal, String permission, String message) {
        if (!hasAccount(principal)
                || !(principal.roles().contains("OWNER") || principal.roles().contains("CASHIER"))
                || !principal.permissions().contains(permission)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, message);
        }
    }

    private boolean hasAccount(AccountPrincipal principal) {
        return principal != null && principal.accountId() != null && principal.accountId() > 0;
    }

    private Appointment findAppointmentById(Long id) {

        validateAppointmentId(id);

        return appointmentRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Appointment not found"
                        )
                );
    }

    private void validateAppointmentId(Long id) {
        if (id == null || id <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid appointment ID is required"
            );
        }
    }

    private Appointment findAppointmentByIdForUpdate(Long id) {

        validateAppointmentId(id);

        return appointmentRepository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Appointment not found"
                        )
                );
    }

    private String validateCancellationReason(String reason) {

        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cancellation reason is required"
            );
        }

        String normalized = reason.trim();

        if (normalized.length() > 1000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cancellation reason cannot exceed 1000 characters"
            );
        }

        return normalized;
    }

    private void applyCancellation(
            Appointment appointment,
            String cancellationReason,
            Long actorAccountId,
            String actorType) {

        appointment.setCancellationReason(cancellationReason);
        appointment.setCancelledAt(LocalDateTime.now());
        appointment.setCancelledByAccountId(actorAccountId);
        appointment.setCancelledByType(actorType);
    }

    private void requireStatus(
            Appointment appointment,
            AppointmentStatus requiredStatus) {

        if (appointment.getStatus() != requiredStatus) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid appointment status transition"
            );
        }
    }

    private String normalizeVehicleNumber(String value) {

        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Vehicle number is required"
            );
        }

        String normalized = normalizePlateText(value);

        if (!VEHICLE_PATTERN.matcher(normalized).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid vehicle registration number"
            );
        }

        return normalized;
    }

    private String normalizePlateText(String value) {
        return value.trim().toUpperCase(Locale.ROOT).replaceAll("\\s*-\\s*", "-");
    }

    private Predicate contains(CriteriaBuilder builder, Expression<String> field, String term) {
        String escaped = term.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return builder.like(field, "%" + escaped + "%", '!');
    }

    private String normalizeOptional(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

    private CustomerAppointmentResponse mapToCustomerResponse(Appointment appointment) {
        return new CustomerAppointmentResponse(appointment.getId(), appointment.getVehicleNumber(),
                appointment.getRequestedDate(), appointment.getConfirmedDate(), appointment.getAppointmentTime(),
                appointment.getServiceDescription(), appointment.getStatus());
    }

    private AppointmentResponse mapToResponse(
            Appointment appointment) {

        AppointmentResponse response = new AppointmentResponse();

        response.setId(appointment.getId());
        response.setCustomerName(appointment.getCustomerName());
        response.setCustomerMobile(appointment.getCustomerMobile());
        response.setVehicleNumber(appointment.getVehicleNumber());

        response.setCustomerId(
                appointment.getCustomer() != null
                        ? appointment.getCustomer().getId()
                        : null
        );

        response.setVehicleId(
                appointment.getVehicle() != null
                        ? appointment.getVehicle().getId()
                        : null
        );

        response.setRequestedDate(appointment.getRequestedDate());
        response.setConfirmedDate(appointment.getConfirmedDate());
        response.setAppointmentTime(appointment.getAppointmentTime());
        response.setServiceDescription(appointment.getServiceDescription());
        response.setStatus(appointment.getStatus());
        response.setContactedAt(appointment.getContactedAt());
        response.setStaffNotes(appointment.getStaffNotes());
        response.setRejectionReason(appointment.getRejectionReason());
        response.setNotCompletedReason(appointment.getNotCompletedReason());
        response.setCancellationReason(appointment.getCancellationReason());
        response.setCancelledAt(appointment.getCancelledAt());
        response.setCancelledByAccountId(appointment.getCancelledByAccountId());
        response.setCancelledByType(appointment.getCancelledByType());
        response.setCreatedAt(appointment.getCreatedAt());
        response.setUpdatedAt(appointment.getUpdatedAt());

        return response;
    }
}
