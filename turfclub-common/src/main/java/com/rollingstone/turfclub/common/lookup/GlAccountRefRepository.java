package com.rollingstone.turfclub.common.lookup;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GlAccountRefRepository extends JpaRepository<GlAccountRef, Long> {

    /** Active posting accounts of the entity with one of the types, by code. */
    @Query("select a from GlAccountRef a where a.entityId = :entityId and a.allowPosting = true and a.active = true "
            + "and a.accountType in :types order by a.accountCode")
    List<GlAccountRef> findPosting(@Param("entityId") Long entityId, @Param("types") Collection<String> types);

    @Query("select a from GlAccountRef a where a.entityId = :entityId and a.accountCode = :code")
    Optional<GlAccountRef> findByCode(@Param("entityId") Long entityId, @Param("code") String code);
}
