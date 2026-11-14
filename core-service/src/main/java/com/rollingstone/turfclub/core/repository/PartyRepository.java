package com.rollingstone.turfclub.core.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.rollingstone.turfclub.core.domain.Party;

public interface PartyRepository extends JpaRepository<Party, Long>, JpaSpecificationExecutor<Party> {

    Optional<Party> findByExternalRef(String externalRef);

    long countByPartyType(String partyType);
}
