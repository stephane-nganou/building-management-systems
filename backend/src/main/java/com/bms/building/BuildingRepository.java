package com.bms.building;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BuildingRepository extends JpaRepository<Building, UUID> {

    List<Building> findByOwnerIdInOrderByNameAsc(Collection<UUID> ownerIds);

    Page<Building> findByOwnerIdIn(Collection<UUID> ownerIds, Pageable page);

    long countByOwnerId(UUID ownerId);

    Optional<Building> findByIdAndOwnerIdIn(UUID id, Collection<UUID> ownerIds);
}
