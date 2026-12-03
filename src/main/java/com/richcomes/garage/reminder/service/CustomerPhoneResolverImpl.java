package com.richcomes.garage.reminder.service;

import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.service.CustomerService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.regex.Pattern;

/**
 * F2 Integration: Member 02 -> Member 06.
 *
 * Resolves verified customer contact information
 * only when the customer is active and has provided
 * the relevant notification consent.
 */
@Component
@Transactional(readOnly = true)
public class CustomerPhoneResolverImpl
        implements CustomerPhoneResolver {

    private static final Logger log =
            LoggerFactory.getLogger(
                    CustomerPhoneResolverImpl.class
            );

    // =====================================================
    // CONTACT FORMAT VALIDATION
    // =====================================================

    private static final Pattern MOBILE_PATTERN =
            Pattern.compile(
                    "^(?:\\+94|0)7[0-9]{8}$"
            );

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile(
                    "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
            );

    private final CustomerService customerService;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public CustomerPhoneResolverImpl(
            CustomerService customerService) {

        this.customerService = customerService;
    }

    // =====================================================
    // F2 - RESOLVE VERIFIED MOBILE NUMBER
    // =====================================================

    @Override
    public String phoneForCustomer(Long customerId) {

        Customer customer =
                findActiveCustomer(customerId);

        if (customer == null) {
            return null;
        }

        // Check mobile verification.

        if (!customer.isMobileVerified()) {

            log.debug(
                    "Customer {} mobile is not verified",
                    customerId
            );

            return null;
        }

        // Check SMS consent.

        if (!customer.isSmsConsent()) {

            log.debug(
                    "Customer {} has not provided SMS consent",
                    customerId
            );

            return null;
        }

        String mobile =
                customer.getMobile();

        if (mobile == null || mobile.isBlank()) {

            log.debug(
                    "Customer {} has no mobile number",
                    customerId
            );

            return null;
        }

        String normalizedMobile =
                mobile.trim();

        if (!MOBILE_PATTERN
                .matcher(normalizedMobile)
                .matches()) {

            log.warn(
                    "Customer {} has an invalid mobile format",
                    customerId
            );

            return null;
        }

        log.debug(
                "Verified SMS contact resolved for customer {}",
                customerId
        );

        return normalizedMobile;
    }

    // =====================================================
    // F2 / B06 - RESOLVE VERIFIED EMAIL ADDRESS
    // =====================================================

    public String emailForCustomer(Long customerId) {

        Customer customer =
                findActiveCustomer(customerId);

        if (customer == null) {
            return null;
        }

        // Check email verification.

        if (!customer.isEmailVerified()) {

            log.debug(
                    "Customer {} email is not verified",
                    customerId
            );

            return null;
        }

        // Check email notification consent.

        if (!customer.isEmailConsent()) {

            log.debug(
                    "Customer {} has not provided email consent",
                    customerId
            );

            return null;
        }

        String email =
                customer.getEmail();

        if (email == null || email.isBlank()) {

            log.debug(
                    "Customer {} has no email address",
                    customerId
            );

            return null;
        }

        String normalizedEmail =
                email.trim();

        if (!EMAIL_PATTERN
                .matcher(normalizedEmail)
                .matches()) {

            log.warn(
                    "Customer {} has an invalid email format",
                    customerId
            );

            return null;
        }

        log.debug(
                "Verified email contact resolved for customer {}",
                customerId
        );

        return normalizedEmail;
    }

    // =====================================================
    // SHARED CUSTOMER LOOKUP
    // =====================================================

    private Customer findActiveCustomer(Long customerId) {

        if (customerId == null || customerId <= 0) {

            log.debug(
                    "Invalid customer ID supplied"
            );

            return null;
        }

        Customer customer;

        try {

            customer =
                    customerService.getCustomerEntityById(
                            customerId
                    );

        } catch (ResponseStatusException exception) {

            // Missing customer is an expected condition.

            if (exception.getStatusCode()
                    .equals(HttpStatus.NOT_FOUND)) {

                log.debug(
                        "Customer {} was not found",
                        customerId
                );

                return null;
            }

            // Unexpected service failures must not be hidden.

            throw exception;
        }

        if (customer == null) {

            log.debug(
                    "Customer {} was not found",
                    customerId
            );

            return null;
        }

        if (customer.getStatus()
                != CustomerStatus.ACTIVE) {

            log.debug(
                    "Customer {} is not active",
                    customerId
            );

            return null;
        }

        return customer;
    }
}
