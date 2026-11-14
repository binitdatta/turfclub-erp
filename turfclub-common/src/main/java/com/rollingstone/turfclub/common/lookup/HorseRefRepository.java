package com.rollingstone.turfclub.common.lookup;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Read-only - extends the bare Repository so no save/delete methods exist. */
public interface HorseRefRepository extends Repository<HorseRef, Long> {

    HorseRef findById(Long id);

    @Query("select h from HorseRef h where h.sex in :sexes and h.status in :statuses "
            + "and (lower(h.registeredName) like lower(concat('%', :q, '%')) "
            + "     or lower(h.registrationNo) like lower(concat('%', :q, '%'))) "
            + "order by h.registeredName")
    List<HorseRef> search(@Param("q") String q, @Param("sexes") Collection<String> sexes,
                          @Param("statuses") Collection<String> statuses, Pageable pageable);
}
