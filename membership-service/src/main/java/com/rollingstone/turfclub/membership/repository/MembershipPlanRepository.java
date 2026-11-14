package com.rollingstone.turfclub.membership.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.membership.domain.MembershipPlan;

public interface MembershipPlanRepository extends JpaRepository<MembershipPlan, Long> {

    @Query("select p from MembershipPlan p join fetch p.entity order by p.entity.code, p.code")
    List<MembershipPlan> findAllWithEntity();

    @Query("select p from MembershipPlan p join fetch p.entity where p.id = :id")
    Optional<MembershipPlan> findWithEntity(@Param("id") Long id);

    @Query("select count(p) from MembershipPlan p where p.entity.id = :entityId and p.code = :code")
    long countCode(@Param("entityId") Long entityId, @Param("code") String code);
}
