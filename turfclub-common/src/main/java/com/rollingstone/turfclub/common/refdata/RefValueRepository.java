package com.rollingstone.turfclub.common.refdata;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefValueRepository extends JpaRepository<RefValue, Long> {

    @Query("select v from RefValue v join fetch v.domain d where d.id = :domainId order by v.sortOrder, v.valueKey")
    List<RefValue> findByDomainIdOrdered(@Param("domainId") Long domainId);

    @Query("select v from RefValue v join fetch v.domain d where d.domainCode = :domainCode and v.active = true "
            + "order by v.sortOrder, v.valueLabel")
    List<RefValue> findActiveByDomainCode(@Param("domainCode") String domainCode);

    @Query("select v from RefValue v join fetch v.domain d where d.id in :domainIds "
            + "order by d.moduleCode, d.domainCode, v.sortOrder, v.valueKey")
    List<RefValue> findByDomainIds(@Param("domainIds") Collection<Long> domainIds);

    @Query("select count(v) from RefValue v where v.domain.id = :domainId")
    long countByDomainId(@Param("domainId") Long domainId);
}
