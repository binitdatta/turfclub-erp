package com.rollingstone.turfclub.hospitality.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.hospitality.domain.MemberRef;

/** Read-only member lookups (membership is owned by membership-service). */
public interface MemberRefRepository extends Repository<MemberRef, Long> {

    @Query("select m from MemberRef m join fetch m.party where m.id = :id")
    Optional<MemberRef> findById(@Param("id") Long id);

    @Query("select m from MemberRef m join fetch m.party p where m.status <> 'CANCELLED' and (:q = '' "
            + "or lower(m.memberNumber) like lower(concat('%', :q, '%')) or lower(p.displayName) like lower(concat('%', :q, '%'))) "
            + "order by p.displayName")
    List<MemberRef> search(@Param("q") String q, Pageable pageable);
}
