package com.bms.admin;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;

import com.bms.access.AssistantAssignmentRepository;
import com.bms.admin.dto.AccountResponse;
import com.bms.admin.dto.OwnerRequest;
import com.bms.admin.dto.PeriodRequest;
import com.bms.admin.dto.PeriodResponse;
import com.bms.building.BuildingRepository;
import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import com.bms.common.paging.PageQuery;
import com.bms.common.paging.Paged;
import com.bms.common.paging.Sorting;
import com.bms.identity.AccountService;
import com.bms.subscription.SubscriptionService;
import com.bms.subscription.SubscriptionStatus;
import com.bms.subscription.SubscriptionSummary;
import com.bms.user.AppUser;
import com.bms.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The service's customers, as their administrator manages them. Only owners are customers. */
@Service
public class AdminAccountService {

    private static final Map<String, Comparator<AccountResponse>> ACCOUNT_ORDERS = Map.of(
            "email", Comparator.comparing(AccountResponse::email),
            "name", Comparator.comparing(AccountResponse::name),
            "createdAt", Comparator.comparing(AccountResponse::createdAt),
            "buildings", Comparator.comparingLong(AccountResponse::buildings),
            "assistants", Comparator.comparingLong(AccountResponse::assistants),
            "status", Comparator.comparing(AccountResponse::status),
            "endsOn", Comparator.comparing(AccountResponse::endsOn, Comparator.nullsLast(Comparator.naturalOrder())));
    private static final Sorting ACCOUNT_SORT = Sorting.of("email", ACCOUNT_ORDERS.keySet().toArray(String[]::new));
    private static final Sorting PERIOD_SORT = Sorting.of("-startsOn", "startsOn", "endsOn");

    private final AppUserRepository users;
    private final BuildingRepository buildings;
    private final AssistantAssignmentRepository assignments;
    private final SubscriptionService subscriptions;
    private final AccountService accounts;

    public AdminAccountService(AppUserRepository users, BuildingRepository buildings,
                               AssistantAssignmentRepository assignments, SubscriptionService subscriptions,
                               AccountService accounts) {
        this.users = users;
        this.buildings = buildings;
        this.assignments = assignments;
        this.subscriptions = subscriptions;
        this.accounts = accounts;
    }

    /**
     * Every owner, or only those in the given standing. The standing is worked
     * out per owner, so the list is filtered, sorted and cut in memory.
     */
    @Transactional(readOnly = true)
    public Paged<AccountResponse> list(SubscriptionStatus status, PageQuery query) {
        return Paged.of(subscriptions.owners().stream()
                .map(owner -> toResponse(owner, null))
                .filter(account -> status == null || account.status() == status)
                .sorted(ACCOUNT_SORT.comparator(query.sort(), ACCOUNT_ORDERS, Comparator.comparing(AccountResponse::id)))
                .toList(), query);
    }

    @Transactional
    public AccountResponse create(OwnerRequest request) {
        AccountService.NewAccount created = accounts.createOwnerWithGeneratedPassword(
                request.email(), request.firstName(), request.lastName());
        return toResponse(created.user(), created.password());
    }

    @Transactional(readOnly = true)
    public Paged<PeriodResponse> periods(UUID ownerId, PageQuery query) {
        return Paged.of(subscriptions.periods(requireOwner(ownerId), query.pageable(PERIOD_SORT)), PeriodResponse::from);
    }

    @Transactional
    public PeriodResponse addPeriod(UUID ownerId, PeriodRequest request) {
        return PeriodResponse.from(subscriptions.addPeriod(
                requireOwner(ownerId), request.startsOn(), request.endsOn(), request.note()));
    }

    @Transactional
    public void endCurrentPeriod(UUID ownerId) {
        subscriptions.endCurrent(requireOwner(ownerId));
    }

    @Transactional
    public AccountResponse setSuspended(UUID ownerId, boolean suspended) {
        AppUser owner = requireOwner(ownerId);
        accounts.setSuspended(owner, suspended);
        return toResponse(owner, null);
    }

    /** Assistants and administrators are not customers, so they are not found here. */
    private AppUser requireOwner(UUID id) {
        return users.findById(id)
                .filter(user -> subscriptions.isOwner(user.getId()))
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND, Map.of("id", id)));
    }

    private AccountResponse toResponse(AppUser owner, String temporaryPassword) {
        SubscriptionSummary summary = subscriptions.summary(owner);
        return new AccountResponse(
                owner.getId(),
                owner.getEmail(),
                owner.getFullName(),
                owner.getCreatedAt(),
                buildings.countByOwnerId(owner.getId()),
                assignments.countByOwnerId(owner.getId()),
                summary.status(),
                summary.endsOn(),
                temporaryPassword);
    }
}
