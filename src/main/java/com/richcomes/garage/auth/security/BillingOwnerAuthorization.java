package com.richcomes.garage.auth.security;

import org.springframework.security.core.Authentication;

import java.util.Set;

/**
 * Proposed OWNER-only billing policy. Deliberately not wired into SecurityConfig:
 * release activation requires approved permission seeds and financial acceptance.
 * The principal must come from the existing trusted JWT authentication converter.
 */
public final class BillingOwnerAuthorization {
    private static final Set<String> OWNER_ROLES = Set.of("OWNER");
    private static final Set<String> SUPPORTED_ACTIONS = Set.of(
            "billing:read", "billing:create", "billing:issue", "billing:cancel",
            "payment:create", "payment:read");

    private BillingOwnerAuthorization() {}

    public static boolean permits(Authentication authentication, String action) {
        if (action == null || !SUPPORTED_ACTIONS.contains(action)
                || authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AccountPrincipal principal)
                || principal.accountId() == null || principal.accountId() <= 0
                || principal.employeeId() == null || principal.customerId() != null
                || !OWNER_ROLES.equals(principal.roles())
                || !principal.permissions().contains(action)) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> action.equals(authority.getAuthority()));
    }
}
