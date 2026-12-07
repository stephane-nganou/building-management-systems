package com.bms.expense;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.bms.access.AccessControl;
import com.bms.access.Permission;
import com.bms.apartment.Apartment;
import com.bms.apartment.ApartmentService;
import com.bms.building.Building;
import com.bms.building.BuildingService;
import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import com.bms.common.paging.PageQuery;
import com.bms.common.paging.Paged;
import com.bms.common.paging.Sorting;
import com.bms.expense.dto.ExpenseRequest;
import com.bms.expense.dto.ExpenseResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpenseService {

    private static final Sorting SORT = Sorting.of("-incurredOn",
            "incurredOn", "amount", "category", "vendor");

    private final ExpenseRepository expenses;
    private final BuildingService buildings;
    private final ApartmentService apartments;
    private final AccessControl accessControl;

    public ExpenseService(ExpenseRepository expenses, BuildingService buildings, ApartmentService apartments,
                          AccessControl accessControl) {
        this.expenses = expenses;
        this.buildings = buildings;
        this.apartments = apartments;
        this.accessControl = accessControl;
    }

    /** Newest first unless the caller asks for another order. */
    @Transactional(readOnly = true)
    public Paged<ExpenseResponse> search(UUID buildingId, UUID apartmentId, LocalDate from, LocalDate to,
                                         PageQuery query) {
        return Paged.of(expenses.search(accessControl.accessibleOwnerIds(Permission.EXPENSE_READ),
                buildingId, apartmentId, from, to, query.pageable(SORT)), ExpenseResponse::from);
    }

    @Transactional(readOnly = true)
    public ExpenseResponse get(UUID id) {
        return ExpenseResponse.from(require(id, Permission.EXPENSE_READ));
    }

    @Transactional
    public ExpenseResponse create(ExpenseRequest request) {
        Building building = buildings.require(request.buildingId(), Permission.EXPENSE_WRITE);
        Apartment apartment = resolveApartment(request, building);
        Expense expense = new Expense(building, apartment, request.category(), request.amount(),
                request.incurredOn(), request.description(), request.vendor());
        return ExpenseResponse.from(expenses.save(expense));
    }

    @Transactional
    public ExpenseResponse update(UUID id, ExpenseRequest request) {
        Expense expense = require(id, Permission.EXPENSE_WRITE);
        Apartment apartment = resolveApartment(request, expense.getBuilding());
        expense.update(apartment, request.category(), request.amount(), request.incurredOn(),
                request.description(), request.vendor());
        return ExpenseResponse.from(expense);
    }

    @Transactional
    public void delete(UUID id) {
        expenses.delete(require(id, Permission.EXPENSE_WRITE));
    }

    private Expense require(UUID id, Permission permission) {
        Expense expense = expenses.findByIdAndBuildingOwnerIdIn(id, accessControl.accessibleOwnerIds(permission))
                .orElseThrow(() -> new ApiException(ErrorCode.EXPENSE_NOT_FOUND, Map.of("id", id)));
        accessControl.requireWritable(permission, expense.getBuilding().getOwner());
        return expense;
    }

    /** An apartment level expense must belong to the building the expense is booked against. */
    private Apartment resolveApartment(ExpenseRequest request, Building building) {
        if (request.apartmentId() == null) {
            return null;
        }
        Apartment apartment = apartments.require(request.apartmentId(), Permission.EXPENSE_WRITE);
        if (!apartment.getBuilding().getId().equals(building.getId())) {
            throw new ApiException(ErrorCode.EXPENSE_APARTMENT_NOT_IN_BUILDING);
        }
        return apartment;
    }
}
