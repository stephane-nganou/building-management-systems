package com.bms.subscription;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.bms.user.AppUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SubscriptionPeriodRepository extends JpaRepository<SubscriptionPeriod, UUID> {

    List<SubscriptionPeriod> findByOwnerIdOrderByStartsOnDesc(UUID ownerId);

    Page<SubscriptionPeriod> findByOwnerId(UUID ownerId, Pageable page);

    boolean existsByOwnerId(UUID ownerId);

    @Modifying
    @Query("delete from SubscriptionPeriod p where p.owner.id = :ownerId")
    void deleteByOwner(UUID ownerId);

    @Query("select distinct o from SubscriptionPeriod p join p.owner o order by o.email")
    List<AppUser> findOwners();

    @Query("""
            select count(p) > 0 from SubscriptionPeriod p
            where p.owner.id = :ownerId and p.startsOn <= :day and p.endsOn >= :day""")
    boolean covers(UUID ownerId, LocalDate day);

    @Query("select max(p.endsOn) from SubscriptionPeriod p where p.owner.id = :ownerId and p.startsOn <= :day")
    LocalDate latestEndStartedBy(UUID ownerId, LocalDate day);
}
