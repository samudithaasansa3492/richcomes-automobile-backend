
package com.richcomes.garage.customer.service;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.hibernate.exception.ConstraintViolationException;
import com.richcomes.garage.auth.service.CustomerSuspensionSecurityService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.richcomes.garage.audit.service.AuditLogService;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@Transactional
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final CustomerContactSecurityService contactSecurity;
    private final CustomerSuspensionSecurityService suspensionSecurity;
    private final AuditLogService auditLogService;

    public CustomerService(
            CustomerRepository customerRepository,
            CustomerContactSecurityService contactSecurity,
            CustomerSuspensionSecurityService suspensionSecurity,
            AuditLogService auditLogService) {

        this.customerRepository = customerRepository;
        this.contactSecurity = contactSecurity;
        this.suspensionSecurity = suspensionSecurity;
        this.auditLogService = auditLogService;
    }

    public CustomerResponse createCustomer(CustomerCreateRequest request) {

        if (request == null || request.getCustomerType() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer type is required"
            );
        }

        Customer customer = new Customer();

        customer.setCustomerType(request.getCustomerType());
        customer.setName(request.getName().trim());
        customer.setAddress(request.getAddress().trim());
        customer.setMobile(request.getMobile().trim());
        customer.setOfficeNumber(normalizeOptional(request.getOfficeNumber()));
        customer.setEmail(normalizeOptional(request.getEmail()));
        customer.setCity(request.getCity().trim());
        customer.setVatNumber(normalizeOptional(request.getVatNumber()));
        customer.setCreditLimit(request.getCreditLimit());
        customer.setStatus(CustomerStatus.ACTIVE);

        if (request.getCustomerType() == CustomerType.PERSONAL) {

            if (request.getNic() == null || request.getNic().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "NIC is required for personal customers"
                );
            }

            String normalizedNic = request.getNic()
                    .trim()
                    .toUpperCase(Locale.ROOT);

            if (customerRepository.existsByNic(normalizedNic)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Customer with this NIC already exists"
                );
            }

            customer.setNic(normalizedNic);

        } else if (request.getCustomerType() == CustomerType.COMPANY) {

            customer.setNic(null);
        }

        try {
                Customer savedCustomer =
                        customerRepository.saveAndFlush(customer);

                return mapToResponse(savedCustomer);

            } catch (DataIntegrityViolationException exception) {

                if (isDuplicateNicViolation(exception)) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Customer with this NIC already exists"
                    );
                }

                throw exception;
            }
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CustomerResponse updateCustomer(
            Long id,
            CustomerUpdateRequest request,
            AccountPrincipal actor) {

        // Authorize the authenticated OWNER.
        if (actor == null
                || actor.accountId() == null
                || actor.accountId() <= 0
                || !actor.roles().contains("OWNER")
                || actor.roles().contains("ADMIN")
                || !actor.permissions().contains("customer:manage")) {

            throw new AccessDeniedException(
                    "Authorized OWNER required for customer update"
            );
        }

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer update data is required"
            );
        }

        // Lock the customer before reading or modifying contacts.
        Customer customer = customerRepository.lockById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Customer not found"
                        )
                );

        // Determine the effective new email.
        // Null request value means retain the existing email.
        String effectiveNewEmail = request.getEmail() == null
                ? customer.getEmail()
                : normalizeOptional(request.getEmail());

        boolean emailChanged = !Objects.equals(
                normalizeEmail(customer.getEmail()),
                normalizeEmail(effectiveNewEmail)
        );

        // Invalidate previous authentication identity
        // before modifying the customer's email.
        if (emailChanged) {
            contactSecurity.invalidateBeforeEmailChange(
                    customer,
                    effectiveNewEmail,
                    actor
            );
        }

        if (request.getName() != null) {

            if (request.getName().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Name cannot be empty"
                );
            }

            customer.setName(request.getName().trim());
        }

        if (request.getAddress() != null) {

            if (request.getAddress().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Address cannot be empty"
                );
            }

            customer.setAddress(request.getAddress().trim());
        }

        // Reset mobile verification and SMS consent
        // only when the mobile number genuinely changes.
        if (request.getMobile() != null) {

            if (request.getMobile().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Mobile number cannot be empty"
                );
            }

            String newMobile = request.getMobile().trim();

            if (!Objects.equals(newMobile, customer.getMobile())) {

                customer.setMobile(newMobile);
                customer.setMobileVerified(false);
                customer.setSmsConsent(false);
            }
        }

        if (request.getOfficeNumber() != null) {

            customer.setOfficeNumber(
                    normalizeOptional(request.getOfficeNumber())
            );
        }

        // Reset email verification and consent
        // only when the normalized email genuinely changes.
        if (emailChanged) {

            customer.setEmail(effectiveNewEmail);
            customer.setEmailVerified(false);
            customer.setEmailConsent(false);
        }

        if (request.getCity() != null) {

            if (request.getCity().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "City cannot be empty"
                );
            }

            customer.setCity(request.getCity().trim());
        }

        if (request.getVatNumber() != null) {

            customer.setVatNumber(
                    normalizeOptional(request.getVatNumber())
            );
        }

        if (request.getCreditLimit() != null) {

            customer.setCreditLimit(request.getCreditLimit());
        }

        Customer updatedCustomer = customerRepository.save(customer);

        return mapToResponse(updatedCustomer);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CustomerResponse suspendCustomer(
            Long id,
            AccountPrincipal actor) {

        // 1. Authorize OWNER
        if (actor == null
                || actor.accountId() == null
                || actor.accountId() <= 0
                || actor.customerId() != null
                || actor.roles() == null
                || !actor.roles().contains("OWNER")
                || actor.roles().contains("ADMIN")
                || actor.roles().contains("CUSTOMER")
                || actor.permissions() == null
                || !actor.permissions().contains("customer:manage")) {

            throw new AccessDeniedException(
                    "Authorized OWNER required for customer suspension"
            );
        }

        // 2. Lock customer
        Customer customer = lockCustomerById(id);

        // 3. Prevent duplicate suspension and audit
        if (customer.getStatus() == CustomerStatus.SUSPENDED) {
            return mapToResponse(customer);
        }

        // 4. Revoke customer JWT tokens
        suspensionSecurity.revokeForCustomerSuspension(
                customer,
                actor
        );

        // 5. Update customer status
        customer.setStatus(CustomerStatus.SUSPENDED);

        Customer updatedCustomer = customerRepository.save(customer);

        // 6. Record business audit in the same transaction
        auditLogService.logEvent(
                actor.accountId(),
                "CUSTOMER_SUSPENDED",
                "CUSTOMER",
                updatedCustomer.getId(),
                "ACTIVE",
                "SUSPENDED",
                "Customer suspended by authorized OWNER",
                null
        );

        return mapToResponse(updatedCustomer);
    }


    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CustomerResponse activateCustomer(
            Long id,
            AccountPrincipal actor) {

        // 1. Authorize trusted OWNER before locking.
        if (actor == null
                || actor.accountId() == null
                || actor.accountId() <= 0
                || actor.customerId() != null
                || actor.roles() == null
                || !actor.roles().contains("OWNER")
                || actor.roles().contains("ADMIN")
                || actor.roles().contains("CUSTOMER")
                || actor.permissions() == null
                || !actor.permissions().contains("customer:manage")) {

            throw new AccessDeniedException(
                    "Authorized OWNER required for customer reactivation"
            );
        }

        // 2. Acquire pessimistic write lock and read current status.
        Customer customer = lockCustomerById(id);

        // 3. Revoke credentials and validate status.
        // The helper handles already ACTIVE customers as a no-op.
        suspensionSecurity.revokeForCustomerReactivation(
                customer,
                actor
        );

        // 4. Prevent duplicate activation and audit.
        if (customer.getStatus() == CustomerStatus.ACTIVE) {
            return mapToResponse(customer);
        }

        // 5. Change customer status.
        customer.setStatus(CustomerStatus.ACTIVE);

        Customer updatedCustomer =
                customerRepository.save(customer);

        // 6. Persist mandatory business audit.
        auditLogService.logEvent(
                actor.accountId(),
                "CUSTOMER_ACTIVATED",
                "CUSTOMER",
                updatedCustomer.getId(),
                "SUSPENDED",
                "ACTIVE",
                "Customer reactivated by authorized OWNER",
                null
        );

        // 7. Return updated customer.
        return mapToResponse(updatedCustomer);
    }


    private Customer lockCustomerById(Long id) {
        return customerRepository.lockById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Customer not found"
                        )
                );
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

    private boolean isDuplicateNicViolation(Throwable exception) {

        Throwable current = exception;

        while (current != null) {

            if (current instanceof ConstraintViolationException violation) {

                return "23505".equals(violation.getSQLState())
                        && "customers_nic_key".equalsIgnoreCase(
                                violation.getConstraintName()
                        );
            }

            current = current.getCause();
        }

        return false;
    }

    // Match Member 01's email normalization policy.
    private String normalizeEmail(String email) {

        if (email == null || email.isBlank()) {
            return null;
        }

        return email.strip().toLowerCase(Locale.ROOT);
    }

    private CustomerResponse mapToResponse(Customer customer) {

        CustomerResponse response = new CustomerResponse();

        response.setId(customer.getId());
        response.setCustomerType(customer.getCustomerType());
        response.setName(customer.getName());
        response.setNic(customer.getNic());
        response.setAddress(customer.getAddress());
        response.setMobile(customer.getMobile());
        response.setOfficeNumber(customer.getOfficeNumber());
        response.setEmail(customer.getEmail());
        response.setCity(customer.getCity());
        response.setVatNumber(customer.getVatNumber());
        response.setCreditLimit(customer.getCreditLimit());
        response.setStatus(customer.getStatus());
        response.setCreatedAt(customer.getCreatedAt());
        response.setUpdatedAt(customer.getUpdatedAt());

        return response;
    }
}
