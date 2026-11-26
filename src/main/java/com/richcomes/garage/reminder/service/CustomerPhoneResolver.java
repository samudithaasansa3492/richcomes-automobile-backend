package com.richcomes.garage.reminder.service;

/**
 * F2 Integration: Member 02 -> Member 06.
 *
 * Resolves verified customer contact information
 * with notification consent checks.
 *
 * Required customer information:
 *
 * - Customer status
 * - Mobile number
 * - Email address
 * - Mobile verification status
 * - Email verification status
 * - SMS consent
 * - Email consent
 *
 * Consent and verification must default to false.
 *
 * Never returns unverified or non-consenting contacts.
 * Unexpected system failures must propagate to the caller.
 */
public interface CustomerPhoneResolver {

    /**
     * Resolves a verified SMS phone number.
     *
     * Returns null when:
     * - Customer ID is invalid
     * - Customer does not exist
     * - Customer is inactive
     * - Mobile number is missing or invalid
     * - Mobile number is not verified
     * - SMS consent is not provided
     *
     * @param customerId the customer identifier
     * @return eligible mobile number or null
     */
    String phoneForCustomer(Long customerId);

    /**
     * Resolves a verified email address.
     *
     * Returns null when:
     * - Customer ID is invalid
     * - Customer does not exist
     * - Customer is inactive
     * - Email address is missing or invalid
     * - Email address is not verified
     * - Email consent is not provided
     *
     * @param customerId the customer identifier
     * @return eligible email address or null
     */
    String emailForCustomer(Long customerId);
}
