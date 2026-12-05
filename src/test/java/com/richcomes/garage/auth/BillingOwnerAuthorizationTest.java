package com.richcomes.garage.auth;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.security.BillingOwnerAuthorization;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BillingOwnerAuthorizationTest {
    private static final UUID EMPLOYEE = UUID.fromString("00000000-0000-0000-0000-000000000007");
    private static final Set<String> ACTIONS = Set.of("billing:read", "billing:create",
            "billing:issue", "billing:cancel", "payment:create", "payment:read");

    private UsernamePasswordAuthenticationToken auth(Long id, UUID employee, Long customer,
            Set<String> roles, Set<String> permissions, Set<String> authorities) {
        var principal = new AccountPrincipal(id, employee, "synthetic.owner", roles, permissions, customer);
        return UsernamePasswordAuthenticationToken.authenticated(principal, null,
                authorities.stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test void ownerWithExactPermissionCanPerformOnlyThatAction() {
        for (String action : ACTIONS) {
            var authentication = auth(42L, EMPLOYEE, null, Set.of("OWNER"), Set.of(action), Set.of(action));
            for (String other : ACTIONS) {
                assertEquals(action.equals(other), BillingOwnerAuthorization.permits(authentication, other),
                        action + " must not imply " + other);
            }
        }
    }

    @Test void unsupportedActionsRemainDeniedEvenWithMatchingGrant() {
        for (String action : List.of("billing:calculate", "billing:*", "payment:reverse",
                "payment:refund", "ledger:adjust", "billing:cancel-issued", "BILLING:READ", "")) {
            assertFalse(BillingOwnerAuthorization.permits(
                    auth(42L, EMPLOYEE, null, Set.of("OWNER"), Set.of(action),
                            action.isBlank() ? Set.of() : Set.of(action)), action));
        }
        assertFalse(BillingOwnerAuthorization.permits(
                auth(42L, EMPLOYEE, null, Set.of("OWNER"), ACTIONS, ACTIONS), null));
    }

    @Test void roleMixesAndNonOwnersCannotUseFinancialActions() {
        for (var roles : List.of(Set.of("CASHIER"), Set.of("ADMIN"), Set.of("CUSTOMER"),
                Set.of("OWNER", "CASHIER"), Set.of("OWNER", "ADMIN"),
                Set.of("OWNER", "CUSTOMER"), Set.<String>of())) {
            for (String action : ACTIONS) {
                assertFalse(BillingOwnerAuthorization.permits(
                        auth(42L, EMPLOYEE, null, roles, ACTIONS, ACTIONS), action));
            }
        }
    }

    @Test void requiresValidStaffIdentity() {
        for (Long id : List.of(0L, -1L)) {
            assertFalse(BillingOwnerAuthorization.permits(
                    auth(id, EMPLOYEE, null, Set.of("OWNER"), ACTIONS, ACTIONS), "payment:create"));
        }
        assertFalse(BillingOwnerAuthorization.permits(
                auth(null, EMPLOYEE, null, Set.of("OWNER"), ACTIONS, ACTIONS), "payment:create"));
        assertFalse(BillingOwnerAuthorization.permits(
                auth(42L, null, null, Set.of("OWNER"), ACTIONS, ACTIONS), "payment:create"));
        assertFalse(BillingOwnerAuthorization.permits(
                auth(42L, EMPLOYEE, 99L, Set.of("OWNER"), ACTIONS, ACTIONS), "payment:create"));
    }

    @Test void bothEffectivePermissionAndMatchingAuthorityAreRequired() {
        assertFalse(BillingOwnerAuthorization.permits(
                auth(42L, EMPLOYEE, null, Set.of("OWNER"), ACTIONS, Set.of()), "payment:create"));
        assertFalse(BillingOwnerAuthorization.permits(
                auth(42L, EMPLOYEE, null, Set.of("OWNER"), Set.of(), ACTIONS), "payment:create"));
        assertFalse(BillingOwnerAuthorization.permits(
                auth(42L, EMPLOYEE, null, Set.of("OWNER"), Set.of("billing:*"), Set.of("billing:*")),
                "billing:read"));
    }

    @Test void nullUnauthenticatedAndForeignPrincipalsFailClosed() {
        assertFalse(BillingOwnerAuthorization.permits(null, "billing:read"));
        assertFalse(BillingOwnerAuthorization.permits(
                UsernamePasswordAuthenticationToken.unauthenticated("anonymous", null), "billing:read"));
        assertFalse(BillingOwnerAuthorization.permits(
                UsernamePasswordAuthenticationToken.authenticated("foreign", null,
                        List.of(new SimpleGrantedAuthority("billing:read"))), "billing:read"));
        var principal = new AccountPrincipal(42L, EMPLOYEE, "synthetic.owner", Set.of("OWNER"), ACTIONS);
        assertFalse(BillingOwnerAuthorization.permits(
                UsernamePasswordAuthenticationToken.unauthenticated(principal, null), "billing:read"));
    }
}
