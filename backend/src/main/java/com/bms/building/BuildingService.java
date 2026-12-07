package com.bms.building;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.bms.access.AccessControl;
import com.bms.access.Permission;
import com.bms.apartment.ApartmentRepository;
import com.bms.apartment.BuildingApartmentCount;
import com.bms.building.dto.BuildingRequest;
import com.bms.building.dto.BuildingResponse;
import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import com.bms.common.paging.PageQuery;
import com.bms.common.paging.Paged;
import com.bms.common.paging.Sorting;
import com.bms.expense.ExpenseRepository;
import com.bms.invoice.InvoiceRepository;
import com.bms.invoice.InvoiceStatus;
import com.bms.user.AppUser;
import com.bms.user.CurrentUserService;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BuildingService {

    private static final Sorting SORT = Sorting.of("name", "name", "currency");

    private final BuildingRepository buildings;
    private final ApartmentRepository apartments;
    private final InvoiceRepository invoices;
    private final ExpenseRepository expenses;
    private final AccessControl accessControl;
    private final CurrentUserService currentUser;

    public BuildingService(BuildingRepository buildings, ApartmentRepository apartments,
                           InvoiceRepository invoices, ExpenseRepository expenses,
                           AccessControl accessControl, CurrentUserService currentUser) {
        this.buildings = buildings;
        this.apartments = apartments;
        this.invoices = invoices;
        this.expenses = expenses;
        this.accessControl = accessControl;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public Paged<BuildingResponse> list(PageQuery query) {
        Page<Building> found = buildings.findByOwnerIdIn(
                accessControl.accessibleOwnerIds(Permission.BUILDING_READ), query.pageable(SORT));
        Map<UUID, Long> counts = apartmentCounts(found.getContent());
        return Paged.of(found, building -> BuildingResponse.from(building, counts.getOrDefault(building.getId(), 0L)));
    }

    @Transactional(readOnly = true)
    public BuildingResponse get(UUID id) {
        Building building = require(id, Permission.BUILDING_READ);
        Map<UUID, Long> counts = apartmentCounts(List.of(building));
        return BuildingResponse.from(building, counts.getOrDefault(id, 0L));
    }

    @Transactional
    public BuildingResponse create(BuildingRequest request) {
        AppUser owner = currentUser.require();
        accessControl.requireWritable(owner);
        Building building = new Building(owner, request.name(), toAddress(request), request.notes(),
                request.currency());
        return BuildingResponse.from(buildings.save(building), 0L);
    }

    @Transactional
    public BuildingResponse update(UUID id, BuildingRequest request) {
        Building building = require(id, Permission.BUILDING_WRITE);
        building.update(request.name(), toAddress(request), request.notes(), request.currency());
        Map<UUID, Long> counts = apartmentCounts(List.of(building));
        return BuildingResponse.from(building, counts.getOrDefault(id, 0L));
    }

    /**
     * Refused once the building has an issued invoice or a recorded expense; both
     * belong in the books for good. Its apartments, tenants and drafts go with it.
     */
    @Transactional
    public void delete(UUID id) {
        Building building = require(id, Permission.BUILDING_WRITE);
        if (invoices.existsByApartmentBuildingIdAndStatusNot(building.getId(), InvoiceStatus.DRAFT)) {
            throw new ApiException(ErrorCode.BUILDING_HAS_ISSUED_INVOICES);
        }
        if (expenses.existsByBuildingId(building.getId())) {
            throw new ApiException(ErrorCode.BUILDING_HAS_EXPENSES);
        }
        invoices.deleteDraftsOfBuilding(building.getId());
        buildings.delete(building);
    }

    /** Loads a building the caller is allowed to touch, or fails. */
    @Transactional(readOnly = true)
    public Building require(UUID id, Permission permission) {
        Building building = buildings.findByIdAndOwnerIdIn(id, accessControl.accessibleOwnerIds(permission))
                .orElseThrow(() -> new ApiException(ErrorCode.BUILDING_NOT_FOUND, Map.of("id", id)));
        accessControl.requireWritable(permission, building.getOwner());
        return building;
    }

    private Map<UUID, Long> apartmentCounts(List<Building> forBuildings) {
        if (forBuildings.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = forBuildings.stream().map(Building::getId).toList();
        return apartments.countPerBuilding(ids).stream()
                .collect(Collectors.toMap(BuildingApartmentCount::buildingId, BuildingApartmentCount::count));
    }

    private Address toAddress(BuildingRequest request) {
        return new Address(request.street(), request.city(), request.postalCode(), request.country());
    }
}
