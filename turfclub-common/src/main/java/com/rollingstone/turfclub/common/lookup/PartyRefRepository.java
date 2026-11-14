package com.rollingstone.turfclub.common.lookup;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Read-only - extends the bare Repository so no save/delete methods exist. */
public interface PartyRefRepository extends Repository<PartyRef, Long> {

    PartyRef findById(Long id);

    @Query("select p from PartyRef p where p.status = 'ACTIVE' "
            + "and (:type is null or p.partyType = :type) "
            + "and (lower(p.displayName) like lower(concat('%', :q, '%')) "
            + "     or lower(coalesce(p.externalRef, '')) like lower(concat('%', :q, '%'))) "
            + "order by p.displayName")
    List<PartyRef> search(@Param("q") String q, @Param("type") String type, Pageable pageable);
}
