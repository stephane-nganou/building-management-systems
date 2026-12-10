package com.bms.tenant;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    Page<Tenant> findByApartmentId(UUID apartmentId, Pageable page);

    Page<Tenant> findByApartmentBuildingId(UUID buildingId, Pageable page);

    List<Tenant> findByApartmentBuildingOwnerIdInOrderByLastNameAsc(Collection<UUID> ownerIds);

    Page<Tenant> findByApartmentBuildingOwnerIdIn(Collection<UUID> ownerIds, Pageable page);

    Optional<Tenant> findByIdAndApartmentBuildingOwnerIdIn(UUID id, Collection<UUID> ownerIds);

    boolean existsByApartmentIdAndActiveTrue(UUID apartmentId);
}
