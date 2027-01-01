package com.richcomes.garage.vehicle.service;

import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.service.entity.ServiceJob.JobStatus;
import com.richcomes.garage.vehicle.dto.VehicleCreateRequest;
import com.richcomes.garage.vehicle.dto.VehicleRegistrationDetails;
import com.richcomes.garage.vehicle.dto.VehicleResponse;
import com.richcomes.garage.vehicle.dto.VehicleSearchResponse;
import com.richcomes.garage.vehicle.dto.VehicleSearchResponse.Context;
import com.richcomes.garage.vehicle.dto.VehicleUpdateRequest;
import com.richcomes.garage.vehicle.dto.VehicleUpdateRequest.Field;
import com.richcomes.garage.vehicle.dto.VehicleWithCustomerCreateRequest;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.repository.VehicleRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Transactional
public class VehicleService {

    private static final Pattern VEHICLE_NUMBER_PATTERN = Pattern.compile("^(?:[A-Z]{2,3}|[0-9]{2,3})-[0-9]{4}$");
    private static final Set<AppointmentStatus> ONGOING_APPOINTMENTS =
            Set.of(AppointmentStatus.PENDING, AppointmentStatus.APPROVED);
    private static final Set<JobStatus> ONGOING_JOBS = Set.of(JobStatus.PENDING, JobStatus.IN_PROGRESS);

    private final VehicleRepository vehicleRepository;
    private final CustomerRepository customerRepository;
    private final CustomerService customerService;
    private final AppointmentRepository appointmentRepository;

    public VehicleService(VehicleRepository vehicleRepository, CustomerRepository customerRepository,
                          CustomerService customerService, AppointmentRepository appointmentRepository) {
        this.vehicleRepository = vehicleRepository;
        this.customerRepository = customerRepository;
        this.customerService = customerService;
        this.appointmentRepository = appointmentRepository;
    }

    public VehicleResponse createVehicle(VehicleCreateRequest request) {
        String number = validateRegistration(request);
        if (request.getCustomerId() == null || request.getCustomerId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid customer ID is required");
        }
        return register(request, number, lockActiveCustomer(request.getCustomerId()));
    }

    public VehicleResponse createVehicleWithCustomer(VehicleWithCustomerCreateRequest request) {
        String number = validateRegistration(request);
        if (request.getCustomer() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Customer details are required");
        }
        var customer = customerService.createCustomer(request.getCustomer());
        return register(request, number, lockActiveCustomer(customer.getId()));
    }

