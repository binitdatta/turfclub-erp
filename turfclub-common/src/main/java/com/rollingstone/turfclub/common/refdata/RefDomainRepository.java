package com.rollingstone.turfclub.common.refdata;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RefDomainRepository extends JpaRepository<RefDomain, Long> {

    Optional<RefDomain> findByDomainCode(String domainCode);

    List<RefDomain> findByModuleCodeOrderByDomainCode(String moduleCode);

    List<RefDomain> findAllByOrderByModuleCodeAscDomainCodeAsc();
}
