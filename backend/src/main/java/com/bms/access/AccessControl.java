package com.bms.access;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import com.bms.subscription.SubscriptionService;
import com.bms.user.AppUser;
import com.bms.user.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Single entry point for "may the caller touch this owner's data?".
 * A user is always allowed on their own data; an assistant needs an explicit grant.
 * Either way, only an owner whose subscription covers today can have data changed.
 */
@Service
public class AccessControl {

    private final AssistantAssignmentRepository assignments;
    private final CurrentUserService currentUser;
    private final SubscriptionService subscriptions;

    public AccessControl(AssistantAssignmentRepository assignments, CurrentUserService currentUser,
                         SubscriptionService subscriptions) {
        this.assignments = assignments;
        this.currentUser = currentUser;
        this.subscriptions = subscriptions;
    }

    @Transactional(readOnly = true)
    public UUID currentUserId() {
        return currentUser.requireId();
    }

    @Transactional(readOnly = true)
    public boolean canAccess(UUID ownerId, Permission permission) {
        UUID userId = currentUserId();
        return userId.equals(ownerId) || assignments.hasPermission(userId, ownerId, permission);
    }

    @Transactional(readOnly = true)
    public void require(UUID ownerId, Permission permission) {
        if (!canAccess(ownerId, permission)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, Map.of("permission", permission));
        }
    }

    /** Refuses a write, never a read, to an owner who may not change their data today. */
    @Transactional(readOnly = true)
    public void requireWritable(Permission permission, AppUser owner) {
        if (permission.isWrite()) {
            requireWritable(owner);
        }
    }

    @Transactional(readOnly = true)
    public void requireWritable(AppUser owner) {
        switch (subscriptions.status(owner)) {
            case SUSPENDED -> throw new ApiException(ErrorCode.ACCOUNT_SUSPENDED);
            case EXPIRED -> throw new ApiException(ErrorCode.SUBSCRIPTION_EXPIRED);
            case ACTIVE -> {
            }
        }
    }

    /** Owner ids whose data the caller may read or write under the given permission, including their own. */
    @Transactional(readOnly = true)
    public List<UUID> accessibleOwnerIds(Permission permission) {
        UUID userId = currentUserId();
        List<UUID> ownerIds = new ArrayList<>();
        ownerIds.add(userId);
        ownerIds.addAll(assignments.findOwnerIdsGranting(userId, permission));
        return ownerIds;
    }
}
