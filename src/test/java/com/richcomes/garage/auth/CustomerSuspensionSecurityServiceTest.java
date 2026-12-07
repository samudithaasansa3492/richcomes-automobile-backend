package com.richcomes.garage.auth;

import com.richcomes.garage.auth.config.JwtConfig;
import com.richcomes.garage.auth.config.JwtSettings;
import com.richcomes.garage.auth.entity.Role;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.recovery.RecoveryChallengeRepository;
import com.richcomes.garage.auth.recovery.SecurityAuditEvent;
import com.richcomes.garage.auth.recovery.SecurityAuditRepository;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountJwtAuthenticationConverter;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.auth.service.CustomerSuspensionSecurityService;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerSuspensionSecurityServiceTest {
    @Mock UserAccountRepository accounts;
    @Mock RecoveryChallengeRepository challenges;
    @Mock SecurityAuditRepository audit;
    @Mock EntityManager manager;
    private final Instant now = JwtTokenTest.NOW;
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final AccountPrincipal owner = new AccountPrincipal(51L, null, "owner.one",
            Set.of("OWNER"), Set.of("customer:manage"));
    private Customer customer;
    private UserAccount account;
    private CustomerSuspensionSecurityService service;

    @BeforeEach void init() {
        service = new CustomerSuspensionSecurityService(accounts, challenges, audit, manager, clock);
        customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", 7L);
        customer.setEmail("old@example.invalid");
        customer.setEmailVerified(true);
        customer.setEmailConsent(true);
        account = UserAccount.customer(customer, "customer.one", "initial-placeholder",
                new Role("CUSTOMER", "Customer"));
        ReflectionTestUtils.setField(account, "id", 42L);
        account.recordCustomerIdentityProof(51L, "CASE-00123", customer.getEmail(), now);
        account.setCustomerInitialPassword("old-password-hash", now);
        account.verifyRecoveryEmail("recovery@example.invalid");
        account.recordRecoveryDelivery(now);
        account.enable();
    }

    private void locked() {
        when(manager.contains(customer)).thenReturn(true);
        when(manager.getLockMode(customer)).thenReturn(LockModeType.PESSIMISTIC_WRITE);
    }

    private void linked() {
        locked();
        when(accounts.lockByCustomerId(7L)).thenReturn(Optional.of(account));
    }

    @Test void revokesTokensAndChallengesWithoutChangingVerifiedIdentity() {
        linked();
        long before = account.getCredentialVersion();
        service.revokeForCustomerSuspension(customer, owner);
        assertEquals(before + 1, account.getCredentialVersion());
        assertTrue(account.isEnabled());
        assertTrue(account.hasCustomerVerifiedIdentity());
        assertTrue(account.hasCustomerChosenPassword());
        assertEquals("old-password-hash", account.getPasswordHash());
        assertEquals("recovery@example.invalid", account.getRecoveryEmail());
        assertEquals(now, account.getRecoveryLastSentAt());
        assertTrue(customer.isEmailVerified());
        assertTrue(customer.isEmailConsent());
        assertEquals(CustomerStatus.ACTIVE, customer.getStatus()); // caller owns status
        var order = inOrder(accounts, manager, challenges, audit);
        order.verify(accounts).lockByCustomerId(7L);
        order.verify(manager).refresh(account, LockModeType.PESSIMISTIC_WRITE);
        order.verify(accounts).saveAndFlush(account);
        order.verify(challenges).deleteByAccountId(42L);
        order.verify(challenges).flush();
        order.verify(audit).saveAndFlush(argThat(event ->
                Long.valueOf(51L).equals(ReflectionTestUtils.getField(event, "actorId"))
                && Long.valueOf(42L).equals(ReflectionTestUtils.getField(event, "targetId"))
                && "CUSTOMER_SUSPENSION_TOKENS_REVOKED".equals(
                        ReflectionTestUtils.getField(event, "eventCode"))
                && now.equals(ReflectionTestUtils.getField(event, "occurredAt"))));
    }

    @Test void signedOldJwtRejectedAfterSuspensionAndReactivation() throws Exception {
        linked();
        when(accounts.findOneById(42L)).thenReturn(Optional.of(account));
        var config = new JwtConfig();
        var keys = JwtTokenTest.newKeys();
        var settings = new JwtSettings("https://test.invalid", "richcomes-api", null, null);
        var decoder = config.jwtDecoder(keys, settings, clock);
        var issuer = new AccessTokenService(config.jwtEncoder(keys), settings, clock);
        var converter = new AccountJwtAuthenticationConverter(accounts);
        var old = decoder.decode(issuer.issue(42L, account.getCredentialVersion()).accessToken());
        assertTrue(converter.convert(old).isAuthenticated());
        service.revokeForCustomerSuspension(customer, owner);
        customer.setStatus(CustomerStatus.SUSPENDED);
        assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(old));
        customer.setStatus(CustomerStatus.ACTIVE);
        assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(old));
        var fresh = decoder.decode(issuer.issue(42L, account.getCredentialVersion()).accessToken());
        assertTrue(converter.convert(fresh).isAuthenticated());
        account.disable();
        assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(fresh));
    }

    @Test void alreadySuspendedIsNoOp() {
        locked();
        customer.setStatus(CustomerStatus.SUSPENDED);
        long before = account.getCredentialVersion();
        service.revokeForCustomerSuspension(customer, owner);
        assertEquals(before, account.getCredentialVersion());
        verifyNoInteractions(accounts, challenges, audit);
    }

    @Test void noLinkedAccountRequiresNoAuthenticationWrites() {
        locked();
        when(accounts.lockByCustomerId(7L)).thenReturn(Optional.empty());
        service.revokeForCustomerSuspension(customer, owner);
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(challenges, audit);
    }

    @Test void disabledAccountStaysDisabled() {
        linked();
        account.disable();
        service.revokeForCustomerSuspension(customer, owner);
        assertFalse(account.isEnabled());
        assertTrue(account.hasCustomerVerifiedIdentity());
    }

    @Test void incompleteAccountDoesNotBecomeOnboarded() {
        linked();
        account.invalidateCustomerIdentityForEmailChange("unusable-placeholder");
        long before = account.getCredentialVersion();
        service.revokeForCustomerSuspension(customer, owner);
        assertFalse(account.isEnabled());
        assertFalse(account.hasCustomerVerifiedIdentity());
        assertFalse(account.hasCustomerChosenPassword());
        assertEquals(before + 1, account.getCredentialVersion());
    }

    @Test void unauthorizedActorsCannotRevoke() {
        var cashier = new AccountPrincipal(52L, null, "cashier.one",
                Set.of("CASHIER"), Set.of("customer:manage"));
        var mixed = new AccountPrincipal(53L, null, "admin.one",
                Set.of("OWNER", "ADMIN"), Set.of("customer:manage"));
        var noGrant = new AccountPrincipal(54L, null, "owner.two", Set.of("OWNER"), Set.of());
        assertThrows(AccessDeniedException.class, () -> service.revokeForCustomerSuspension(customer, null));
        assertThrows(AccessDeniedException.class, () -> service.revokeForCustomerSuspension(customer, cashier));
        assertThrows(AccessDeniedException.class, () -> service.revokeForCustomerSuspension(customer, mixed));
        assertThrows(AccessDeniedException.class, () -> service.revokeForCustomerSuspension(customer, noGrant));
        verifyNoInteractions(accounts, challenges, audit, manager);
    }

    @Test void unlockedCustomerCannotUseContract() {
        when(manager.contains(customer)).thenReturn(true);
        when(manager.getLockMode(customer)).thenReturn(LockModeType.NONE);
        assertThrows(IllegalStateException.class, () -> service.revokeForCustomerSuspension(customer, owner));
        verifyNoInteractions(accounts, challenges, audit);
    }

    @Test void mismatchedCustomerAccountFailsClosed() {
        linked();
        var different = new Customer();
        ReflectionTestUtils.setField(different, "id", 99L);
        ReflectionTestUtils.setField(account, "customer", different);
        long before = account.getCredentialVersion();
        assertThrows(IllegalStateException.class, () -> service.revokeForCustomerSuspension(customer, owner));
        assertEquals(before, account.getCredentialVersion());
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(challenges, audit);
    }

    @Test void auditFailurePropagatesInsteadOfBeingSuppressed() {
        linked();
        when(audit.saveAndFlush(any(SecurityAuditEvent.class))).thenThrow(new IllegalStateException("synthetic failure"));
        assertThrows(IllegalStateException.class, () -> service.revokeForCustomerSuspension(customer, owner));
        // Mock test only: actual database rollback must be proven in Member02's integration suite.
    }

    @Test void existingTransactionIsMandatory() throws Exception {
        var annotation = CustomerSuspensionSecurityService.class
                .getMethod("revokeForCustomerSuspension", Customer.class, AccountPrincipal.class)
                .getAnnotation(Transactional.class);
        assertEquals(Propagation.MANDATORY, annotation.propagation());
    }

    @Test void legacySuspensionCannotResurrectSignedJwtAfterReactivation() throws Exception {
        linked();
        when(accounts.findOneById(42L)).thenReturn(Optional.of(account));
        var config = new JwtConfig();
        var keys = JwtTokenTest.newKeys();
        var settings = new JwtSettings("https://test.invalid", "richcomes-api", null, null);
        var decoder = config.jwtDecoder(keys, settings, clock);
        var issuer = new AccessTokenService(config.jwtEncoder(keys), settings, clock);
        var converter = new AccountJwtAuthenticationConverter(accounts);
        long before = account.getCredentialVersion();
        var old = decoder.decode(issuer.issue(42L, before).accessToken());
        assertTrue(converter.convert(old).isAuthenticated());
        customer.setStatus(CustomerStatus.SUSPENDED); // legacy transition without version bump
        assertEquals(before, account.getCredentialVersion());
        assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(old));
        service.revokeForCustomerReactivation(customer, owner);
        assertEquals(CustomerStatus.SUSPENDED, customer.getStatus());
        assertEquals(before + 1, account.getCredentialVersion());
        customer.setStatus(CustomerStatus.ACTIVE);
        assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(old));
        assertTrue(converter.convert(decoder.decode(
                issuer.issue(42L, account.getCredentialVersion()).accessToken())).isAuthenticated());
        var order = inOrder(accounts, manager, challenges, audit);
        order.verify(accounts).lockByCustomerId(7L);
        order.verify(manager).refresh(account, LockModeType.PESSIMISTIC_WRITE);
        order.verify(accounts).saveAndFlush(account);
        order.verify(challenges).deleteByAccountId(42L);
        order.verify(challenges).flush();
        order.verify(audit).saveAndFlush(argThat(event ->
                Long.valueOf(51L).equals(ReflectionTestUtils.getField(event, "actorId"))
                && Long.valueOf(42L).equals(ReflectionTestUtils.getField(event, "targetId"))
                && "CUSTOMER_REACTIVATION_TOKENS_REVOKED".equals(
                        ReflectionTestUtils.getField(event, "eventCode"))));
    }

    @Test void realStatusCycleRevokesTwiceButCommittedRepeatsAreNoOps() {
        linked();
        long before = account.getCredentialVersion();
        service.revokeForCustomerSuspension(customer, owner);
        customer.setStatus(CustomerStatus.SUSPENDED);
        service.revokeForCustomerSuspension(customer, owner);
        service.revokeForCustomerReactivation(customer, owner);
        customer.setStatus(CustomerStatus.ACTIVE);
        service.revokeForCustomerReactivation(customer, owner);
        assertEquals(before + 2, account.getCredentialVersion());
        verify(accounts, times(2)).saveAndFlush(account);
        verify(challenges, times(2)).deleteByAccountId(42L);
        verify(audit, times(2)).saveAndFlush(any(SecurityAuditEvent.class));
    }

    @Test void alreadyActiveReactivationIsNoOp() {
        locked();
        long before = account.getCredentialVersion();
        service.revokeForCustomerReactivation(customer, owner);
        assertEquals(before, account.getCredentialVersion());
        verifyNoInteractions(accounts, challenges, audit);
    }

    @Test void reactivationWithoutAccountDoesNotCreateAuthenticationState() {
        locked();
        customer.setStatus(CustomerStatus.SUSPENDED);
        when(accounts.lockByCustomerId(7L)).thenReturn(Optional.empty());
        service.revokeForCustomerReactivation(customer, owner);
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(challenges, audit);
        assertEquals(CustomerStatus.SUSPENDED, customer.getStatus());
    }

    @Test void reactivationPreservesDisabledAndIncompleteAccount() {
        linked();
        customer.setStatus(CustomerStatus.SUSPENDED);
        account.invalidateCustomerIdentityForEmailChange("unusable-placeholder");
        long before = account.getCredentialVersion();
        service.revokeForCustomerReactivation(customer, owner);
        assertFalse(account.isEnabled());
        assertFalse(account.hasCustomerVerifiedIdentity());
        assertFalse(account.hasCustomerChosenPassword());
        assertEquals(before + 1, account.getCredentialVersion());
    }

    @Test void reactivationRejectsUnauthorizedActorAndUnlockedCustomer() {
        customer.setStatus(CustomerStatus.SUSPENDED);
        assertThrows(AccessDeniedException.class,
                () -> service.revokeForCustomerReactivation(customer, null));
        var cashier = new AccountPrincipal(52L, null, "cashier.one",
                Set.of("CASHIER"), Set.of("customer:manage"));
        assertThrows(AccessDeniedException.class,
                () -> service.revokeForCustomerReactivation(customer, cashier));
        verifyNoInteractions(accounts, challenges, audit, manager);
        when(manager.contains(customer)).thenReturn(true);
        when(manager.getLockMode(customer)).thenReturn(LockModeType.NONE);
        assertThrows(IllegalStateException.class,
                () -> service.revokeForCustomerReactivation(customer, owner));
        verifyNoInteractions(accounts, challenges, audit);
    }

    @Test void reactivationAuditFailurePropagatesAndStatusIsNotChangedByHelper() {
        linked();
        customer.setStatus(CustomerStatus.SUSPENDED);
        when(audit.saveAndFlush(any(SecurityAuditEvent.class)))
                .thenThrow(new IllegalStateException("synthetic failure"));
        assertThrows(IllegalStateException.class,
                () -> service.revokeForCustomerReactivation(customer, owner));
        assertEquals(CustomerStatus.SUSPENDED, customer.getStatus());
        // This is not database rollback evidence.
    }

    @Test void reactivationRequiresExistingTransaction() throws Exception {
        var annotation = CustomerSuspensionSecurityService.class
                .getMethod("revokeForCustomerReactivation", Customer.class, AccountPrincipal.class)
                .getAnnotation(Transactional.class);
        assertEquals(Propagation.MANDATORY, annotation.propagation());
    }
}
