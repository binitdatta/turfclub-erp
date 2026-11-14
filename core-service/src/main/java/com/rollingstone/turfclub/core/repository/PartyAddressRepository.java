package com.rollingstone.turfclub.core.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.core.domain.PartyAddress;

public interface PartyAddressRepository extends JpaRepository<PartyAddress, Long> {

    @Query("select a from PartyAddress a where a.party.id = :partyId order by a.primaryAddress desc, a.addressType, a.id")
    List<PartyAddress> findByPartyId(@Param("partyId") Long partyId);

    @Query("select a from PartyAddress a join fetch a.party where a.id = :id")
    java.util.Optional<PartyAddress> findWithParty(@Param("id") Long id);

    /** Only one primary address per party: clear the flag on the others. */
    @Modifying
    @Query("update PartyAddress a set a.primaryAddress = false, a.versionNo = a.versionNo + 1 "
            + "where a.party.id = :partyId and a.id <> :keepId and a.primaryAddress = true")
    int clearOtherPrimary(@Param("partyId") Long partyId, @Param("keepId") Long keepId);
}
