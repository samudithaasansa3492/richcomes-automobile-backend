
package com.richcomes.garage.customer.service;

import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class CustomerService {

    private static final String CUSTOMER_CODE_PREFIX = "CUS-";

    private final CustomerRepository customerRepository;
    private final CustomerContactSecurityService customerContactSecurityService;

    public CustomerService(
            CustomerRepository customerRepository,
            CustomerContactSecurityService customerContactSecurityService) {

        this.customerRepository = customerRepository;
        this.customerContactSecurityService = customerContactSecurityService;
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
        customer.setEmail(normalizeOptional(request.getEmail()));
        customer.setVatNumber(normalizeOptional(request.getVatNumber()));
        customer.setCreditLimit(request.getCreditLimit());
        customer.setStatus(CustomerStatus.ACTIVE);

        String nic = normalizeOptional(request.getNic());
        if (nic != null) {
            String normalizedNic = nic.toUpperCase(Locale.ROOT);
            if (customerRepository.existsByNic(normalizedNic)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Customer with this NIC already exists"
                );
            }

            customer.setNic(normalizedNic);
        }

        Customer savedCustomer = customerRepository.save(customer);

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

        Customer customer = customerRepository.lockById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Customer not found"
                ));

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

        if (request.getMobile() != null) {

            if (request.getMobile().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Mobile number cannot be empty"
                );
            }

            String newMobile = request.getMobile().trim();

            if (!newMobile.equals(customer.getMobile())) {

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

        if (request.getEmail() != null) {

            String newEmail = normalizeOptional(request.getEmail());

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

    public CustomerResponse suspendCustomer(Long id) {

        Customer customer = findCustomerById(id);

        customer.setStatus(CustomerStatus.SUSPENDED);

        Customer updatedCustomer = customerRepository.save(customer);

        return mapToResponse(updatedCustomer);
    }

    public CustomerResponse activateCustomer(Long id) {

        Customer customer = findCustomerById(id);

        customer.setStatus(CustomerStatus.ACTIVE);

        Customer updatedCustomer = customerRepository.save(customer);

        return mapToResponse(updatedCustomer);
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
    private String normalizeEmail(String value) {

        String normalized = normalizeOptional(value);

        return normalized == null
                ? null
                : normalized.toLowerCase(Locale.ROOT);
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
