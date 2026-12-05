package com.richcomes.garage.auth.service;

import com.richcomes.garage.auth.recovery.RecoveryChallengeRepository;
import com.richcomes.garage.auth.recovery.SecurityAuditEvent;
import com.richcomes.garage.auth.recovery.SecurityAuditRepository;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Internal Member01 authentication contract for Member02's status transition.
 * No HTTP endpoint. Caller obtains a trusted actor from the security context.
 */
@Service
public class CustomerSuspensionSecurityService {
    private final UserAccountRepository accounts;
    private final RecoveryChallengeRepository challenges;
    private final SecurityAuditRepository audit;
    private final EntityManager entityManager;
    private final Clock clock;

    public CustomerSuspensionSecurityService(UserAccountRepository accounts,
            RecoveryChallengeRepository challenges, SecurityAuditRepository audit,
            EntityManager entityManager, Clock authClock) {
        this.accounts = accounts;
        this.challenges = challenges;
        this.audit = audit;
        this.entityManager = entityManager;
        this.clock = authClock;
    }

    /**
     * Call once before an actual ACTIVE -> SUSPENDED transition, with the
     * customer already managed and write-locked in the SAME transaction.
     * Caller must then set SUSPENDED and persist the required business audit
     * before committing. Never catch a mandatory failure and continue.
     *
     * Lock order: customer then existing account. No prior pending changes
     * to that account are permitted (the locked account is refreshed).
     * A previously committed SUSPENDED state is an idempotent no-op.
     * This method does not repair legacy suspensions or authorize reactivation.
     */

    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeForCustomerSuspension(
            Customer lockedCustomer,
            AccountPrincipal actor) {

        requireAuthorizedLockedCustomer(lockedCustomer, actor);

        if (lockedCustomer.getStatus() == CustomerStatus.SUSPENDED) {
            return;
        }

        if (lockedCustomer.getStatus() != CustomerStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Invalid customer status for suspension"
            );
        }

        revokeLinkedCredentials(
                lockedCustomer,
                actor,
                "CUSTOMER_SUSPENSION_TOKENS_REVOKED"
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeForCustomerReactivation(
            Customer lockedCustomer,
            AccountPrincipal actor) {

        requireAuthorizedLockedCustomer(lockedCustomer, actor);

        if (lockedCustomer.getStatus() == CustomerStatus.ACTIVE) {
            return;
        }

        if (lockedCustomer.getStatus() != CustomerStatus.SUSPENDED) {
            throw new IllegalStateException(
                    "Invalid customer status for reactivation"
            );
        }

        revokeLinkedCredentials(
                lockedCustomer,
                actor,
                "CUSTOMER_REACTIVATION_TOKENS_REVOKED"
        );
    }

    private void requireAuthorizedLockedCustomer(
            Customer lockedCustomer,
            AccountPrincipal actor) {

        if (actor == null || actor.accountId() == null || actor.accountId() <= 0
                || actor.customerId() != null || !actor.roles().contains("OWNER")
                || actor.roles().contains("ADMIN") || actor.roles().contains("CUSTOMER")
                || !actor.permissions().contains("customer:manage")) {
            throw new AccessDeniedException(
                    "Authorized OWNER required for customer status security"
            );
        }

        if (lockedCustomer == null || lockedCustomer.getId() == null
                || lockedCustomer.getId() <= 0 || !entityManager.contains(lockedCustomer)
                || !Set.of(
                LockModeType.PESSIMISTIC_WRITE,
                LockModeType.PESSIMISTIC_FORCE_INCREMENT
        ).contains(entityManager.getLockMode(lockedCustomer))) {
            throw new IllegalStateException(
                    "Customer status security requires a managed write-locked customer"
            );
        }
    }

    private void revokeLinkedCredentials(
            Customer lockedCustomer,
            AccountPrincipal actor,
            String eventCode) {

        accounts.lockByCustomerId(lockedCustomer.getId()).ifPresent(account -> {

            // Refresh the locked account to avoid stale authentication state.
            entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE);

            if (!account.isCustomer() || account.getId() == null || account.getId() <= 0
                    || account.getEmployee() != null || account.getCustomer() == null
                    || !lockedCustomer.getId().equals(account.getCustomer().getId())) {
                throw new IllegalStateException("Invalid linked customer identity");
            }

            // Preserve password, verification, enabled state,
            // recovery identity and notification consent.
            account.revokeTokens();
            accounts.saveAndFlush(account);

            // Invalidate outstanding account recovery challenges.
            challenges.deleteByAccountId(account.getId());
            challenges.flush();

            audit.saveAndFlush(
                    new SecurityAuditEvent(
                            actor.accountId(),
                            account.getId(),
                            eventCode,
                            clock.instant()
                    )
            );
        });
    }

}
