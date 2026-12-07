package com.bms.access;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.bms.access.dto.AssistantRequest;
import com.bms.access.dto.AssistantResponse;
import com.bms.access.dto.PermissionsRequest;
import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import com.bms.common.paging.PageQuery;
import com.bms.common.paging.Paged;
import com.bms.common.paging.Sorting;
import com.bms.identity.AccountService;
import com.bms.user.AppUser;
import com.bms.user.AppUserRepository;
import com.bms.user.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owners manage their own assistants; assistants cannot delegate further. */
@Service
public class AssistantService {

    private static final Sorting SORT = Sorting.of("email", Map.of("email", "assistant.email"));

    private final AssistantAssignmentRepository assignments;
    private final AppUserRepository users;
    private final CurrentUserService currentUser;
    private final AccountService accounts;
    private final AccessControl accessControl;

    public AssistantService(AssistantAssignmentRepository assignments, AppUserRepository users,
                            CurrentUserService currentUser, AccountService accounts, AccessControl accessControl) {
        this.assignments = assignments;
        this.users = users;
        this.currentUser = currentUser;
        this.accounts = accounts;
        this.accessControl = accessControl;
    }

    @Transactional(readOnly = true)
    public Paged<AssistantResponse> list(PageQuery query) {
        return Paged.of(assignments.findByOwnerId(currentUser.requireId(), query.pageable(SORT)), AssistantResponse::from);
    }

    /**
     * Adds an assistant. Their account is created here, with a password the
     * owner hands over, unless the email already belongs to someone.
     */
    @Transactional
    public AssistantResponse grant(AssistantRequest request) {
        AppUser owner = currentUser.require();
        accessControl.requireWritable(owner);
        return users.findByEmailIgnoreCase(request.email())
                .map(existing -> assign(owner, existingAssistant(owner, existing), request.permissions(), null))
                .orElseGet(() -> {
                    AccountService.NewAccount created = accounts.createAssistant(
                            request.email(), request.firstName(), request.lastName(), owner.getId());
                    return assign(owner, created.user(), request.permissions(), created.password());
                });
    }

    /**
     * An existing account may be granted only if it is itself an assistant. An
     * owner or administrator must never be managed as one: linking them and then
     * resetting their password would be an account takeover.
     */
    private AppUser existingAssistant(AppUser owner, AppUser account) {
        if (account.getId().equals(owner.getId())) {
            throw new ApiException(ErrorCode.ASSISTANT_SELF);
        }
        if (!account.isAssistant()) {
            throw new ApiException(ErrorCode.ASSISTANT_NOT_ASSISTANT);
        }
        return account;
    }

    @Transactional
    /**
     * Narrowing an assistant's permissions only ever reduces risk, so an owner
     * whose subscription lapsed may still do it; widening them is a change like
     * any other. A suspended owner is refused everything, but their assistants
     * lose access with them, so nothing is left to cut off.
     */
    public AssistantResponse updatePermissions(UUID assignmentId, PermissionsRequest request) {
        AssistantAssignment assignment = requireOwn(assignmentId);
        if (!assignment.getPermissions().containsAll(request.permissions())) {
            accessControl.requireWritable(assignment.getOwner());
        }
        assignment.replacePermissions(request.permissions());
        return AssistantResponse.from(assignment);
    }

    /**
     * Hands the owner a new password to pass on when their assistant lost theirs.
     *
     * <p>Only for an assistant this owner created. Resetting the password of an
     * account someone else manages would hand its holder's access to this owner.
     */
    @Transactional
    public AssistantResponse resetPassword(UUID assignmentId) {
        AssistantAssignment assignment = require(assignmentId);
        AppUser assistant = assignment.getAssistant();
        if (!assistant.isAssistant() || !assignment.getOwner().getId().equals(assistant.getCreatedByOwnerId())) {
            throw new ApiException(ErrorCode.ASSISTANT_NOT_MANAGED);
        }
        return AssistantResponse.from(assignment, accounts.resetPassword(assistant));
    }

    @Transactional
    /** Allowed even with a lapsed subscription: an owner must always be able to cut off an assistant. */
    public void revoke(UUID assignmentId) {
        assignments.delete(requireOwn(assignmentId));
    }

    private AssistantResponse assign(AppUser owner, AppUser assistant, Set<Permission> permissions,
                                     String temporaryPassword) {
        AssistantAssignment assignment = assignments.findByOwnerIdAndAssistantId(owner.getId(), assistant.getId())
                .map(existing -> {
                    existing.replacePermissions(permissions);
                    return existing;
                })
                .orElseGet(() -> assignments.save(new AssistantAssignment(owner, assistant, permissions)));
        return AssistantResponse.from(assignment, temporaryPassword);
    }

    /** One of the caller's own assignments, which they may change only while their data is writable. */
    private AssistantAssignment require(UUID assignmentId) {
        AssistantAssignment assignment = requireOwn(assignmentId);
        accessControl.requireWritable(assignment.getOwner());
        return assignment;
    }

    private AssistantAssignment requireOwn(UUID assignmentId) {
        AssistantAssignment assignment = assignments.findById(assignmentId)
                .orElseThrow(() -> new ApiException(ErrorCode.ASSISTANT_NOT_FOUND, Map.of("id", assignmentId)));
        if (!assignment.getOwner().getId().equals(currentUser.requireId())) {
            throw new ApiException(ErrorCode.ASSISTANT_NOT_FOUND, Map.of("id", assignmentId));
        }
        return assignment;
    }
}
