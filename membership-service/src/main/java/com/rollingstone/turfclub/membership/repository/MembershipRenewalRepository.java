package com.rollingstone.turfclub.membership.repository;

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

import com.rollingstone.turfclub.membership.domain.MembershipRenewal;

import jakarta.persistence.LockModeType;

public interface MembershipRenewalRepository extends JpaRepository<MembershipRenewal, Long>, JpaSpecificationExecutor<MembershipRenewal> {

    @Query("select r from MembershipRenewal r where r.member.id = :memberId order by r.periodStart desc")
    List<MembershipRenewal> findByMember(@Param("memberId") Long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from MembershipRenewal r join fetch r.member m join fetch m.party join fetch m.plan p join fetch p.entity "
            + "where r.id = :id")
    Optional<MembershipRenewal> lockById(@Param("id") Long id);

    @Query("select r.id from MembershipRenewal r where r.status = 'DUE' order by r.periodStart")
    List<Long> findDueIds();

    @Query("select count(r) from MembershipRenewal r where r.status = :status")
    long countByStatus(@Param("status") String status);

    @Query("select r from MembershipRenewal r join fetch r.member m join fetch m.party where r.status = 'DUE' order by r.periodStart")
    List<MembershipRenewal> findDue();

    @Override
    @EntityGraph(attributePaths = {"member", "member.party", "member.plan"})
    Page<MembershipRenewal> findAll(Specification<MembershipRenewal> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"member", "member.party", "member.plan"})
    List<MembershipRenewal> findAll(Specification<MembershipRenewal> spec, Sort sort);
}
