package com.rollingstone.turfclub.membership.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.membership.domain.MemberDependent;

public interface MemberDependentRepository extends JpaRepository<MemberDependent, Long> {

    @Query("select d from MemberDependent d join fetch d.dependent where d.member.id = :memberId order by d.id")
    List<MemberDependent> findByMember(@Param("memberId") Long memberId);

    @Query("select d from MemberDependent d join fetch d.dependent join fetch d.member m join fetch m.party join fetch m.plan p "
            + "join fetch p.entity where d.dependent.id = :partyId order by d.id desc")
    List<MemberDependent> findByDependentParty(@Param("partyId") Long partyId);

    @Query("select d from MemberDependent d join fetch d.dependent join fetch d.member where d.id = :id")
    Optional<MemberDependent> findDetailed(@Param("id") Long id);

    @Query("select count(d) from MemberDependent d where d.member.id = :memberId and d.dependent.id = :partyId")
    long countPair(@Param("memberId") Long memberId, @Param("partyId") Long partyId);
}