    private String validateRegistration(VehicleRegistrationDetails request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vehicle details are required");
        }
        String number = normalizeVehicleNumber(request.getVehicleNumber());
        validateMileage(request.getCurrentMileage());
        if (vehicleRepository.existsByVehicleNumber(number)) {
            throw duplicateNumber();
        }
        return number;
    }

    private VehicleResponse register(VehicleRegistrationDetails request, String number, Customer customer) {
        Vehicle vehicle = new Vehicle();
        vehicle.setVehicleNumber(number);
        vehicle.setCustomer(customer);
        vehicle.setVehicleType(normalizeOptional(request.getVehicleType()));
        vehicle.setBrand(normalizeOptional(request.getBrand()));
        vehicle.setModel(normalizeOptional(request.getModel()));
        vehicle.setColour(normalizeOptional(request.getColour()));
        vehicle.setEngineNumber(normalizeOptional(request.getEngineNumber()));
        vehicle.setChassisNumber(normalizeOptional(request.getChassisNumber()));
        vehicle.setTagNumber(normalizeOptional(request.getTagNumber()));
        vehicle.setDeliveryDate(request.getDeliveryDate());
        vehicle.setCurrentMileage(request.getCurrentMileage());
        try {
            return mapToResponse(vehicleRepository.saveAndFlush(vehicle));
        } catch (DataIntegrityViolationException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException violation
                        && ("uk_vehicle_number".equals(violation.getConstraintName())
                        || "vehicles_vehicle_number_key".equals(violation.getConstraintName()))) {
                    throw duplicateNumber();
                }
            }
            throw failure;
        }
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> getAllVehicles() {
        return vehicleRepository.findAll().stream().map(this::mapToResponse).toList();
    }

    @Transactional(readOnly = true)
    public VehicleResponse getVehicleById(Long id) {
        return mapToResponse(getVehicleEntityById(id));
    }

    @Transactional(readOnly = true)
    public VehicleResponse getVehicleByNumber(String number) {
        return vehicleRepository.findByVehicleNumber(normalizeVehicleNumber(number))
                .map(this::mapToResponse)
                .orElseThrow(VehicleService::vehicleNotFound);
    }

    @Transactional(readOnly = true)
    public List<VehicleSearchResponse> search(String query, Context context, int page, int size) {
        String term = normalizeNumberText(query);
        if (!term.matches("[A-Z0-9-]{1,8}") || page < 0 || size < 1 || size > 100
                || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid vehicle search or pagination");
        }
        var pageable = PageRequest.of(page, size);
        var matches = context == Context.SUGGESTIONS
                ? vehicleRepository.findByVehicleNumberContainingIgnoreCaseAndStatusAndCustomer_StatusOrderByVehicleNumberAsc(
                        term, VehicleStatus.ACTIVE, CustomerStatus.ACTIVE, pageable)
                : vehicleRepository.findByVehicleNumberContainingIgnoreCaseOrderByVehicleNumberAsc(term, pageable);
        return matches.stream()
                .map(v -> new VehicleSearchResponse(v.getId(), v.getVehicleNumber(), v.getStatus(),
                        v.getCustomer().getId(), v.getCustomer().getName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> getVehiclesByCustomer(Long customerId) {
        if (customerId == null || customerId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid customer ID is required");
        }
        customerService.getCustomerEntityById(customerId);
        return vehicleRepository.findByCustomer_Id(customerId).stream().map(this::mapToResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> getOwnVehicles(AccountPrincipal principal) {
        return vehicleRepository.findByCustomer_Id(requireCustomerPrincipal(principal))
                .stream().map(this::mapToResponse).toList();
    }

    @Transactional(readOnly = true)
    public VehicleResponse getOwnVehicle(Long vehicleId, AccountPrincipal principal) {
        return vehicleRepository.findByIdAndCustomer_Id(vehicleId, requireCustomerPrincipal(principal))
                .map(this::mapToResponse).orElseThrow(VehicleService::vehicleNotFound);
    }

    private Long requireCustomerPrincipal(AccountPrincipal principal) {
        if (principal == null || principal.customerId() == null || principal.customerId() <= 0
                || !principal.roles().equals(Set.of("CUSTOMER"))
                || !principal.permissions().contains("customer:self")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Customer account authentication is required");
        }
        return principal.customerId();
    }

    public VehicleResponse updateVehicle(Long id, VehicleUpdateRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vehicle update data is required");
        }
        validateMileage(request.getCurrentMileage());
        Vehicle vehicle = lockVehicle(id);
        if (request.has(Field.VEHICLE_TYPE)) {
            vehicle.setVehicleType(normalizeOptional(request.getVehicleType()));
        }
        if (request.has(Field.BRAND)) {
            vehicle.setBrand(normalizeOptional(request.getBrand()));
        }
        if (request.has(Field.MODEL)) {
            vehicle.setModel(normalizeOptional(request.getModel()));
        }
        if (request.has(Field.COLOUR)) {
            vehicle.setColour(normalizeOptional(request.getColour()));
        }
        if (request.has(Field.ENGINE_NUMBER)) {
            vehicle.setEngineNumber(normalizeOptional(request.getEngineNumber()));
        }
        if (request.has(Field.CHASSIS_NUMBER)) {
            vehicle.setChassisNumber(normalizeOptional(request.getChassisNumber()));
        }
        if (request.has(Field.TAG_NUMBER)) {
            vehicle.setTagNumber(normalizeOptional(request.getTagNumber()));
        }
        if (request.has(Field.DELIVERY_DATE)) {
            vehicle.setDeliveryDate(request.getDeliveryDate());
        }
        if (request.has(Field.CURRENT_MILEAGE)) {
            vehicle.setCurrentMileage(request.getCurrentMileage());
        }
        return mapToResponse(vehicleRepository.saveAndFlush(vehicle));
    }

    public VehicleResponse deactivateVehicle(Long id) {
        Vehicle vehicle = lockVehicle(id);
        if (appointmentRepository.hasOngoingForVehicle(id, vehicle.getVehicleNumber(), ONGOING_APPOINTMENTS)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle has ongoing appointments");
        }
        if (vehicleRepository.hasOngoingJob(id, ONGOING_JOBS)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle has ongoing job cards");
        }
        vehicle.setStatus(VehicleStatus.INACTIVE);
        return mapToResponse(vehicleRepository.saveAndFlush(vehicle));
    }

    public VehicleResponse activateVehicle(Long id) {
        Vehicle vehicle = lockVehicle(id);
        if (vehicle.getCustomer() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle has no associated customer");
        }
        lockActiveCustomer(vehicle.getCustomer().getId());
        vehicle.setStatus(VehicleStatus.ACTIVE);
        return mapToResponse(vehicleRepository.saveAndFlush(vehicle));
    }

    /**
     * Called inside the transaction that creates new work. All new-work writers must
     * acquire the same vehicle lock, then the customer lock, before persisting work.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Vehicle requireActiveVehicleForWork(Long vehicleId, Long customerId) {
        Vehicle vehicle = lockVehicle(vehicleId);
        if (!vehicle.getCustomer().getId().equals(customerId)) {
            throw vehicleNotFound();
        }
        return requireActivePair(vehicle);
    }

    /** Validates a plate-only booking without resolving its submitted identity to an account. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireBookableVehicleNumber(String number) {
        try {
            requireActivePair(vehicleRepository.lockByNumber(normalizeVehicleNumber(number))
                    .orElseThrow(VehicleService::vehicleNotFound));
        } catch (ResponseStatusException failure) {
            if (failure.getStatusCode() == HttpStatus.NOT_FOUND || failure.getStatusCode() == HttpStatus.CONFLICT) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A booking cannot be made for this vehicle");
            }
            throw failure;
        }
    }

    private Vehicle requireActivePair(Vehicle vehicle) {
        if (vehicle.getStatus() != VehicleStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle is not active");
        }
        lockActiveCustomer(vehicle.getCustomer().getId());
        return vehicle;
    }

    private Customer lockActiveCustomer(Long customerId) {
        Customer customer = customerRepository.lockById(customerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"));
        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Customer is not active");
        }
        return customer;
    }

    @Transactional(readOnly = true)
    public Vehicle getVehicleEntityById(Long id) {
        return vehicleRepository.findById(id).orElseThrow(VehicleService::vehicleNotFound);
    }

    private Vehicle lockVehicle(Long id) {
        return vehicleRepository.lockById(id).orElseThrow(VehicleService::vehicleNotFound);
    }

    private static ResponseStatusException vehicleNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found");
    }

    private static ResponseStatusException duplicateNumber() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle number already exists");
    }

    private void validateMileage(Double mileage) {
        if (mileage != null && (!Double.isFinite(mileage) || mileage < 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current mileage must be finite and non-negative");
        }
    }

    private String normalizeVehicleNumber(String value) {
        String number = normalizeNumberText(value);
        if (!VEHICLE_NUMBER_PATTERN.matcher(number).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid vehicle registration number");
        }
        return number;
    }

    private String normalizeNumberText(String value) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vehicle number is required");
        }
        return value.trim().toUpperCase(Locale.ROOT).replaceAll("\\s*-\\s*", "-");
    }

    private String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private VehicleResponse mapToResponse(Vehicle vehicle) {
        VehicleResponse response = new VehicleResponse();
        response.setId(vehicle.getId());
        response.setVehicleNumber(vehicle.getVehicleNumber());
        response.setCustomerId(vehicle.getCustomer().getId());
        response.setVehicleType(vehicle.getVehicleType());
        response.setBrand(vehicle.getBrand());
        response.setModel(vehicle.getModel());
        response.setColour(vehicle.getColour());
        response.setEngineNumber(vehicle.getEngineNumber());
        response.setChassisNumber(vehicle.getChassisNumber());
        response.setTagNumber(vehicle.getTagNumber());
        response.setDeliveryDate(vehicle.getDeliveryDate());
        response.setCurrentMileage(vehicle.getCurrentMileage());
        response.setStatus(vehicle.getStatus());
        response.setCreatedAt(vehicle.getCreatedAt());
        response.setUpdatedAt(vehicle.getUpdatedAt());
        return response;
    }
}
