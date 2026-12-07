package com.bms.apartment;

import java.util.Map;
import java.util.UUID;

import com.bms.access.AccessControl;
import com.bms.access.Permission;
import com.bms.apartment.dto.ApartmentRequest;
import com.bms.apartment.dto.ApartmentResponse;
import com.bms.building.Building;
import com.bms.building.BuildingService;
import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import com.bms.common.paging.PageQuery;
import com.bms.common.paging.Paged;
import com.bms.common.paging.Sorting;
import com.bms.invoice.InvoiceRepository;
import com.bms.invoice.InvoiceStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApartmentService {

    private static final Sorting SORT = Sorting.of("label",
            "label", "floor", "sizeSqm", "baseRent", "utilitiesAdvance", "status");

    private final ApartmentRepository apartments;
    private final BuildingService buildings;
    private final InvoiceRepository invoices;
    private final AccessControl accessControl;

    public ApartmentService(ApartmentRepository apartments, BuildingService buildings, InvoiceRepository invoices,
                            AccessControl accessControl) {
        this.apartments = apartments;
        this.buildings = buildings;
        this.invoices = invoices;
        this.accessControl = accessControl;
    }

    @Transactional(readOnly = true)
    public Paged<ApartmentResponse> listAll(PageQuery query) {
        return Paged.of(apartments.findByBuildingOwnerIdIn(
                accessControl.accessibleOwnerIds(Permission.APARTMENT_READ), query.pageable(SORT)), ApartmentResponse::from);
    }

    @Transactional(readOnly = true)
    public Paged<ApartmentResponse> listForBuilding(UUID buildingId, PageQuery query) {
        buildings.require(buildingId, Permission.APARTMENT_READ);
        return Paged.of(apartments.findByBuildingId(buildingId, query.pageable(SORT)), ApartmentResponse::from);
    }

    @Transactional(readOnly = true)
    public ApartmentResponse get(UUID id) {
        return ApartmentResponse.from(require(id, Permission.APARTMENT_READ));
    }

    @Transactional
    public ApartmentResponse create(UUID buildingId, ApartmentRequest request) {
        Building building = buildings.require(buildingId, Permission.APARTMENT_WRITE);
        if (apartments.existsByBuildingIdAndLabelIgnoreCase(buildingId, request.label())) {
            throw new ApiException(ErrorCode.APARTMENT_DUPLICATE_LABEL, Map.of("label", request.label()));
        }
        Apartment apartment = new Apartment(building, request.label(), request.floor(), request.sizeSqm(),
                layoutOf(request), request.baseRent(), request.utilitiesAdvance(), request.status());
        return ApartmentResponse.from(apartments.save(apartment));
    }

    @Transactional
    public ApartmentResponse update(UUID id, ApartmentRequest request) {
        Apartment apartment = require(id, Permission.APARTMENT_WRITE);
        boolean labelChanged = !apartment.getLabel().equalsIgnoreCase(request.label());
        if (labelChanged
                && apartments.existsByBuildingIdAndLabelIgnoreCase(apartment.getBuilding().getId(), request.label())) {
            throw new ApiException(ErrorCode.APARTMENT_DUPLICATE_LABEL, Map.of("label", request.label()));
        }
        apartment.update(request.label(), request.floor(), request.sizeSqm(), layoutOf(request),
                request.baseRent(), request.utilitiesAdvance(), request.status());
        return ApartmentResponse.from(apartment);
    }

    /**
     * Refused once any invoice for the apartment was issued. Its tenants and draft
     * invoices go with it; its expenses stay, no longer tied to an apartment.
     */
    @Transactional
    public void delete(UUID id) {
        Apartment apartment = require(id, Permission.APARTMENT_WRITE);
        if (invoices.existsByApartmentIdAndStatusNot(apartment.getId(), InvoiceStatus.DRAFT)) {
            throw new ApiException(ErrorCode.APARTMENT_HAS_ISSUED_INVOICES);
        }
        invoices.deleteDraftsOfApartment(apartment.getId());
        apartments.delete(apartment);
    }

    @Transactional(readOnly = true)
    public Apartment require(UUID id, Permission permission) {
        Apartment apartment = apartments.findByIdAndBuildingOwnerIdIn(id, accessControl.accessibleOwnerIds(permission))
                .orElseThrow(() -> new ApiException(ErrorCode.APARTMENT_NOT_FOUND, Map.of("id", id)));
        accessControl.requireWritable(permission, apartment.getBuilding().getOwner());
        return apartment;
    }

    private RoomLayout layoutOf(ApartmentRequest request) {
        return new RoomLayout(request.rooms(), request.bedrooms(), request.bathrooms(),
                request.kitchens(), request.toilets());
    }
}
