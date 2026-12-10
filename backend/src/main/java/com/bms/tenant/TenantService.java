package com.bms.tenant;

import java.util.Map;
import java.util.UUID;

import com.bms.access.AccessControl;
import com.bms.access.Permission;
import com.bms.apartment.Apartment;
import com.bms.apartment.ApartmentService;
import com.bms.apartment.ApartmentStatus;
import com.bms.building.BuildingService;
import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import com.bms.common.paging.PageQuery;
import com.bms.common.paging.Paged;
import com.bms.common.paging.Sorting;
import com.bms.invoice.InvoiceRepository;
import com.bms.invoice.InvoiceStatus;
import com.bms.tenant.dto.TenantRequest;
import com.bms.tenant.dto.TenantResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantService {

    private static final Sorting SORT = Sorting.of("lastName",
            "lastName", "firstName", "email", "leaseStart", "leaseEnd", "active");

    private final TenantRepository tenants;
    private final ApartmentService apartments;
    private final BuildingService buildings;
    private final InvoiceRepository invoices;
    private final AccessControl accessControl;

    public TenantService(TenantRepository tenants, ApartmentService apartments, BuildingService buildings,
                         InvoiceRepository invoices, AccessControl accessControl) {
        this.tenants = tenants;
        this.apartments = apartments;
        this.buildings = buildings;
        this.invoices = invoices;
        this.accessControl = accessControl;
    }

    @Transactional(readOnly = true)
    public Paged<TenantResponse> listAll(PageQuery query) {
        return Paged.of(tenants.findByApartmentBuildingOwnerIdIn(
                accessControl.accessibleOwnerIds(Permission.TENANT_READ), query.pageable(SORT)), TenantResponse::from);
    }

    @Transactional(readOnly = true)
    public Paged<TenantResponse> listForApartment(UUID apartmentId, PageQuery query) {
        apartments.require(apartmentId, Permission.TENANT_READ);
        return Paged.of(tenants.findByApartmentId(apartmentId, query.pageable(SORT)), TenantResponse::from);
    }

    @Transactional(readOnly = true)
    public Paged<TenantResponse> listForBuilding(UUID buildingId, PageQuery query) {
        buildings.require(buildingId, Permission.TENANT_READ);
        return Paged.of(tenants.findByApartmentBuildingId(buildingId, query.pageable(SORT)), TenantResponse::from);
    }

    @Transactional(readOnly = true)
    public TenantResponse get(UUID id) {
        return TenantResponse.from(require(id, Permission.TENANT_READ));
    }

    @Transactional
    public TenantResponse create(UUID apartmentId, TenantRequest request) {
        Apartment apartment = apartments.require(apartmentId, Permission.TENANT_WRITE);
        validateLease(request);
        if (request.active() && tenants.existsByApartmentIdAndActiveTrue(apartmentId)) {
            throw new ApiException(ErrorCode.TENANT_ACTIVE_EXISTS);
        }
        Tenant tenant = new Tenant(apartment, request.firstName(), request.lastName(), request.email(),
                request.phone(), request.leaseStart(), request.leaseEnd(), request.deposit());
        Tenant saved = tenants.save(tenant);
        if (request.active()) {
            apartment.changeStatus(ApartmentStatus.OCCUPIED);
        }
        return TenantResponse.from(saved);
    }

    @Transactional
    public TenantResponse update(UUID id, TenantRequest request) {
        Tenant tenant = require(id, Permission.TENANT_WRITE);
        validateLease(request);
        tenant.update(request.firstName(), request.lastName(), request.email(), request.phone(),
                request.leaseStart(), request.leaseEnd(), request.deposit(), request.active());
        return TenantResponse.from(tenant);
    }

    /**
     * Refused once the tenant has an issued invoice, which belongs in the books
     * for good; a tenant who left is marked inactive instead. Drafts go with them.
     */
    @Transactional
    public void delete(UUID id) {
        Tenant tenant = require(id, Permission.TENANT_WRITE);
        if (invoices.existsByTenantIdAndStatusNot(tenant.getId(), InvoiceStatus.DRAFT)) {
            throw new ApiException(ErrorCode.TENANT_HAS_ISSUED_INVOICES);
        }
        invoices.deleteDraftsOfTenant(tenant.getId());
        tenants.delete(tenant);
    }

    @Transactional(readOnly = true)
    public Tenant require(UUID id, Permission permission) {
        Tenant tenant = tenants.findByIdAndApartmentBuildingOwnerIdIn(id, accessControl.accessibleOwnerIds(permission))
                .orElseThrow(() -> new ApiException(ErrorCode.TENANT_NOT_FOUND, Map.of("id", id)));
        accessControl.requireWritable(permission, tenant.getApartment().getBuilding().getOwner());
        return tenant;
    }

    private void validateLease(TenantRequest request) {
        if (request.leaseEnd() != null && request.leaseEnd().isBefore(request.leaseStart())) {
            throw new ApiException(ErrorCode.TENANT_LEASE_ORDER);
        }
    }
}
