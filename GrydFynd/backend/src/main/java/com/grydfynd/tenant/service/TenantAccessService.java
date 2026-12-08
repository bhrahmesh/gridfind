package com.grydfynd.tenant.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.AccountStatus;
import com.grydfynd.auth.enums.MembershipStatus;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.enums.TenantStatus;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.tenant.entity.TenantMembership;
import com.grydfynd.tenant.repository.StaffGroundAssignmentRepository;
import com.grydfynd.tenant.repository.TenantMembershipRepository;
import com.grydfynd.venue.entity.Ground;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Shared tenant-isolation & RBAC helper for operational modules
 * (Calendar, Maintenance, Staff POS, Offline Payments, Owner Cancellation).
 */
@Service
public class TenantAccessService {

    private static final Set<RoleType> CALENDAR_READ_ROLES = Set.of(
            RoleType.VENUE_OWNER,
            RoleType.VENUE_MANAGER,
            RoleType.GROUND_STAFF
    );

    private static final Set<RoleType> OPERATIONAL_MUTATION_ROLES = Set.of(
            RoleType.VENUE_OWNER,
            RoleType.VENUE_MANAGER
    );

    private static final Set<RoleType> CUSTOMER_CONTACT_ROLES = Set.of(
            RoleType.VENUE_OWNER,
            RoleType.VENUE_MANAGER
    );

    private static final Set<RoleType> POS_ROLES = Set.of(
            RoleType.VENUE_OWNER,
            RoleType.VENUE_MANAGER,
            RoleType.GROUND_STAFF
    );

    private static final Set<RoleType> REFUND_READ_ROLES = Set.of(
            RoleType.VENUE_OWNER,
            RoleType.FINANCE_MANAGER,
            RoleType.VENUE_MANAGER
    );

    private static final Set<RoleType> REFUND_EXECUTION_ROLES = Set.of(
            RoleType.VENUE_OWNER,
            RoleType.FINANCE_MANAGER,
            RoleType.VENUE_MANAGER
    );

    private static final Set<RoleType> FINANCE_ADMIN_ROLES = Set.of(
            RoleType.VENUE_OWNER,
            RoleType.FINANCE_MANAGER
    );

    private final UserRepository userRepository;
    private final TenantMembershipRepository tenantMembershipRepository;
    private final StaffGroundAssignmentRepository staffGroundAssignmentRepository;

    public TenantAccessService(
            UserRepository userRepository,
            TenantMembershipRepository tenantMembershipRepository,
            StaffGroundAssignmentRepository staffGroundAssignmentRepository) {
        this.userRepository = userRepository;
        this.tenantMembershipRepository = tenantMembershipRepository;
        this.staffGroundAssignmentRepository = staffGroundAssignmentRepository;
    }

    public record AccessContext(
            User user,
            boolean platformAdmin,
            RoleType effectiveRole,
            boolean canMutateOperations,
            boolean canViewCustomerContacts
    ) {}

    public record PosAccessContext(
            User user,
            boolean platformAdmin,
            RoleType effectiveRole,
            boolean canCollectOfflinePayments,
            boolean canCancelBookings,
            boolean canViewFinancialSummary,
            boolean canCreateOwnerBookings,
            Set<UUID> assignedGroundIds
    ) {
        public boolean hasGroundRestriction() {
            return !platformAdmin && effectiveRole == RoleType.GROUND_STAFF && !assignedGroundIds.isEmpty();
        }
    }

    @Transactional(readOnly = true)
    public AccessContext requireCalendarReadAccess(UUID userId, UUID tenantId) {
        return verifyAccess(userId, tenantId, CALENDAR_READ_ROLES);
    }

    @Transactional(readOnly = true)
    public AccessContext requireOperationalMutationAccess(UUID userId, UUID tenantId) {
        return verifyAccess(userId, tenantId, OPERATIONAL_MUTATION_ROLES);
    }

    @Transactional(readOnly = true)
    public PosAccessContext requirePosAccess(UUID userId, UUID tenantId) {
        User user = loadActiveUser(userId);
        if (user.getGlobalRoles().contains(RoleType.PLATFORM_ADMIN)) {
            return new PosAccessContext(user, true, RoleType.PLATFORM_ADMIN, true, true, true, true, Set.of());
        }

        TenantMembership membership = requireActiveMembership(tenantId, userId, POS_ROLES);
        RoleType role = membership.getRole();
        boolean isOwnerOrManager = role == RoleType.VENUE_OWNER || role == RoleType.VENUE_MANAGER;

        Set<UUID> assignedGroundIds = role == RoleType.GROUND_STAFF
                ? new HashSet<>(staffGroundAssignmentRepository.findAssignedGroundIdsByMembershipId(membership.getId()))
                : Set.of();

        boolean canCollectOffline = isOwnerOrManager || membership.isCanCollectOfflinePayments();
        return new PosAccessContext(
                user,
                false,
                role,
                canCollectOffline,
                isOwnerOrManager,
                isOwnerOrManager,
                isOwnerOrManager,
                assignedGroundIds
        );
    }

    public void requireOfflinePaymentPermission(PosAccessContext ctx) {
        if (!ctx.canCollectOfflinePayments()) {
            throw new AccessDeniedException(
                    "Access denied: Your role (" + ctx.effectiveRole() + ") is not authorized to record offline payments.");
        }
    }

