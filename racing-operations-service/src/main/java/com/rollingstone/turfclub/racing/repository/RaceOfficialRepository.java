package com.rollingstone.turfclub.racing.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.racing.domain.RaceOfficial;

public interface RaceOfficialRepository extends JpaRepository<RaceOfficial, Long> {

    @Query("select o from RaceOfficial o join fetch o.official where o.race.id = :raceId order by o.roleCode, o.official.displayName")
    List<RaceOfficial> findByRace(@Param("raceId") Long raceId);

    @Query("select o from RaceOfficial o join fetch o.official join fetch o.race where o.race.id in :raceIds order by o.roleCode")
    List<RaceOfficial> findByRaces(@Param("raceIds") Collection<Long> raceIds);

    @Query("select count(o) from RaceOfficial o where o.race.id = :raceId and o.roleCode = :role")
    long countRole(@Param("raceId") Long raceId, @Param("role") String role);

    @Query("select count(o) from RaceOfficial o where o.race.id = :raceId and o.official.id = :partyId and o.roleCode = :role")
    long countAssignment(@Param("raceId") Long raceId, @Param("partyId") Long partyId, @Param("role") String role);
}
