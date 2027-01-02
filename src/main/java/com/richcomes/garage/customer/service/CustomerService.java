
package com.richcomes.garage.customer.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import com.richcomes.garage.auth.service.CustomerSuspensionSecurityService;
import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.repository.CustomerRepository;
import jakarta.persistence.criteria.Predicate;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class CustomerService {

    private static final String CUSTOMER_CODE_PREFIX = "CUS-";
    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern NIC_PATTERN =
            Pattern.compile("^(?:\\d{9}[VvXx]|\\d{12})$");

    private final CustomerRepository customerRepository;
    private final CustomerContactSecurityService customerContactSecurityService;
    private final CustomerSuspensionSecurityService suspensionSecurity;
    private final AuditLogService auditLogService;

    public CustomerService(
            CustomerRepository customerRepository,
            CustomerContactSecurityService customerContactSecurityService,
            CustomerSuspensionSecurityService suspensionSecurity,
            AuditLogService auditLogService) {

        this.customerRepository = customerRepository;
        this.customerContactSecurityService = customerContactSecurityService;
        this.suspensionSecurity = suspensionSecurity;
        this.auditLogService = auditLogService;
    }

    public CustomerResponse createCustomer(CustomerCreateRequest request) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer data is required"
            );
        }

        Customer customer = new Customer();

        customer.setName(request.getName().trim());
        customer.setAddress(request.getAddress().trim());
        customer.setMobile(request.getMobile().trim());
        customer.setOfficeNumber(normalizeOptional(request.getOfficeNumber()));
        customer.setEmail(normalizeEmail(request.getEmail()));
        customer.setVatNumber(normalizeOptional(request.getVatNumber()));
        customer.setCreditLimit(request.getCreditLimit());
        customer.setStatus(CustomerStatus.ACTIVE);

        String nic = normalizeNic(request.getNic());
        if (nic != null) {
            if (customerRepository.existsByNic(nic)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Customer with this NIC already exists"
                );
            }
            customer.setNic(nic);
        }

        Customer savedCustomer;
        try {
            savedCustomer = customerRepository.saveAndFlush(customer);
        } catch (DataIntegrityViolationException exception) {
            throw nicConflictOrOriginal(exception, nic);
        }

        return mapToResponse(savedCustomer);
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> getAllCustomers() {

        return customerRepository.findAll()
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomerById(Long id) {

        Customer customer = findCustomerById(id);

        return mapToResponse(customer);
    }

    @Transactional(readOnly = true)
    public Customer getCustomerEntityById(Long id) {

        return findCustomerById(id);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomerByNic(String nic) {

        if (nic == null || nic.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "NIC is required"
            );
        }

        String normalizedNic = nic
                .trim()
                .toUpperCase(Locale.ROOT);

        Customer customer = customerRepository
                .findByNic(normalizedNic)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Customer not found"
                        )
                );

        return mapToResponse(customer);
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> searchCustomersByName(String name) {

        if (name == null || name.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer name is required"
            );
        }

        return customerRepository
                .findByNameContainingIgnoreCase(name.trim())
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> searchCustomers(String query) {
        String term = normalizeOptional(query);
        if (term == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Customer search query is required");
        }

        if (term.regionMatches(true, 0, CUSTOMER_CODE_PREFIX, 0, CUSTOMER_CODE_PREFIX.length())) {
            return searchByCustomerCode(term);
        }

        if (term.matches("[0-9]+")) {
            return customerRepository.findByNameContainingIgnoreCaseOrMobileContaining(term, term)
                    .stream()
                    .map(this::mapToResponse)
                    .toList();
        }

        return searchCustomersByName(term);
    }

    @Transactional(readOnly = true)
    public Page<CustomerResponse> searchCustomers(
            String query,
            String status,
            int page,
            int size) {

        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be zero or greater and size must be between 1 and 100"
            );
        }

        CustomerStatus statusFilter;
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) {
            statusFilter = null;
        } else {
            try {
                statusFilter = CustomerStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Status must be ALL, ACTIVE, or SUSPENDED"
                );
            }
        }

        String term = normalizeOptional(query);
        Specification<Customer> specification = (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (statusFilter != null) {
                predicates.add(builder.equal(root.get("status"), statusFilter));
            }

            if (term != null) {
                if (term.regionMatches(true, 0, CUSTOMER_CODE_PREFIX, 0, CUSTOMER_CODE_PREFIX.length())) {
                    Long id = parseExactCustomerCode(term);
                    if (id == null) {
                        return builder.disjunction();
                    }
                    predicates.add(builder.equal(root.get("id"), id));
                } else {
                    String searchTerm = term.toLowerCase(Locale.ROOT);
                    String escapedName = escapeLike(searchTerm);
                    String escapedMobile = escapeLike(term);
                    predicates.add(builder.or(
                            builder.like(builder.lower(root.get("name")), "%" + escapedName + "%", '\\'),
                            builder.like(root.get("mobile"), "%" + escapedMobile + "%", '\\')
                    ));
                }
            }

            return builder.and(predicates.toArray(Predicate[]::new));
        };

        PageRequest pageRequest = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        return customerRepository.findAll(specification, pageRequest)
                .map(this::mapToResponse);
    }

    private List<CustomerResponse> searchByCustomerCode(String code) {
        String idPart = code.substring(CUSTOMER_CODE_PREFIX.length());
        if (!idPart.matches("[0-9]{3,19}")) {
            return List.of();
        }

        long id;
        try {
            id = Long.parseLong(idPart);
        } catch (NumberFormatException exception) {
            return List.of();
        }

        if (id == 0) {
            return List.of();
        }

        return customerRepository.findById(id)
                .filter(customer -> code.equalsIgnoreCase(customer.getCustomerCode()))
                .map(this::mapToResponse)
                .stream()
                .toList();
    }

    public CustomerResponse updateCustomer(
            Long id,
            CustomerUpdateRequest request,
            AccountPrincipal actor) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer update data is required"
            );
        }

        Customer customer = findCustomerForUpdate(id);

        if (request.nameProvided()) {
            if (request.getName() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name cannot be empty");
            }

            if (request.getName().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Name cannot be empty"
                );
            }

            customer.setName(request.getName().trim());
        }

        if (request.addressProvided()) {
            if (request.getAddress() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Address cannot be empty");
            }

            if (request.getAddress().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Address cannot be empty"
                );
            }

            customer.setAddress(request.getAddress().trim());
        }

        String newMobile = normalizeOptional(request.getMobile());
        if (request.mobileProvided() && newMobile == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mobile number cannot be empty"
            );
        }

        if (request.emailProvided()) {

            String newEmail = normalizeEmail(request.getEmail());

            if (!Objects.equals(
                    normalizeEmail(customer.getEmail()),
                    normalizeEmail(newEmail))) {

                customerContactSecurityService.invalidateBeforeEmailChange(
                        customer,
                        newEmail,
                        actor
                );

                customer.setEmail(newEmail);
                customer.setEmailVerified(false);
                customer.setEmailConsent(false);
            }
        }

        if (newMobile != null && !newMobile.equals(customer.getMobile())) {
            customer.setMobile(newMobile);
            customer.setMobileVerified(false);
            customer.setSmsConsent(false);
        }

        if (request.officeNumberProvided()) {
            customer.setOfficeNumber(
                    normalizeOptional(request.getOfficeNumber())
            );
        }

        if (request.vatNumberProvided()) {
            customer.setVatNumber(
                    normalizeOptional(request.getVatNumber())
            );
        }

        if (request.creditLimitProvided()) {
            customer.setCreditLimit(request.getCreditLimit());
        }

        if (request.nicProvided()) {
            String normalizedNic = normalizeNic(request.getNic());
            if (normalizedNic != null
                    && !normalizedNic.equals(customer.getNic())
                    && customerRepository.existsByNicAndIdNot(normalizedNic, customer.getId())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Customer with this NIC already exists"
                );
            }
            customer.setNic(normalizedNic);
        }

        Customer updatedCustomer;
        try {
            updatedCustomer = customerRepository.saveAndFlush(customer);
        } catch (DataIntegrityViolationException exception) {
            throw nicConflictOrOriginal(exception, customer.getNic());
        }

        return mapToResponse(updatedCustomer);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CustomerResponse suspendCustomer(Long id, AccountPrincipal actor) {
        return updateStatus(id, CustomerStatus.SUSPENDED, actor);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CustomerResponse activateCustomer(Long id, AccountPrincipal actor) {
        return updateStatus(id, CustomerStatus.ACTIVE, actor);
    }

    private CustomerResponse updateStatus(Long id, CustomerStatus status, AccountPrincipal actor) {
        if (actor == null || actor.accountId() == null || actor.accountId() <= 0
                || actor.customerId() != null || !actor.roles().contains("OWNER")
                || actor.roles().contains("ADMIN") || actor.roles().contains("CUSTOMER")
                || !actor.permissions().contains("customer:manage")) {
            throw new AccessDeniedException("Authorized OWNER required for customer status change");
        }

        Customer customer = findCustomerForUpdate(id);
        CustomerStatus previousStatus = customer.getStatus();
        if (previousStatus == status) {
            return mapToResponse(customer);
        }

        boolean suspending = status == CustomerStatus.SUSPENDED;
        if (suspending) {
            suspensionSecurity.revokeForCustomerSuspension(customer, actor);
        } else {
            suspensionSecurity.revokeForCustomerReactivation(customer, actor);
        }

        customer.setStatus(status);
        Customer savedCustomer = customerRepository.save(customer);
        auditLogService.logEvent(
                actor.accountId(),
                suspending ? "CUSTOMER_SUSPENDED" : "CUSTOMER_ACTIVATED",
                "CUSTOMER",
                savedCustomer.getId(),
                previousStatus.name(),
                status.name(),
                suspending ? "Customer suspended by authorized OWNER" : "Customer reactivated by authorized OWNER",
                null
        );
        return mapToResponse(savedCustomer);
    }

    private Customer findCustomerForUpdate(Long id) {
        return customerRepository.lockById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Customer not found"
                ));
    }

    private Customer findCustomerById(Long id) {

        return customerRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Customer not found"
                        )
                );
    }

    private String normalizeOptional(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

    private String normalizeNic(String value) {
        String normalized = normalizeOptional(value);
        if (normalized == null) {
            return null;
        }

        normalized = normalized.toUpperCase(Locale.ROOT);
        if (!NIC_PATTERN.matcher(normalized).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Sri Lankan NIC format"
            );
        }
        return normalized;
    }

    private String normalizeEmail(String value) {

        String normalized = normalizeOptional(value);

        return normalized == null
                ? null
                : normalized.toLowerCase(Locale.ROOT);
    }

    private RuntimeException nicConflictOrOriginal(
            DataIntegrityViolationException exception,
            String normalizedNic) {

        if (normalizedNic != null
                && isNicUniquenessViolation(exception)) {
            return new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Customer with this NIC already exists"
            );
        }
        return exception;
    }

    private boolean isNicUniquenessViolation(DataIntegrityViolationException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                if (!isNamedNicConstraint(violation.getConstraintName())) {
                    return false;
                }
                for (SQLException sql = violation.getSQLException(); sql != null; sql = sql.getNextException()) {
                    if (sql.getSQLState() != null) {
                        return "23505".equals(sql.getSQLState());
                    }
                }
                return violation.getKind() == ConstraintKind.UNIQUE;
            }
        }
        return false;
    }

    private boolean isNamedNicConstraint(String constraintName) {
        return "uk_customers_nic".equals(constraintName)
                || "customers_nic_key".equals(constraintName)
                || "uk_customer_nic".equals(constraintName)
                || "customers_nic_unique".equals(constraintName)
                || "customer_nic_unique".equals(constraintName);
    }

    private String escapeLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private Long parseExactCustomerCode(String code) {
        if (!code.regionMatches(true, 0, CUSTOMER_CODE_PREFIX, 0, CUSTOMER_CODE_PREFIX.length())) {
            return null;
        }
        String idPart = code.substring(CUSTOMER_CODE_PREFIX.length());
        if (!idPart.matches("[0-9]{3,19}")) {
            return null;
        }
        try {
            long id = Long.parseLong(idPart);
            if (id > 0
                    && String.format(Locale.ROOT, "CUS-%03d", id)
                    .equalsIgnoreCase(code.trim())) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            return null;
        }
        return null;
    }

    private CustomerResponse mapToResponse(Customer customer) {

        CustomerResponse response = new CustomerResponse();

        response.setId(customer.getId());
        response.setCustomerCode(customer.getCustomerCode());
        response.setName(customer.getName());
        response.setNic(customer.getNic());
        response.setAddress(customer.getAddress());
        response.setMobile(customer.getMobile());
        response.setOfficeNumber(customer.getOfficeNumber());
        response.setEmail(customer.getEmail());
        response.setVatNumber(customer.getVatNumber());
        response.setCreditLimit(customer.getCreditLimit());
        response.setStatus(customer.getStatus());
        response.setCreatedAt(customer.getCreatedAt());
        response.setUpdatedAt(customer.getUpdatedAt());

        return response;
    }
}