    public void requireGroundScope(PosAccessContext ctx, Ground ground, UUID tenantId) {
        if (!ground.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Ground does not belong to this tenant.");
        }
        if (ctx.hasGroundRestriction() && !ctx.assignedGroundIds().contains(ground.getId())) {
            throw new AccessDeniedException(
                    "Access denied: You are not assigned to ground '" + ground.getName() + "'.");
        }
    }

    @Transactional(readOnly = true)
    public Set<UUID> getAssignedGroundIdsIfRestricted(UUID userId, UUID tenantId) {
        User user = loadActiveUser(userId);
        if (user.getGlobalRoles().contains(RoleType.PLATFORM_ADMIN)) {
            return Set.of();
        }
        return tenantMembershipRepository
                .findByTenantIdAndUserIdAndStatus(tenantId, userId, MembershipStatus.ACTIVE)
                .filter(m -> m.getRole() == RoleType.GROUND_STAFF)
                .map(m -> Set.<UUID>copyOf(staffGroundAssignmentRepository.findAssignedGroundIdsByMembershipId(m.getId())))
                .orElse(Set.of());
    }

    private AccessContext verifyAccess(UUID userId, UUID tenantId, Set<RoleType> allowedRoles) {
        User user = loadActiveUser(userId);

        if (user.getGlobalRoles().contains(RoleType.PLATFORM_ADMIN)) {
            return new AccessContext(user, true, RoleType.PLATFORM_ADMIN, true, true);
        }

        TenantMembership membership = requireActiveMembership(tenantId, userId, allowedRoles);
        RoleType role = membership.getRole();
        boolean canMutate = OPERATIONAL_MUTATION_ROLES.contains(role);
        boolean canViewContacts = CUSTOMER_CONTACT_ROLES.contains(role);
        return new AccessContext(user, false, role, canMutate, canViewContacts);
    }

    private User loadActiveUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (user.getDeletedAt() != null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new AccessDeniedException("Access denied: Account is inactive.");
        }
        return user;
    }

    private TenantMembership requireActiveMembership(UUID tenantId, UUID userId, Set<RoleType> allowedRoles) {
        TenantMembership membership = tenantMembershipRepository
                .findByTenantIdAndUserIdAndStatus(tenantId, userId, MembershipStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException(
                        "Access denied: You do not have active membership in this facility."));

        if (membership.getTenant().getDeletedAt() != null
                || membership.getTenant().getTenantStatus() != TenantStatus.ACTIVE) {
            throw new AccessDeniedException("Access denied: Facility tenant is not active.");
        }

        RoleType role = membership.getRole();
        if (!allowedRoles.contains(role)) {
            throw new AccessDeniedException(
                    "Access denied: Your role (" + role + ") does not permit this operation.");
        }
        return membership;
    }

    @Transactional(readOnly = true)
    public AccessContext requireRefundReadAccess(UUID userId, UUID tenantId) {
        return verifyAccess(userId, tenantId, REFUND_READ_ROLES);
    }

    @Transactional(readOnly = true)
    public AccessContext requireRefundExecutionAccess(UUID userId, UUID tenantId) {
        return verifyAccess(userId, tenantId, REFUND_EXECUTION_ROLES);
    }

    @Transactional(readOnly = true)
    public AccessContext requireDiscretionaryOrCorrectionAccess(UUID userId, UUID tenantId) {
        return verifyAccess(userId, tenantId, FINANCE_ADMIN_ROLES);
    }

    /**
     * Resolves tenant scope for finance/reconciliation operations.
     * Returns empty set + platformAdmin=true when PLATFORM_ADMIN queries globally (tenantId == null).
     */
    @Transactional(readOnly = true)
    public ReconciliationAccessScope resolveReconciliationScope(UUID userId, UUID requestedTenantId) {
        User user = loadActiveUser(userId);
        if (user.getGlobalRoles().contains(RoleType.PLATFORM_ADMIN)) {
            Set<UUID> scoped = requestedTenantId != null ? Set.of(requestedTenantId) : Set.of();
            return new ReconciliationAccessScope(user, true, requestedTenantId == null, scoped);
        }

        if (requestedTenantId != null) {
            requireActiveMembership(requestedTenantId, userId, FINANCE_ADMIN_ROLES);
            return new ReconciliationAccessScope(user, false, false, Set.of(requestedTenantId));
        }

        java.util.List<TenantMembership> memberships = tenantMembershipRepository.findAllByUserIdActive(userId);
        Set<UUID> allowedTenantIds = new HashSet<>();
        for (TenantMembership tm : memberships) {
            if (FINANCE_ADMIN_ROLES.contains(tm.getRole())
                    && tm.getTenant().getDeletedAt() == null
                    && tm.getTenant().getTenantStatus() == TenantStatus.ACTIVE) {
                allowedTenantIds.add(tm.getTenant().getId());
            }
        }
        if (allowedTenantIds.isEmpty()) {
            throw new AccessDeniedException("Access denied: Reconciliation administration requires FINANCE_MANAGER, VENUE_OWNER, or PLATFORM_ADMIN role.");
        }
        return new ReconciliationAccessScope(user, false, false, allowedTenantIds);
    }

    public record ReconciliationAccessScope(
            User user,
            boolean platformAdmin,
            boolean unrestrictedGlobal,
            Set<UUID> allowedTenantIds
    ) {}
}
