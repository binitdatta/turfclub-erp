package com.rollingstone.turfclub.membership.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.membership.domain.ClubMember;

import jakarta.persistence.LockModeType;

public interface ClubMemberRepository extends JpaRepository<ClubMember, Long>, JpaSpecificationExecutor<ClubMember> {

    @Query("select m from ClubMember m join fetch m.party join fetch m.plan p join fetch p.entity where m.id = :id")
    Optional<ClubMember> findDetailed(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from ClubMember m join fetch m.party join fetch m.plan p join fetch p.entity where m.id = :id")
    Optional<ClubMember> lockById(@Param("id") Long id);

    @Query("select m from ClubMember m join fetch m.party join fetch m.plan p join fetch p.entity where m.party.id = :partyId")
    Optional<ClubMember> findByParty(@Param("partyId") Long partyId);

    @Query("select count(m) from ClubMember m where m.party.id = :partyId")
    long countByParty(@Param("partyId") Long partyId);

    @Query("select m from ClubMember m join fetch m.party join fetch m.plan p join fetch p.entity "
            + "where m.status = 'ACTIVE' and m.expiresOn is not null and m.expiresOn <= :until order by m.expiresOn")
    List<ClubMember> findActiveExpiringBy(@Param("until") LocalDate until);

    @Query("select m.id from ClubMember m where m.status = 'ACTIVE' and m.expiresOn < :today")
    List<Long> findLapsed(@Param("today") LocalDate today);

    @Query("select count(m) from ClubMember m where m.status = :status")
    long countByStatus(@Param("status") String status);

    @Query("select count(m) from ClubMember m where m.plan.id = :planId and m.status <> 'CANCELLED'")
    long countLiveOnPlan(@Param("planId") Long planId);

    @Override
    @EntityGraph(attributePaths = {"party", "plan"})
    Page<ClubMember> findAll(Specification<ClubMember> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"party", "plan"})
    List<ClubMember> findAll(Specification<ClubMember> spec, Sort sort);
}
