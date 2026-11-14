package com.rollingstone.turfclub.horse.repository;

import java.time.LocalDateTime;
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

import com.rollingstone.turfclub.horse.domain.HorseMedicalRecord;

public interface HorseMedicalRecordRepository extends JpaRepository<HorseMedicalRecord, Long>, JpaSpecificationExecutor<HorseMedicalRecord> {

    @Query("select m from HorseMedicalRecord m left join fetch m.veterinarian where m.horse.id = :horseId "
            + "order by m.recordedOn desc, m.id desc")
    List<HorseMedicalRecord> findByHorse(@Param("horseId") Long horseId);

    @Query("select m from HorseMedicalRecord m join fetch m.horse left join fetch m.veterinarian where m.id = :id")
    Optional<HorseMedicalRecord> findWithRelations(@Param("id") Long id);

    /** Latest withdrawal end still in the future at the given moment (null = not withdrawn). */
    @Query("select max(m.withdrawalUntil) from HorseMedicalRecord m where m.horse.id = :horseId and m.withdrawalUntil > :moment")
    LocalDateTime withdrawnUntil(@Param("horseId") Long horseId, @Param("moment") LocalDateTime moment);

    @Query("select distinct m.horse.id from HorseMedicalRecord m where m.withdrawalUntil > :moment")
    List<Long> horsesWithdrawnAt(@Param("moment") LocalDateTime moment);

    @Override
    @EntityGraph(attributePaths = {"horse", "veterinarian"})
    Page<HorseMedicalRecord> findAll(Specification<HorseMedicalRecord> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"horse", "veterinarian"})
    List<HorseMedicalRecord> findAll(Specification<HorseMedicalRecord> spec, Sort sort);
}
