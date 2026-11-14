package com.rollingstone.turfclub.participant.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.participant.domain.ParticipantLicense;

public interface ParticipantLicenseRepository extends JpaRepository<ParticipantLicense, Long>, JpaSpecificationExecutor<ParticipantLicense> {

    @Query("select l from ParticipantLicense l join fetch l.party where l.id = :id")
    Optional<ParticipantLicense> findWithParty(@Param("id") Long id);

    @Query("select l from ParticipantLicense l join fetch l.party where l.party.id = :partyId "
            + "order by l.validTo desc, l.licenseType")
    List<ParticipantLicense> findByParty(@Param("partyId") Long partyId);

    /** Valid licence of a type on a day (ACTIVE and in date). */
    @Query("select l from ParticipantLicense l join fetch l.party where l.party.id = :partyId and l.licenseType = :type "
            + "and l.status = 'ACTIVE' and l.validFrom <= :day and l.validTo >= :day order by l.validTo desc")
    List<ParticipantLicense> findValid(@Param("partyId") Long partyId, @Param("type") String type, @Param("day") LocalDate day);

    /** Other ACTIVE licences of the same type for the party overlapping a period. */
    @Query("select count(l) from ParticipantLicense l where l.party.id = :partyId and l.licenseType = :type "
            + "and l.status = 'ACTIVE' and l.validFrom <= :to and l.validTo >= :from and (:excludeId is null or l.id <> :excludeId)")
    long countActiveOverlapping(@Param("partyId") Long partyId, @Param("type") String type, @Param("from") LocalDate from,
                                @Param("to") LocalDate to, @Param("excludeId") Long excludeId);

    boolean existsByIssuingAuthorityAndLicenseNo(String issuingAuthority, String licenseNo);

    @Query("select count(l) from ParticipantLicense l where l.issuingAuthority = :authority and l.licenseNo = :no and l.id <> :id")
    long countOther(@Param("authority") String authority, @Param("no") String licenseNo, @Param("id") Long id);

    /** ACTIVE / SUSPENDED licences whose valid_to has passed. */
    @Query("select l from ParticipantLicense l where l.status in ('ACTIVE', 'SUSPENDED') and l.validTo < :today")
    List<ParticipantLicense> findDueForExpiry(@Param("today") LocalDate today);

    @Query("select count(l) from ParticipantLicense l where l.licenseType = :type and l.status = 'ACTIVE' "
            + "and l.validFrom <= :day and l.validTo >= :day")
    long countValid(@Param("type") String type, @Param("day") LocalDate day);

    @Query("select count(l) from ParticipantLicense l where l.status = 'ACTIVE' and l.validTo >= :today and l.validTo <= :until")
    long countExpiring(@Param("today") LocalDate today, @Param("until") LocalDate until);

    long countByStatus(String status);

    /** People / organisations holding a valid licence of a type today (typeahead for pickers). */
    @Query("select distinct l.party from ParticipantLicense l where l.licenseType in :types and l.status = 'ACTIVE' "
            + "and l.validFrom <= :day and l.validTo >= :day "
            + "and (lower(l.party.displayName) like lower(concat('%', :q, '%')) "
            + "     or lower(coalesce(l.party.externalRef, '')) like lower(concat('%', :q, '%')))")
    List<PartyRef> findLicensees(@Param("types") Collection<String> types, @Param("day") LocalDate day,
                                 @Param("q") String q, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"party"})
    Page<ParticipantLicense> findAll(Specification<ParticipantLicense> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"party"})
    List<ParticipantLicense> findAll(Specification<ParticipantLicense> spec, Sort sort);
}
